param(
    [string] $Jar = (Join-Path $PSScriptRoot '../backend/target/bankflow-backend-1.0.0.jar'),
    [int] $Port = 18081,
    [string] $RunDirectory = '',
    [string] $ExportPath = ''
)

$ErrorActionPreference = 'Stop'
$Jar = (Resolve-Path $Jar).Path
if (!$RunDirectory) { $RunDirectory = Join-Path ([IO.Path]::GetTempPath()) ('bankflow-' + [guid]::NewGuid()) }
$RunDirectory = [IO.Path]::GetFullPath($RunDirectory)
if (Test-Path $RunDirectory) { throw 'Choose a new verification directory.' }
New-Item -ItemType Directory -Path $RunDirectory | Out-Null
$api = "http://127.0.0.1:$Port/api"
$script:bankflowProcess = $null

function Assert-Equal($Expected, $Actual, $Label) {
    if ($Expected -cne $Actual) { throw "$Label expected [$Expected], got [$Actual]." }
}
function Stop-BankFlow {
    if ($script:bankflowProcess -and !$script:bankflowProcess.HasExited) {
        Stop-Process -Id $script:bankflowProcess.Id
        $script:bankflowProcess.WaitForExit()
    }
}
function Start-BankFlow($Label) {
    $network = [System.Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties()
    if ($network.GetActiveTcpListeners() | Where-Object Port -eq $Port) {
        throw "The verification port $Port is already in use."
    }
    $data = Join-Path $RunDirectory 'data'
    $arguments = @('-jar', ('"' + $Jar + '"'), "--server.port=$Port",
        ('"--bankflow.data-dir=' + $data + '"'), '--bankflow.seed=false')
    $script:bankflowProcess = Start-Process -FilePath 'java.exe' -ArgumentList $arguments -WindowStyle Hidden -PassThru `
        -RedirectStandardOutput (Join-Path $RunDirectory "$Label.stdout.log") `
        -RedirectStandardError (Join-Path $RunDirectory "$Label.stderr.log")
    for ($i = 0; $i -lt 60; $i++) {
        if ($script:bankflowProcess.HasExited) { throw "BankFlow exited during $Label. Inspect $RunDirectory." }
        try {
            if ((Invoke-RestMethod "$api/health" -TimeoutSec 1).application -eq 'BankFlow') { return }
        } catch { Start-Sleep -Milliseconds 500 }
    }
    throw "BankFlow was not reachable during $Label. Inspect $RunDirectory."
}
function Assert-ExclusiveStore {
    $snapshot = Join-Path $RunDirectory 'data/banking-state.json'
    $before = (Get-FileHash -LiteralPath $snapshot).Hash
    $arguments = @('-jar', ('"' + $Jar + '"'), '--server.port=0',
        ('"--bankflow.data-dir=' + (Join-Path $RunDirectory 'data') + '"'), '--bankflow.seed=false')
    $stdout = Join-Path $RunDirectory 'lock-probe.stdout.log'
    $stderr = Join-Path $RunDirectory 'lock-probe.stderr.log'
    $contender = Start-Process -FilePath 'java.exe' -ArgumentList $arguments -WindowStyle Hidden -PassThru `
        -RedirectStandardOutput $stdout -RedirectStandardError $stderr
    try {
        if (!$contender.WaitForExit(30000)) { throw 'A second JVM did not reject the locked store.' }
        $output = (Get-Content -LiteralPath $stdout -Raw) + (Get-Content -LiteralPath $stderr -Raw)
        if ($contender.ExitCode -eq 0 -or $output -notmatch 'Banking store is already locked') {
            throw "The second JVM did not report the expected storage lock. Inspect $RunDirectory."
        }
        Assert-Equal $before (Get-FileHash -LiteralPath $snapshot).Hash 'Snapshot during contention'
        Assert-Equal 'BankFlow' (Invoke-RestMethod "$api/health").application 'Original JVM health'
        Write-Host 'A separate JVM rejected the locked store. The original JVM and snapshot were unchanged.'
    } finally {
        if (!$contender.HasExited) { Stop-Process -Id $contender.Id; $contender.WaitForExit() }
    }
}
function Post-BankFlow($Path, $Data, $Key = '') {
    $headers = @{}
    if ($Key) { $headers['Idempotency-Key'] = $Key }
    Invoke-RestMethod -Method Post -Uri "$api$Path" -ContentType 'application/json' -Headers $headers `
        -Body ($Data | ConvertTo-Json -Compress)
}
function Assert-Balances {
    Assert-Equal '8500.00' (Invoke-RestMethod "$api/accounts/$($savings.id)").balance 'Savings balance'
    Assert-Equal '7000.00' (Invoke-RestMethod "$api/accounts/$($checking.id)").balance 'Checking balance'
}

try {
    Start-BankFlow 'first-start'
    Assert-ExclusiveStore
    $savings = Post-BankFlow '/accounts' @{
        holderName = 'Asha Demo'; email = 'asha@example.invalid'; phone = '000-555-8123'
        type = 'SAVINGS'; openingDeposit = '10000.00'
    }
    $checking = Post-BankFlow '/accounts' @{
        holderName = 'Vikram Demo'; email = 'vikram@example.invalid'; phone = '000-555-8124'
        type = 'CHECKING'; openingDeposit = '5000.00'
    }
    Write-Host 'Created savings INR 10,000.00 and checking INR 5,000.00'
    $deposit = Post-BankFlow '/operations/deposit' @{ accountId = $savings.id; amount = '1000.00'; description = 'Demo cash deposit' }
    $withdrawal = Post-BankFlow '/operations/withdraw' @{ accountId = $savings.id; amount = '500.00'; description = 'Demo cash withdrawal' }
    Assert-Equal '11000.00' $deposit.balanceAfter 'Deposit balance'
    Assert-Equal '10500.00' $withdrawal.balanceAfter 'Withdrawal balance'
    Write-Host 'Deposited INR 1,000.00 and withdrew INR 500.00'
    $payload = @{ sourceId = $savings.id; destinationId = $checking.id; amount = '2000.00'; description = 'Household allocation' }
    $receipt = Post-BankFlow '/operations/transfer' $payload 'verification-transfer-1'
    Assert-Equal $receipt.debit.transferReference $receipt.credit.transferReference 'Transfer pair reference'
    Assert-Balances
    Write-Host 'Transferred INR 2,000.00. Savings INR 8,500.00 and checking INR 7,000.00'
    $overspend = $payload.Clone()
    $overspend.amount = '99999.00'
    try {
        Post-BankFlow '/operations/transfer' $overspend 'verification-overspend' | Out-Null
        throw 'Overspending transfer unexpectedly succeeded.'
    } catch {
        if (!$_.Exception.Response -or [int]$_.Exception.Response.StatusCode -ne 422) { throw }
    }
    Assert-Balances
    $savingsHistory = Invoke-RestMethod "$api/accounts/$($savings.id)/transactions"
    $checkingHistory = Invoke-RestMethod "$api/accounts/$($checking.id)/transactions"
    Assert-Equal 4 $savingsHistory.total 'Savings history count'
    Assert-Equal 2 $checkingHistory.total 'Checking history count'
    Assert-Equal $receipt.debit.id $savingsHistory.items[0].id 'Savings debit entry'
    Assert-Equal $receipt.credit.id $checkingHistory.items[0].id 'Checking credit entry'
    Write-Host 'Overspending returned HTTP 422. Balances and both histories are unchanged.'
    $today = [datetime]::UtcNow.ToString('yyyy-MM-dd')
    $statementUrl = "$api/accounts/$($savings.id)/statement?start=$today&end=$today"
    $statement = Invoke-RestMethod $statementUrl
    Assert-Equal '0.00' $statement.openingBalance 'Statement opening balance'
    Assert-Equal '11000.00' $statement.credits 'Statement credits'
    Assert-Equal '2500.00' $statement.debits 'Statement debits'
    Assert-Equal '8500.00' $statement.closingBalance 'Statement closing balance'
    Assert-Equal ([decimal]$statement.closingBalance) ([decimal]$statement.openingBalance + [decimal]$statement.credits - [decimal]$statement.debits) 'Statement reconciliation'
    $statementExportUrl = "$api/accounts/$($savings.id)/statement/export?start=$today&end=$today"
    $csv = if ($ExportPath) { [IO.Path]::GetFullPath($ExportPath) } else { Join-Path $RunDirectory 'statement.csv' }
    Invoke-WebRequest "$statementExportUrl&format=csv" -UseBasicParsing -OutFile $csv
    Invoke-WebRequest "$statementExportUrl&format=txt" -UseBasicParsing -OutFile (Join-Path $RunDirectory 'statement.txt')
    if (!(Get-Content $csv -Raw).Contains('"Closing balance","8500.00"')) { throw 'CSV closing balance differs from the statement.' }
    Write-Host 'CSV and text exported. INR 0.00 + 11,000.00 - 2,500.00 = 8,500.00'
    Stop-BankFlow
    Start-BankFlow 'restart'
    Assert-Balances
    $getSavings = Invoke-RestMethod "$api/accounts/$($savings.id)/transactions"
    $getChecking = Invoke-RestMethod "$api/accounts/$($checking.id)/transactions"
    Assert-Equal ($savingsHistory | ConvertTo-Json -Depth 8 -Compress) ($getSavings | ConvertTo-Json -Depth 8 -Compress) 'Persisted savings history'
    Assert-Equal ($checkingHistory | ConvertTo-Json -Depth 8 -Compress) ($getChecking | ConvertTo-Json -Depth 8 -Compress) 'Persisted checking history'
    $replay = Post-BankFlow '/operations/transfer' $payload 'verification-transfer-1'
    Assert-Equal ($receipt | ConvertTo-Json -Depth 8 -Compress) ($replay | ConvertTo-Json -Depth 8 -Compress) 'Persistent replay receipt'
    Assert-Balances
    Assert-Equal '8500.00' (Invoke-RestMethod $statementUrl).closingBalance 'Persisted statement closing balance'
    Write-Host 'Restart preserved both balances, both histories, statement totals, and the original transfer receipt.'
    Write-Host 'BankFlow verification passed.'
} finally {
    Stop-BankFlow
}
