import { useState } from 'react'
import { ArrowLeft, Search } from 'lucide-react'
import { Link, useParams, useSearchParams } from 'react-router-dom'
import { AccountSelect, EntryTable, ErrorMessage, Field, Loading, PageHeading, Pagination } from '../components/ui'
import { useAccounts, useData } from '../hooks/useData'
import { query } from '../services/api'
import type { Entry, Page } from '../types'
import { title, transactionTypes } from '../utils/format'
import { FinancialReceipt } from './Operations'

export function Transactions() {
  const [search] = useSearchParams()
  const [filters, setFilters] = useState({ account: search.get('account') ?? '', type: '', search: '', start: '', end: '', sort: 'newest', page: 0 })
  const accounts = useAccounts()
  const invalidRange = Boolean(filters.start && filters.end && filters.start > filters.end)
  const result = useData<Page<Entry>>(invalidRange ? null : query('/transactions', filters))
  function change(key: Exclude<keyof typeof filters, 'page'>, value: string) {
    setFilters(previous => ({ ...previous, [key]: value, page: 0 }))
  }
  return <>
    <PageHeading title="Transactions">Search the ledger and open individual receipts.</PageHeading>
    <section className="panel">
      <div className="panel-heading"><h2>Transaction ledger</h2>{result.data && <span className="count-badge">{result.data.total} {result.data.total === 1 ? 'transaction' : 'transactions'}</span>}</div>
      <div className="filters"><label className="search"><Search size={17} /><input aria-label="Search transaction reference" placeholder="Search transaction reference" value={filters.search} onChange={event => change('search', event.target.value)} /></label>
        <select aria-label="Transaction type" value={filters.type} onChange={event => change('type', event.target.value)}><option value="">All transaction types</option>
          {transactionTypes.map(type => <option key={type} value={type}>{title(type)}</option>)}</select>
        <select aria-label="Sort transactions" value={filters.sort} onChange={event => change('sort', event.target.value)}><option value="newest">Newest first</option><option value="oldest">Oldest first</option></select>
      </div>
      <div className="filters date-filters">
        <AccountSelect accounts={accounts.data ?? []} value={filters.account} onChange={value => change('account', value)} label="Filter by account" masked={false} />
        <Field label="From (UTC)"><input type="date" value={filters.start} onChange={event => change('start', event.target.value)} /></Field>
        <Field label="To (UTC)"><input type="date" value={filters.end} onChange={event => change('end', event.target.value)} /></Field>
        <button className="button secondary" onClick={() => setFilters({ account: '', type: '', search: '', start: '', end: '', sort: 'newest', page: 0 })}>Clear filters</button>
      </div>
      {accounts.error && <ErrorMessage retry={accounts.refresh}>{accounts.error}</ErrorMessage>}
      {invalidRange && <ErrorMessage>End date must be on or after the start date.</ErrorMessage>}
      {result.error && <ErrorMessage retry={result.refresh}>{result.error}</ErrorMessage>}{result.loading && <Loading />}
      {result.data && <><EntryTable items={result.data.items} /><Pagination data={result.data} change={page => setFilters(previous => ({ ...previous, page }))} /></>}
    </section>
  </>
}

export function TransactionDetails() {
  const { id } = useParams()
  const result = useData<Entry>('/transactions/' + id)
  const entry = result.data
  return <><div className="no-print"><Link className="back-link" to="/transactions"><ArrowLeft size={16} />Transactions</Link>
    <PageHeading title="Transaction details" actions={entry && <Link to={'/accounts/' + entry.accountId} className="button secondary">View account</Link>}>{entry?.reference}</PageHeading></div>
    {result.loading && <Loading />}{result.error && <ErrorMessage retry={result.refresh}>{result.error}</ErrorMessage>}
    {entry && <FinancialReceipt entry={entry} />}
  </>
}
