export type AccountType = 'SAVINGS' | 'CHECKING'
export type AccountStatus = 'ACTIVE' | 'INACTIVE' | 'CLOSED'
export interface Account {
  id: string; number: string; holderName: string; email: string; phone: string
  type: AccountType; status: AccountStatus; balance: string; minimumBalance: string
  annualRate: string; openedAt: string; updatedAt: string
}
export type TransactionType = 'OPENING_DEPOSIT' | 'DEPOSIT' | 'WITHDRAWAL' | 'TRANSFER_IN'
  | 'TRANSFER_OUT' | 'INTEREST_CREDIT' | 'CLOSING_WITHDRAWAL'
export interface Entry {
  id: string; reference: string; transferReference?: string; accountId: string; accountNumber: string
  holderName: string; type: TransactionType; credit: string; debit: string
  balanceBefore: string; balanceAfter: string; description: string; occurredAt: string
  sequence: number; interestMonth?: string
}
export interface Page<T> { items: T[]; page: number; size: number; total: number; totalPages: number }
export interface Settings {
  savingsMinimum: string; checkingMinimum: string; savingsAnnualRate: string
  transactionLimit: string; organizationName: string
}
export interface Activity { date: string; deposits: string; withdrawals: string }
export interface Dashboard {
  totalAccounts: number; activeAccounts: number; savingsAccounts: number; checkingAccounts: number
  totalBalances: string; deposits: string; withdrawals: string; transfers: string
  recent: Entry[]; activity: Activity[]; start: string; end: string
}
export interface Quote { balanceBefore: string; balanceAfter: string; amount: string; destinationBalanceAfter?: string }
export interface Receipt { debit: Entry; credit: Entry; transferReference: string }
export interface Interest { accountId: string; month: string; balance: string; annualRate: string; amount: string; eligible: boolean; reason?: string }
export interface Statement {
  account: Account; organizationName: string; start: string; end: string; generatedAt: string
  openingBalance: string; credits: string; debits: string; closingBalance: string; transactions: Entry[]
}
