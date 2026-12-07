import type { TransactionType } from '../types'

const group = new Intl.NumberFormat('en-IN')
export function money(value: string) {
  const [whole, fraction = '00'] = value.split('.')
  return '₹' + group.format(BigInt(whole)) + '.' + fraction.padEnd(2, '0')
}

export function shortDate(value: string) {
  return new Intl.DateTimeFormat('en-IN', { day: 'numeric', month: 'short', year: 'numeric', timeZone: 'UTC' }).format(new Date(value))
}

export function timeStamp(value: string) {
  return new Intl.DateTimeFormat('en-IN', {
    day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit', timeZone: 'UTC',
  }).format(new Date(value))
}

export function utcDate(daysAgo = 0) {
  const date = new Date()
  date.setUTCDate(date.getUTCDate() - daysAgo)
  return date.toISOString().slice(0, 10)
}

export function title(value: string) {
  return value.toLowerCase().replaceAll('_', ' ').replace(/^./, letter => letter.toUpperCase())
}

export function mask(number: string) { return '•• ' + number.slice(-4) }

export const transactionTypes: TransactionType[] = [
  'OPENING_DEPOSIT', 'DEPOSIT', 'WITHDRAWAL', 'TRANSFER_IN', 'TRANSFER_OUT', 'INTEREST_CREDIT', 'CLOSING_WITHDRAWAL',
]

export function validAmount(input: string, allowZero = false) {
  const value = input.trim()
  return /^[0-9]{1,12}(\.[0-9]{1,2})?$/.test(value) && (allowZero || /[1-9]/.test(value))
}
