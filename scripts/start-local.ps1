$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$backend = Join-Path $root 'backend'
$frontend = Join-Path $root 'frontend'
$runLogs = Join-Path $root '.bankflow.local'
$backendUrl = 'http://127.0.0.1:8081'
$frontendUrl = 'http://127.0.0.1:5174'

function Test-BankFlowApi([string] $BaseUrl) {
    try {
        $health = Invoke-RestMethod "$BaseUrl/api/health" -TimeoutSec 2
        return ($health.application -eq 'BankFlow' -and $health.status -eq 'UP')
    } catch {
        return $false
    }
}

function Test-BankFlowFrontend {
    try {
        $page = Invoke-WebRequest "$frontendUrl/" -UseBasicParsing -TimeoutSec 2
        return ($page.Content -match '<title>BankFlow\b' -and (Test-BankFlowApi $frontendUrl))
    } catch {
        return $false
    }
}

function Assert-FreePort([int] $Port) {
    $listener = [System.Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties()
    if ($listener.GetActiveTcpListeners() | Where-Object Port -eq $Port) {
        throw "Port $Port is already occupied and did not respond as BankFlow. Check its owner before starting another instance."
    }
}

function Wait-ForService($Process, [scriptblock] $Ready, [string] $Name) {
    for ($attempt = 0; $attempt -lt 45; $attempt++) {
        if ($Process.HasExited) { throw "BankFlow $Name exited. See $runLogs for startup output." }
        if (& $Ready) { return }
        Start-Sleep -Milliseconds 500
    }
    throw "BankFlow $Name did not become ready. See $runLogs for startup output."
}

if (Test-BankFlowApi $backendUrl) {
    Write-Host 'Reusing the healthy BankFlow backend on port 8081.'
} else {
    Assert-FreePort 8081
    $jar = Join-Path $backend 'target/bankflow-backend-1.0.0.jar'
    if (!(Test-Path -LiteralPath $jar -PathType Leaf)) {
        throw 'Build the backend first with mvn.cmd package from the backend directory.'
    }
    New-Item -ItemType Directory -Force -Path $runLogs | Out-Null
    $runtimeJar = Join-Path $runLogs 'bankflow-backend-1.0.0.jar'
    Copy-Item -LiteralPath $jar -Destination $runtimeJar -Force
    $process = Start-Process -FilePath 'java.exe' -ArgumentList @('-jar', ('"' + $runtimeJar + '"')) `
        -WorkingDirectory $backend -WindowStyle Hidden -PassThru `
        -RedirectStandardOutput (Join-Path $runLogs 'backend.stdout.log') `
        -RedirectStandardError (Join-Path $runLogs 'backend.stderr.log')
    Wait-ForService $process { Test-BankFlowApi $backendUrl } 'backend'
    Write-Host "BankFlow backend started (PID $($process.Id))."
}

if (Test-BankFlowFrontend) {
    Write-Host 'Reusing the BankFlow frontend and its working API proxy on port 5174.'
} else {
    Assert-FreePort 5174
    $vite = Join-Path $frontend 'node_modules/vite/bin/vite.js'
    if (!(Test-Path -LiteralPath $vite -PathType Leaf)) {
        throw 'Install frontend dependencies first with npm.cmd ci from the frontend directory.'
    }
    New-Item -ItemType Directory -Force -Path $runLogs | Out-Null
    $process = Start-Process -FilePath 'node.exe' `
        -ArgumentList @(('"' + $vite + '"'), '--configLoader', 'native') `
        -WorkingDirectory $frontend -WindowStyle Hidden -PassThru `
        -RedirectStandardOutput (Join-Path $runLogs 'frontend.stdout.log') `
        -RedirectStandardError (Join-Path $runLogs 'frontend.stderr.log')
    Wait-ForService $process { Test-BankFlowFrontend } 'frontend'
    Write-Host "BankFlow frontend started (PID $($process.Id))."
}

Write-Host 'Frontend http://localhost:5174'
Write-Host 'Backend health http://localhost:8081/api/health'
