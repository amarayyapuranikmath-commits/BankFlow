import { useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { Check, CircleDollarSign, Info } from 'lucide-react'
import { Link } from 'react-router-dom'
import { AccountSelect, Dialog, ErrorMessage, Field, Loading, Metric, PageHeading } from '../components/ui'
import { useAccounts, useData } from '../hooks/useData'
import { ApiError, message, send } from '../services/api'
import type { Entry, Interest, Settings } from '../types'
import { money } from '../utils/format'

export function InterestPage() {
  const accounts = useAccounts()
  const [account, setAccount] = useState('')
  const [preview, setPreview] = useState<Interest | null>(null)
  const [receipt, setReceipt] = useState<Entry | null>(null)
  const [confirm, setConfirm] = useState(false)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const pending = useRef(false)

  async function apply(credit: boolean) {
    if (!account || pending.current) return
    pending.current = true
    setBusy(true)
    setError('')
    try {
      if (credit) {
        setReceipt(await send<Entry>('/interest/credit', { accountId: account }))
        setConfirm(false)
        setPreview(null)
        accounts.refresh()
      } else {
        setReceipt(null)
        setPreview(await send<Interest>('/interest/preview', { accountId: account }))
      }
    } catch (error) {
      setError(message(error))
    } finally {
      pending.current = false
      setBusy(false)
    }
  }

  return <><PageHeading title="Interest">Preview and credit monthly savings interest.</PageHeading>
    <div className="detail-grid">
      <section className="panel form-panel"><div className="panel-heading"><h2>Monthly interest</h2></div>
        {accounts.loading && <Loading />}{accounts.error && <ErrorMessage retry={accounts.refresh}>{accounts.error}</ErrorMessage>}
        {accounts.data && <form className="form-content" onSubmit={event => { event.preventDefault(); void apply(false) }}>
          {!confirm && error && <ErrorMessage>{error}</ErrorMessage>}
          {receipt && <div className="notice success" role="status"><Check size={18} /><div>Credited {money(receipt.credit)}. <Link className="text-link" to={'/transactions/' + receipt.id}>View receipt</Link></div></div>}
          <AccountSelect accounts={accounts.data} value={account} disabled={busy} onChange={id => { setAccount(id); setPreview(null); setReceipt(null); setError('') }} />
          <div className="form-actions"><button className="button secondary" disabled={!account || busy}>{busy ? 'Checking…' : 'Preview interest'}</button></div>
        </form>}
      </section>
      <aside className="panel"><div className="panel-heading"><h2>Demonstration policy</h2><CircleDollarSign size={19} /></div>
        <div className="context-body"><p>Monthly interest is the eligible savings balance multiplied by the annual rate and divided by 12. Each eligible account can receive one credit per UTC month.</p><Link className="text-link" to="/settings">View banking policies</Link></div>
      </aside>
    </div>
    {preview && <section className="panel"><div className="panel-heading"><h2>Preview · {preview.month}</h2></div>
      <div className="preview-metrics"><Metric label="Eligible account balance" value={money(preview.balance)} /><Metric label="Annual rate" value={preview.annualRate + '%'} /><Metric label="Monthly credit" value={money(preview.amount)} /></div>
      {preview.reason && <div className="notice"><Info size={17} />{preview.reason}</div>}
      {preview.eligible && <div className="detail-actions"><button className="button primary" onClick={() => setConfirm(true)}>Credit interest</button></div>}
    </section>}
    {confirm && preview && <Dialog title="Confirm interest credit" busy={busy} onClose={() => { setConfirm(false); setError('') }}>
      {error && <ErrorMessage>{error}</ErrorMessage>}<p>Credit {money(preview.amount)} in savings interest for {preview.month}?</p>
      <div className="form-actions"><button className="button secondary" disabled={busy} onClick={() => setConfirm(false)}>Cancel</button><button className="button primary" disabled={busy} onClick={() => apply(true)}>{busy ? 'Posting…' : 'Confirm credit'}</button></div>
    </Dialog>}
  </>
}

const policyFields = [
  ['savingsMinimum', 'Savings minimum balance (INR)'],
  ['checkingMinimum', 'Checking minimum balance (INR)'],
  ['savingsAnnualRate', 'Savings annual interest rate (%)'],
  ['transactionLimit', 'Maximum single transaction amount (INR)'],
] as const

function SettingsForm({ settings }: { settings: Settings }) {
  const [form, setForm] = useState(settings)
  const [error, setError] = useState('')
  const [success, setSuccess] = useState(false)
  const [fields, setFields] = useState<Record<string, string>>({})
  const [busy, setBusy] = useState(false)
  const pending = useRef(false)
  function change(key: keyof Settings, value: string) {
    setForm(previous => ({ ...previous, [key]: value }))
    setSuccess(false)
  }
  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (pending.current) return
    pending.current = true
    setFields({})
    setError('')
    setBusy(true)
    try {
      setForm(await send<Settings>('/settings', form, 'PUT'))
      setSuccess(true)
    } catch (error) {
      setError(message(error))
      if (error instanceof ApiError) setFields(error.fields)
    } finally {
      pending.current = false
      setBusy(false)
    }
  }
  return <form className="form-content" onSubmit={save}>
    {error && <ErrorMessage>{error}</ErrorMessage>}
    {success && <div className="notice success" role="status"><Check size={18} />Settings saved.</div>}
    <Field label="Organization display name" error={fields.organizationName}><input required maxLength={80} value={form.organizationName} onChange={event => change('organizationName', event.target.value)} /></Field>
    <div className="form-grid">{policyFields.map(([key, label]) => <Field key={key} label={label} error={fields[key]}><input required inputMode="decimal" value={form[key]} onChange={event => change(key, event.target.value)} /></Field>)}</div>
    <div className="form-actions"><button className="button primary" disabled={busy}>{busy ? 'Saving…' : 'Save settings'}</button></div>
  </form>
}

export function SettingsPage() {
  const result = useData<Settings>('/settings')
  return <><PageHeading title="Settings">Configure policies and the statement display name.</PageHeading>
    <div className="detail-grid"><section className="panel form-panel"><div className="panel-heading"><h2>Banking policies</h2></div>
      {result.loading && <Loading />}{result.error && <ErrorMessage retry={result.refresh}>{result.error}</ErrorMessage>}
      {result.data && <SettingsForm settings={result.data} />}
    </section><aside className="panel"><div className="panel-heading"><h2>Policy scope</h2><Info size={18} /></div><div className="context-body"><p>These fictional policies apply to future operations. Existing transactions preserve the amounts and balances recorded when they posted.</p><p>Checking accounts earn 0% interest and do not support overdrafts.</p></div></aside></div>
  </>
}
