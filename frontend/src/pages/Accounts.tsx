import { useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { ArrowLeft, ArrowRight, FileText, Plus, Search, UserRound } from 'lucide-react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { Dialog, Empty, EntryTable, ErrorMessage, Field, Loading, Metric, PageHeading, Pagination, Status } from '../components/ui'
import { useData } from '../hooks/useData'
import { ApiError, message, query, send } from '../services/api'
import type { Account, Entry, Page, Settings } from '../types'
import { money, shortDate, timeStamp, title, validAmount } from '../utils/format'

export function Accounts() {
  const [filters, setFilters] = useState({ search: '', type: '', status: '', sort: 'newest', page: 0 })
  const result = useData<Page<Account>>(query('/accounts', filters))
  function change(key: 'search' | 'type' | 'status' | 'sort', value: string) {
    setFilters(previous => ({ ...previous, [key]: value, page: 0 }))
  }
  return <>
    <PageHeading title="Accounts" actions={<Link className="button primary" to="/accounts/new"><Plus size={17} />New account</Link>}>Find and manage savings and checking accounts.</PageHeading>
    <section className="panel">
      <div className="panel-heading"><h2>Account directory</h2>{result.data && <span className="count-badge">{result.data.total} {result.data.total === 1 ? 'account' : 'accounts'}</span>}</div>
      <div className="filters">
        <label className="search"><Search size={17} /><input aria-label="Search accounts" placeholder="Search by name or account number" value={filters.search} onChange={event => change('search', event.target.value)} /></label>
        <select aria-label="Account type" value={filters.type} onChange={event => change('type', event.target.value)}><option value="">All types</option><option value="SAVINGS">Savings</option><option value="CHECKING">Checking</option></select>
        <select aria-label="Account status" value={filters.status} onChange={event => change('status', event.target.value)}><option value="">All statuses</option><option value="ACTIVE">Active</option><option value="INACTIVE">Inactive</option><option value="CLOSED">Closed</option></select>
        <select aria-label="Sort accounts" value={filters.sort} onChange={event => change('sort', event.target.value)}><option value="newest">Newest first</option><option value="oldest">Oldest first</option><option value="name">Holder name</option><option value="balance">Highest balance</option></select>
      </div>
      {result.error && <ErrorMessage retry={result.refresh}>{result.error}</ErrorMessage>}
      {result.loading && <Loading />}
      {result.data && <>
        {result.data.items.length ? <div className="table-wrap"><table><thead><tr><th>Account holder</th><th>Account number</th><th>Type</th><th>Status</th><th>Opened</th><th className="numeric">Balance</th><th><span className="sr-only">Actions</span></th></tr></thead>
          <tbody>{result.data.items.map(account => <tr key={account.id}>
            <td><div className="table-primary"><span className="entry-icon"><UserRound size={16} /></span><div><Link to={'/accounts/' + account.id}>{account.holderName}</Link><small>{account.email}</small></div></div></td>
            <td className="mono">{account.number}</td><td>{title(account.type)}</td><td><Status value={account.status} /></td><td className="nowrap">{shortDate(account.openedAt)}</td>
            <td className="numeric amount">{money(account.balance)}</td><td><Link className="button icon quiet" to={'/accounts/' + account.id} aria-label={'View ' + account.holderName}><ArrowRight size={16} /></Link></td>
          </tr>)}</tbody></table></div> : <Empty>No accounts match your filters.</Empty>}
        <Pagination data={result.data} change={page => setFilters(previous => ({ ...previous, page }))} />
      </>}
    </section>
  </>
}

function AccountForm({ account, settings, onSaved, cancel }: { account?: Account; settings?: Settings; onSaved: (account: Account) => void; cancel: () => void }) {
  const [name, setName] = useState(account?.holderName ?? '')
  const [email, setEmail] = useState(account?.email ?? '')
  const [phone, setPhone] = useState(account?.phone ?? '')
  const [type, setType] = useState('SAVINGS')
  const [opening, setOpening] = useState('')
  const [error, setError] = useState('')
  const [fields, setFields] = useState<Record<string, string>>({})
  const [busy, setBusy] = useState(false)
  const pending = useRef(false)
  const minimum = settings && (type === 'SAVINGS' ? settings.savingsMinimum : settings.checkingMinimum)
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (pending.current) return
    setError('')
    setFields({})
    if (!/^[+0-9() .-]{7,22}$/.test(phone.trim()) || phone.replace(/\D/g, '').length < 7) {
      setFields({ phone: 'Enter a phone number with at least seven digits.' })
      return
    }
    if (!account && !validAmount(opening, true)) {
      setFields({ openingDeposit: 'Enter a non-negative amount with up to two decimal places.' })
      return
    }
    pending.current = true
    setBusy(true)
    const contact = { holderName: name.trim(), email: email.trim(), phone: phone.trim() }
    try {
      onSaved(await send<Account>(account ? '/accounts/' + account.id : '/accounts',
        account ? contact : { ...contact, type, openingDeposit: opening.trim() }, account ? 'PUT' : 'POST'))
    } catch (error) {
      setError(message(error))
      if (error instanceof ApiError) setFields(error.fields)
    } finally {
      pending.current = false
      setBusy(false)
    }
  }
  return <form className="form-content" onSubmit={submit}>
    {error && <ErrorMessage>{error}</ErrorMessage>}
    <Field label="Account holder name" error={fields.holderName}><input required maxLength={100} value={name} onChange={event => setName(event.target.value)} /></Field>
    <div className="form-grid">
      <Field label="Email address" error={fields.email}><input type="email" required maxLength={150} value={email} onChange={event => setEmail(event.target.value)} /></Field>
      <Field label="Phone number" error={fields.phone}><input type="tel" required maxLength={22} value={phone} onChange={event => setPhone(event.target.value)} /></Field>
    </div>
    {!account && <div className="form-grid">
      <Field label="Account type"><select value={type} onChange={event => setType(event.target.value)}><option value="SAVINGS">Savings</option><option value="CHECKING">Checking</option></select></Field>
      <Field label="Opening deposit (INR)" error={fields.openingDeposit} hint={minimum && 'Minimum opening deposit ' + money(minimum)}>
        <input required inputMode="decimal" value={opening} onChange={event => setOpening(event.target.value)} placeholder="0.00" />
      </Field>
    </div>}
    <div className="form-actions"><button className="button secondary" type="button" disabled={busy} onClick={cancel}>Cancel</button><button className="button primary" disabled={busy}>{busy ? 'Saving…' : account ? 'Save changes' : 'Create account'}</button></div>
  </form>
}

export function CreateAccount() {
  const navigate = useNavigate()
  const settings = useData<Settings>('/settings')
  return <><Link className="back-link" to="/accounts"><ArrowLeft size={16} />Accounts</Link><PageHeading title="New account">Create a savings or checking account with an opening deposit.</PageHeading>
    <section className="panel form-panel"><div className="panel-heading"><h2>Account information</h2></div>
      {settings.error && <ErrorMessage retry={settings.refresh}>{settings.error}</ErrorMessage>}
      {settings.loading && <Loading />}
      {settings.data && <AccountForm settings={settings.data} onSaved={account => navigate('/accounts/' + account.id)} cancel={() => navigate('/accounts')} />}
    </section></>
}

export function AccountDetails() {
  const { id } = useParams()
  const path = '/accounts/' + id
  const result = useData<Account>(path)
  const history = useData<Page<Entry>>(path + '/transactions?size=6')
  const account = result.data
  const [mode, setMode] = useState<'edit' | 'close' | 'status' | null>(null)
  const [confirmWithdrawal, setConfirmWithdrawal] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [feedback, setFeedback] = useState('')
  const pending = useRef(false)

  function resetDialog() { setMode(null); setConfirmWithdrawal(false); setError('') }

  async function apply() {
    if (!account || pending.current) return
    pending.current = true
    setBusy(true)
    setError('')
    try {
      if (mode === 'close') {
        await send(path + '/close', { withdrawRemaining: confirmWithdrawal })
        setFeedback('Account closed.')
      } else {
        await send(path + '/status', { status: account.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE' }, 'PATCH')
        setFeedback('Account status updated.')
      }
      resetDialog()
      result.refresh()
      history.refresh()
    } catch (failure) {
      setError(message(failure))
    } finally {
      pending.current = false
      setBusy(false)
    }
  }

  return <><Link className="back-link" to="/accounts"><ArrowLeft size={16} />Accounts</Link>
    {result.error && <ErrorMessage retry={result.refresh}>{result.error}</ErrorMessage>}
    {result.loading && <Loading />}
    {feedback && <div className="notice success" role="status">{feedback}</div>}
    {account && <>
      <PageHeading title={account.holderName} actions={<Link className="button secondary" to={'/statements?account=' + account.id}><FileText size={17} />Statement</Link>}>
        <span className="mono">{account.number}</span> · {title(account.type)} account
      </PageHeading>
      <div className="detail-grid">
        <section className="panel"><div className="panel-heading"><h2>Account information</h2><Status value={account.status} /></div>
          <dl className="details"><div><dt>Email</dt><dd>{account.email}</dd></div><div><dt>Phone</dt><dd>{account.phone}</dd></div><div><dt>Date opened</dt><dd>{shortDate(account.openedAt)}</dd></div><div><dt>Last updated (UTC)</dt><dd>{timeStamp(account.updatedAt)}</dd></div></dl>
          {account.status !== 'CLOSED' && <div className="detail-actions actions"><button className="button secondary small" onClick={() => setMode('edit')}>Edit contact details</button>
            <button className="button secondary small" onClick={() => setMode('status')}>{account.status === 'ACTIVE' ? 'Deactivate' : 'Activate'}</button>
            <button className="button danger small" onClick={() => setMode('close')}>Close account</button></div>}
        </section>
        <section className="panel balance-detail"><Metric label="Current balance" value={money(account.balance)} detail={'Minimum balance ' + money(account.minimumBalance)} />
          {account.status === 'ACTIVE' && <div className="actions"><Link className="button secondary small" to={'/operations/deposit?account=' + account.id}>Deposit</Link><Link className="button secondary small" to={'/operations/withdraw?account=' + account.id}>Withdraw</Link></div>}
        </section>
      </div>
      <section className="panel"><div className="panel-heading"><h2>Account activity</h2><Link className="button secondary small" to={'/transactions?account=' + account.id}>View all <ArrowRight size={15} /></Link></div>
        {history.loading && <Loading />}{history.error && <ErrorMessage retry={history.refresh}>{history.error}</ErrorMessage>}{history.data && <EntryTable items={history.data.items} showAccount={false} />}
      </section>
      {mode === 'edit' && <Dialog title="Edit account details" onClose={resetDialog}><AccountForm account={account} cancel={resetDialog} onSaved={() => { resetDialog(); result.refresh(); setFeedback('Contact details updated.') }} /></Dialog>}
      {(mode === 'close' || mode === 'status') && <Dialog title={mode === 'close' ? 'Close account' : 'Change account status'} busy={busy} onClose={resetDialog}>
        {error && <ErrorMessage>{error}</ErrorMessage>}
        {mode === 'close' ? <><p>Closing {account.number} is permanent. Its transactions and statements remain available.</p>
          {account.balance !== '0.00' && <label className="check"><input type="checkbox" checked={confirmWithdrawal} onChange={event => setConfirmWithdrawal(event.target.checked)} />Withdraw the remaining {money(account.balance)} and close the account.</label>}</>
          : <p>{account.status === 'ACTIVE' ? 'Deactivate' : 'Activate'} {account.number} for banking operations?</p>}
        <div className="form-actions"><button className="button secondary" disabled={busy} onClick={resetDialog}>Cancel</button><button className={'button ' + (mode === 'close' ? 'danger' : 'primary')} onClick={apply} disabled={busy || mode === 'close' && account.balance !== '0.00' && !confirmWithdrawal}>{busy ? 'Saving…' : 'Confirm'}</button></div>
      </Dialog>}
    </>}
  </>
}
