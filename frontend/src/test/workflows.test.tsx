import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import App from '../App'
import type { Account, Entry, Settings, Statement } from '../types'

const savings: Account = {
  id: 'savings', number: 'BF-00001234', holderName: 'Demo Savings', email: 'demo@example.invalid',
  phone: '000-555-1234', type: 'SAVINGS', status: 'ACTIVE', balance: '10000.00',
  minimumBalance: '500.00', annualRate: '4.00', openedAt: '2026-01-01T12:00:00Z', updatedAt: '2026-01-01T12:00:00Z',
}
const checking: Account = { ...savings, id: 'checking', holderName: 'Demo Checking', number: 'BF-00005678', type: 'CHECKING' }
const settings: Settings = {
  savingsMinimum: '500.00', checkingMinimum: '1000.00', savingsAnnualRate: '4.00',
  transactionLimit: '1000000.00', organizationName: 'BankFlow',
}
const entry: Entry = {
  id: 'tx-1', accountId: savings.id, accountNumber: savings.number, holderName: savings.holderName,
  credit: '0.00', debit: '2000.00', balanceBefore: '10000.00', balanceAfter: '8000.00',
  reference: 'BF-TX-00000001', transferReference: 'BF-TR-example', type: 'TRANSFER_OUT',
  occurredAt: '2026-01-15T12:00:00Z', description: 'Internal transfer', sequence: 1,
}
const quote = { balanceBefore: '10000.00', balanceAfter: '8000.00', destinationBalanceAfter: '12000.00', amount: '2000.00' }
const transfer = { debit: entry, credit: { ...entry, id: 'tx-2', holderName: checking.holderName, credit: '2000.00', debit: '0.00', balanceAfter: '12000.00' }, transferReference: entry.transferReference }

function response(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

type Handler = (path: string, init: RequestInit) => Response | Promise<Response> | undefined

function open(path: string, override: Handler = () => undefined) {
  const fetcher = vi.fn(async (path: string, init: RequestInit) => {
    const result = await override(path, init)
    if (result) return result
    if (path === '/api/settings') return response(settings)
    if (path.startsWith('/api/accounts?')) return response({ items: [savings, checking], page: 0, totalPages: 1 })
    if (path === '/api/accounts/savings') return response(savings)
    if (path === '/api/accounts/savings/transactions?size=6') return response({ items: [] })
    throw new Error('Unexpected API call ' + path)
  })
  vi.stubGlobal('fetch', fetcher)
  return { ...render(<MemoryRouter initialEntries={[path]}><App /></MemoryRouter>), fetcher, user: userEvent.setup() }
}

async function fillTransfer(user: ReturnType<typeof userEvent.setup>, recipient = 'checking') {
  await user.selectOptions(await screen.findByLabelText('Sender account'), 'savings')
  await user.selectOptions(screen.getByLabelText('Recipient account'), recipient)
  await user.type(screen.getByLabelText('Amount (INR)'), '2000')
  await user.click(screen.getByRole('button', { name: 'Review transfer' }))
}

beforeEach(() => sessionStorage.clear())

describe('BankFlow workflows', () => {
  it('creates an account using the API and opens its details', async () => {
    const { fetcher, user } = open('/accounts/new', (path, init) => {
      if (path === '/api/accounts' && init.method === 'POST') return response(savings, 201)
    })
    await user.type(await screen.findByLabelText('Account holder name'), 'Demo Savings')
    await user.type(screen.getByLabelText('Email address'), 'demo@example.invalid')
    await user.type(screen.getByLabelText('Phone number'), '000-555-1234')
    await user.type(screen.getByLabelText('Opening deposit (INR)'), '10000')
    await user.click(screen.getByRole('button', { name: 'Create account' }))
    expect(await screen.findByRole('heading', { name: 'Demo Savings' })).toBeInTheDocument()
    expect(fetcher).toHaveBeenCalledWith('/api/accounts', expect.objectContaining({
      method: 'POST', body: JSON.stringify({ holderName: 'Demo Savings', email: 'demo@example.invalid', phone: '000-555-1234', type: 'SAVINGS', openingDeposit: '10000' }),
    }))
  })

  it.each([['deposit', 'Destination account', '0'], ['withdraw', 'Source account', '3.141']])(
    'validates %s amounts before asking the backend to post', async (kind, label, amount) => {
      const { user, fetcher } = open('/operations/' + kind)
      await user.selectOptions(await screen.findByLabelText(label), 'savings')
      await user.type(screen.getByLabelText('Amount (INR)'), amount)
      await user.click(screen.getByRole('button', { name: new RegExp('Review ' + kind) }))
      expect(screen.getByText('Enter a positive amount with up to two decimal places.')).toBeInTheDocument()
      expect(fetcher.mock.calls.some(([path]) => path.includes('/operations/'))).toBe(false)
    },
  )

  it('rejects transfers to the same account', async () => {
    const { user, fetcher } = open('/operations/transfer')
    await fillTransfer(user, 'savings')
    expect(await screen.findByRole('alert')).toHaveTextContent('Choose two different accounts')
    expect(fetcher.mock.calls.some(([path]) => path.includes('/operations/'))).toBe(false)
  })

  it('displays the backend business error and keeps the withdrawal form available', async () => {
    const { user } = open('/operations/withdraw', path => path === '/api/operations/quote'
      ? response({ message: 'The account has insufficient funds for this transaction.' }, 422) : undefined)
    await user.selectOptions(await screen.findByLabelText('Source account'), 'savings')
    await user.type(screen.getByLabelText('Amount (INR)'), '15000')
    await user.click(screen.getByRole('button', { name: 'Review withdraw' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('insufficient funds')
    expect(screen.getByLabelText('Amount (INR)')).toHaveValue('15000')
  })

  it('reviews the authoritative quote and submits once while the request is pending', async () => {
    let finish: (value: Response) => void = () => undefined
    const posted = new Promise<Response>(resolve => { finish = resolve })
    const { user, fetcher } = open('/operations/transfer', path => {
      if (path.endsWith('/quote')) return response(quote)
      if (path.endsWith('/transfer')) return posted
    })
    await fillTransfer(user)
    const dialog = await screen.findByRole('dialog', { name: 'Confirm transfer' })
    expect(within(dialog).getByText('₹8,000.00')).toBeInTheDocument()
    const button = within(dialog).getByRole('button', { name: 'Confirm transfer' })
    fireEvent.click(button)
    fireEvent.click(button)
    expect(button).toBeDisabled()
    expect(fetcher.mock.calls.filter(([path]) => path.endsWith('/transfer'))).toHaveLength(1)
    expect(screen.queryByText('Transfer posted successfully.')).not.toBeInTheDocument()
    finish(response(transfer))
    expect(await screen.findByText('Transfer posted successfully.')).toBeInTheDocument()
  })

  it.each([408, 503])('resumes a transfer with the same key after HTTP %s and reload', async status => {
    const first = open('/operations/transfer', path => {
      if (path.endsWith('/quote')) return response(quote)
      if (path.endsWith('/transfer')) return response({ message: 'Connection lost.' }, status)
    })
    await fillTransfer(first.user)
    await first.user.click(await screen.findByRole('button', { name: 'Confirm transfer' }))
    expect(await screen.findByRole('button', { name: 'Retry transfer' })).toBeInTheDocument()
    const original = first.fetcher.mock.calls.find(([path]) => path.endsWith('/transfer'))?.[1]
    expect(original?.headers).toHaveProperty('Idempotency-Key')
    first.unmount()
    const second = open('/operations/transfer', path => path.endsWith('/transfer') ? response(transfer) : undefined)
    await second.user.click(screen.getByRole('button', { name: 'Retry transfer' }))
    expect(await screen.findByText('Transfer posted successfully.')).toBeInTheDocument()
    expect(second.fetcher.mock.calls.find(([path]) => path.endsWith('/transfer'))?.[1]).toEqual(original)
    expect(sessionStorage.length).toBe(0)
  })

  it('filters a statement by account and date, then shows the backend totals', async () => {
    const statement: Statement = {
      account: savings, organizationName: 'BankFlow', start: '2026-01-01', end: '2026-01-31',
      generatedAt: '2026-02-01T00:00:00Z', openingBalance: '10000.00', credits: '0.00',
      debits: '2000.00', closingBalance: '8000.00', transactions: [entry],
    }
    const { user, fetcher } = open('/statements', path => path.includes('/statement?') ? response(statement) : undefined)
    await user.selectOptions(await screen.findByLabelText('Account'), 'savings')
    fireEvent.change(screen.getByLabelText('Start date (UTC)'), { target: { value: '2026-01-01' } })
    fireEvent.change(screen.getByLabelText('End date (UTC)'), { target: { value: '2026-01-31' } })
    await user.click(screen.getByRole('button', { name: 'Generate statement' }))
    expect(await screen.findByRole('heading', { name: 'Account statement' })).toBeInTheDocument()
    expect(screen.getAllByText('₹8,000.00')).toHaveLength(2)
    await waitFor(() => expect(fetcher).toHaveBeenCalledWith('/api/accounts/savings/statement?start=2026-01-01&end=2026-01-31', expect.anything()))
  })
})
