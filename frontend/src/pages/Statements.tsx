import { useState } from 'react'
import type { FormEvent } from 'react'
import { Download, FileText, Printer } from 'lucide-react'
import { useSearchParams } from 'react-router-dom'
import { AccountSelect, Brand, Empty, ErrorMessage, Field, Loading, Metric, PageHeading } from '../components/ui'
import { useAccounts, useData } from '../hooks/useData'
import { download, message, query } from '../services/api'
import type { Statement } from '../types'
import { money, shortDate, timeStamp, title, utcDate } from '../utils/format'

export default function Statements() {
  const [search] = useSearchParams()
  const [account, setAccount] = useState(search.get('account') ?? '')
  const [start, setStart] = useState(utcDate(29))
  const [end, setEnd] = useState(utcDate())
  const [selection, setSelection] = useState<{ account: string; start: string; end: string } | null>(null)
  const [error, setError] = useState('')
  const [exporting, setExporting] = useState(false)
  const accounts = useAccounts()
  const result = useData<Statement>(selection && query('/accounts/' + selection.account + '/statement', { start: selection.start, end: selection.end }))
  const statement = result.data

  function generate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!account || !start || !end) { setError('Choose an account, start date, and end date.'); return }
    if (start > end) { setError('End date must be on or after the start date.'); return }
    setError('')
    if (selection?.account === account && selection.start === start && selection.end === end) result.refresh()
    else setSelection({ account, start, end })
  }

  async function exportStatement(format: 'csv' | 'txt') {
    if (!selection || !statement || exporting) return
    setExporting(true)
    setError('')
    try {
      await download(query('/accounts/' + selection.account + '/statement/export', {
        start: selection.start, end: selection.end, format,
      }), `BankFlow-${statement.account.number}-${selection.start}-${selection.end}.${format}`)
    } catch (error) {
      setError(message(error))
    } finally {
      setExporting(false)
    }
  }

  return <>
    <div className="no-print"><PageHeading title="Statements">Generate, download, or print an account statement.</PageHeading>
      <section className="panel">
        <div className="panel-heading"><h2>Statement period</h2></div>
        {accounts.loading && <Loading />}
        {accounts.error && <ErrorMessage retry={accounts.refresh}>{accounts.error}</ErrorMessage>}
        {accounts.data && <form className="filters date-filters statement-filters" onSubmit={generate}>
          <AccountSelect accounts={accounts.data} value={account} onChange={setAccount} masked={false} />
          <Field label="Start date (UTC)"><input required type="date" value={start} onChange={event => setStart(event.target.value)} /></Field>
          <Field label="End date (UTC)"><input required type="date" value={end} onChange={event => setEnd(event.target.value)} /></Field>
          <button className="button primary" disabled={result.loading}><FileText size={16} />Generate statement</button>
        </form>}
        {error && <ErrorMessage>{error}</ErrorMessage>}
      </section>
      {result.error && <ErrorMessage retry={result.refresh}>{result.error}</ErrorMessage>}{result.loading && <Loading />}
      {!selection && <section className="panel"><Empty>Choose an account and a date range to view its statement.</Empty></section>}
      {statement && <div className="actions statement-actions">
        <button className="button secondary" disabled={exporting} onClick={() => exportStatement('csv')}><Download size={17} />CSV</button>
        <button className="button secondary" disabled={exporting} onClick={() => exportStatement('txt')}><Download size={17} />Text</button>
        <button className="button secondary" onClick={() => window.print()}><Printer size={17} />Print</button>
      </div>}
    </div>
    {statement && <article className="panel statement printable">
      <div className="statement-heading"><Brand /><div><h2>Account statement</h2><p>Generated {timeStamp(statement.generatedAt)} UTC</p></div></div>
      <dl className="details statement-meta">
        <div><dt>Account holder</dt><dd>{statement.account.holderName}</dd></div><div><dt>Account number</dt><dd className="mono">{statement.account.number}</dd></div>
        <div><dt>Account type</dt><dd>{title(statement.account.type)}</dd></div><div><dt>Statement period</dt><dd>{shortDate(statement.start)} – {shortDate(statement.end)}</dd></div>
        <div><dt>Organization</dt><dd>{statement.organizationName}</dd></div><div><dt>Currency</dt><dd>INR</dd></div>
      </dl>
      <div className="statement-totals"><Metric label="Opening balance" value={money(statement.openingBalance)} /><Metric label="Total credits" value={money(statement.credits)} /><Metric label="Total debits" value={money(statement.debits)} /><Metric label="Closing balance" value={money(statement.closingBalance)} /></div>
      {statement.transactions.length ? <div className="table-wrap"><table><thead><tr><th>Date and time (UTC)</th><th>Reference</th><th>Description</th><th className="numeric">Debit</th><th className="numeric">Credit</th><th className="numeric">Running balance</th></tr></thead>
        <tbody>{statement.transactions.map(entry => <tr key={entry.id}><td className="nowrap">{timeStamp(entry.occurredAt)}</td><td className="mono">{entry.reference}</td><td>{entry.description || title(entry.type)}</td><td className="numeric">{money(entry.debit)}</td><td className="numeric">{money(entry.credit)}</td><td className="numeric">{money(entry.balanceAfter)}</td></tr>)}</tbody></table></div> : <Empty>No transactions during this statement period.</Empty>}
    </article>}
  </>
}
