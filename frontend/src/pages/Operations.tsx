import { useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { ArrowDownLeft, ArrowLeftRight, ArrowRight, ArrowUpRight, Check, Info, Printer } from 'lucide-react'
import { Link, Navigate, NavLink, useParams, useSearchParams } from 'react-router-dom'
import { AccountSelect, Brand, Dialog, EntryAmount, ErrorMessage, Field, Loading, Metric, PageHeading } from '../components/ui'
import { useAccounts, useData } from '../hooks/useData'
import { ApiError, message, send } from '../services/api'
import type { Entry, Quote, Receipt, Settings } from '../types'
import { mask, money, timeStamp, title, validAmount } from '../utils/format'

const operations = {
  deposit: { label: 'Deposit', icon: ArrowDownLeft, title: 'Deposit money' },
  withdraw: { label: 'Withdraw', icon: ArrowUpRight, title: 'Withdraw money' },
  transfer: { label: 'Transfer', icon: ArrowLeftRight, title: 'Transfer funds' },
}
type Kind = keyof typeof operations
type Form = { source: string; destination: string; amount: string; description: string }
type Pending = Form & { key: string }
const retryStorage = 'bankflow.pendingTransfer.v1'

function pendingTransfer(): Pending | null {
  try {
    const raw = sessionStorage.getItem(retryStorage)
    const intent = raw ? JSON.parse(raw) as Partial<Pending> : null
    if (!intent || typeof intent.key !== 'string' || typeof intent.source !== 'string'
        || typeof intent.destination !== 'string' || typeof intent.amount !== 'string'
        || !validAmount(intent.amount) || typeof intent.description !== 'string') return null
    return intent as Pending
  } catch { return null }
}

export function FinancialReceipt({ entry, transfer }: { entry: Entry; transfer?: Receipt }) {
  return <section className="panel receipt printable">
    <div className="panel-heading"><Brand /><button className="button secondary small no-print" onClick={() => window.print()}><Printer size={16} />Print receipt</button></div>
    <div className="receipt-body"><span className="receipt-check"><Check size={22} /></span><h2>{title(entry.type)} receipt</h2><div className="receipt-amount"><EntryAmount entry={entry} /></div>
      <dl className="details receipt-details">
        <div><dt>Transaction reference</dt><dd className="mono">{entry.reference}</dd></div>
        <div><dt>Posted (UTC)</dt><dd>{timeStamp(entry.occurredAt)}</dd></div>
        <div><dt>{transfer ? 'Sender' : 'Account'}</dt><dd>{entry.holderName} · {entry.accountNumber}</dd></div>
        {transfer && <div><dt>Recipient</dt><dd>{transfer.credit.holderName} · {transfer.credit.accountNumber}</dd></div>}
        <div><dt>Balance before</dt><dd>{money(entry.balanceBefore)}</dd></div><div><dt>Balance after</dt><dd>{money(entry.balanceAfter)}</dd></div>
        {transfer && <div><dt>Recipient balance after</dt><dd>{money(transfer.credit.balanceAfter)}</dd></div>}
        {entry.transferReference && <div><dt>Transfer reference</dt><dd className="mono break">{entry.transferReference}</dd></div>}
        {entry.description && <div><dt>Description</dt><dd className="break">{entry.description}</dd></div>}
      </dl>
    </div>
  </section>
}

function OperationForm({ kind, initial }: { kind: Kind; initial: string }) {
  const [retry, setRetry] = useState<Pending | null>(() => kind === 'transfer' ? pendingTransfer() : null)
  const [form, setForm] = useState<Form>(() => retry ?? { source: initial, destination: '', amount: '', description: '' })
  const [quote, setQuote] = useState<Quote | null>(null)
  const [receipt, setReceipt] = useState<{ entry: Entry; transfer?: Receipt } | null>(null)
  const [error, setError] = useState('')
  const [amountError, setAmountError] = useState('')
  const [busy, setBusy] = useState(false)
  const submitting = useRef(false)
  const accounts = useAccounts(true)
  const settings = useData<Settings>('/settings')
  const source = accounts.data?.find(item => item.id === form.source)
  const destination = accounts.data?.find(item => item.id === form.destination)
  const transfer = kind === 'transfer'
  const label = operations[kind].label

  function update(key: keyof Form, value: string) {
    setForm(previous => ({ ...previous, [key]: value }))
    setError('')
    setAmountError('')
    setReceipt(null)
  }

  async function review(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (submitting.current) return
    setError('')
    setAmountError('')
    if (!form.source || transfer && !form.destination) {
      setError(transfer ? 'Choose a sender and recipient account.' : 'Choose an account to continue.')
      return
    }
    if (transfer && form.source === form.destination) {
      setError('Choose two different accounts for a transfer.')
      return
    }
    if (!validAmount(form.amount)) {
      setAmountError('Enter a positive amount with up to two decimal places.')
      return
    }
    submitting.current = true
    setBusy(true)
    try {
      setQuote(await send<Quote>('/operations/quote', {
        kind: kind.toUpperCase(), accountId: form.source, destinationId: form.destination || undefined, amount: form.amount.trim(),
      }))
    } catch (error) {
      setError(message(error))
    } finally {
      submitting.current = false
      setBusy(false)
    }
  }

  async function confirm() {
    if (submitting.current || (!quote && !retry)) return
    submitting.current = true
    setBusy(true)
    setError('')
    let intent = retry
    try {
      if (transfer) {
        if (!intent) {
          intent = { ...form, amount: form.amount.trim(), key: crypto.randomUUID() }
          sessionStorage.setItem(retryStorage, JSON.stringify(intent))
        }
        const result = await send<Receipt>('/operations/transfer', {
          sourceId: intent.source, destinationId: intent.destination, amount: intent.amount, description: intent.description,
        }, 'POST', { 'Idempotency-Key': intent.key })
        sessionStorage.removeItem(retryStorage)
        setRetry(null)
        setReceipt({ entry: result.debit, transfer: result })
      } else {
        const entry = await send<Entry>('/operations/' + kind, { accountId: form.source, amount: form.amount.trim(), description: form.description })
        setReceipt({ entry })
      }
      setQuote(null)
      setForm(previous => ({ ...previous, amount: '', description: '' }))
      accounts.refresh()
    } catch (error) {
      setError(message(error))
      if (intent) {
        if (error instanceof ApiError && error.code && [400, 404, 409, 422].includes(error.status)) {
          sessionStorage.removeItem(retryStorage)
          setRetry(null)
        } else {
          setRetry(intent)
          setQuote(null)
        }
      }
    } finally {
      submitting.current = false
      setBusy(false)
    }
  }

  return <>
    {receipt && <><div role="status" className="notice success"><Check size={18} />{label} posted successfully.</div><FinancialReceipt entry={receipt.entry} transfer={receipt.transfer} /></>}
    <div className="detail-grid no-print">
      <section className="panel form-panel"><div className="panel-heading"><h2>{operations[kind].title}</h2></div>
        {accounts.error && <ErrorMessage retry={accounts.refresh}>{accounts.error}</ErrorMessage>}
        {accounts.loading && !retry && <Loading />}
        {retry ? <div className="form-content">
          <div className="notice"><Info size={18} /><div>BankFlow has not confirmed the outcome of this {money(retry.amount)} transfer. Retry to retrieve the result or complete the same request.</div></div>
          {error && <ErrorMessage>{error}</ErrorMessage>}
          <div className="actions"><button className="button primary" onClick={confirm} disabled={busy}>{busy ? 'Checking…' : 'Retry transfer'}</button></div>
        </div> : accounts.data && <form className="form-content" onSubmit={review} noValidate>
          {!quote && error && <ErrorMessage>{error}</ErrorMessage>}
          <AccountSelect accounts={accounts.data} disabled={busy} label={transfer ? 'Sender account' : kind === 'deposit' ? 'Destination account' : 'Source account'} value={form.source} onChange={value => update('source', value)} />
          {transfer && <AccountSelect accounts={accounts.data} disabled={busy} label="Recipient account" value={form.destination} onChange={value => update('destination', value)} />}
          <Field label="Amount (INR)" error={amountError}><input disabled={busy} aria-invalid={Boolean(amountError)} required inputMode="decimal" placeholder="0.00" value={form.amount} onChange={event => update('amount', event.target.value)} /></Field>
          <Field label="Description (optional)"><textarea disabled={busy} maxLength={250} rows={3} value={form.description} onChange={event => update('description', event.target.value)} /></Field>
          <div className="form-actions"><button className="button primary" disabled={busy}>{busy ? 'Checking…' : 'Review ' + label.toLowerCase()}<ArrowRight size={17} /></button></div>
        </form>}
      </section>
      <aside className="panel operation-context">
        <div className="panel-heading"><h2>Account summary</h2></div>
        <div className="context-body">
          {source ? <><div className="context-account"><strong>{source.holderName}</strong><span>{title(source.type)} · {mask(source.number)}</span></div><Metric label="Current balance" value={money(source.balance)} detail={'Minimum balance ' + money(source.minimumBalance)} /></>
            : <p>Select an active account to see its balance.</p>}
          {destination && transfer && <div className="context-account"><strong>{destination.holderName}</strong><span>Recipient · {mask(destination.number)}</span></div>}
          {settings.data && <div className="policy-note"><Info size={16} />Single transaction limit {money(settings.data.transactionLimit)}</div>}
        </div>
      </aside>
    </div>
    {quote && <Dialog title={'Confirm ' + label.toLowerCase()} busy={busy} onClose={() => { setQuote(null); setError('') }}>
      {error && <ErrorMessage>{error}</ErrorMessage>}
      <dl className="details">
        <div><dt>{transfer ? 'Sender' : 'Account'}</dt><dd>{source?.holderName} · {source && mask(source.number)}</dd></div>
        {transfer && <div><dt>Recipient</dt><dd>{destination?.holderName} · {destination && mask(destination.number)}</dd></div>}
        <div><dt>Amount</dt><dd>{money(quote.amount)}</dd></div><div><dt>Current balance</dt><dd>{money(quote.balanceBefore)}</dd></div>
        <div><dt>Expected balance after</dt><dd>{money(quote.balanceAfter)}</dd></div>
        {quote.destinationBalanceAfter && <div><dt>Expected recipient balance</dt><dd>{money(quote.destinationBalanceAfter)}</dd></div>}
      </dl>
      <div className="form-actions"><button className="button secondary" disabled={busy} onClick={() => { setQuote(null); setError('') }}>Back to form</button><button className="button primary" disabled={busy} onClick={confirm}>{busy ? 'Posting…' : 'Confirm ' + label.toLowerCase()}</button></div>
    </Dialog>}
  </>
}

export default function Operations() {
  const { kind } = useParams()
  const [search] = useSearchParams()
  if (!kind || !Object.hasOwn(operations, kind)) return <Navigate to="/operations/deposit" replace />
  return <>
    <div className="no-print"><PageHeading title="Banking operations" actions={<Link className="button secondary" to="/transactions">View transactions</Link>}>Post deposits, withdrawals, and internal transfers.</PageHeading>
      <nav className="tabs" aria-label="Banking operation">
        {Object.entries(operations).map(([path, { label, icon: Icon }]) => <NavLink key={path} to={'/operations/' + path + (search.get('account') ? '?' + search.toString() : '')}><Icon size={17} />{label}</NavLink>)}
      </nav>
    </div>
    <OperationForm key={kind + search.toString()} kind={kind as Kind} initial={search.get('account') ?? ''} />
  </>
}
