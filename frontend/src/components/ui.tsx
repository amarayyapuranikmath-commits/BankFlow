import { cloneElement, useEffect, useId, useRef } from 'react'
import type { ReactElement, ReactNode } from 'react'
import { AlertCircle, ArrowDownLeft, ArrowLeftRight, ArrowUpRight, ChevronLeft, ChevronRight, Inbox, LoaderCircle, X } from 'lucide-react'
import { Link } from 'react-router-dom'
import type { Account, Entry, Page } from '../types'
import { mask, money, shortDate, title } from '../utils/format'

export function Brand() {
  return <span className="brand"><img src="/bankflow.svg" alt="" /><span>Bank<span>Flow</span></span></span>
}

export function PageHeading({ title: heading, children, actions }: { title: string; children?: ReactNode; actions?: ReactNode }) {
  return <div className="page-heading"><div><h1>{heading}</h1>{children && <p>{children}</p>}</div>{actions && <div className="actions">{actions}</div>}</div>
}

export function ErrorMessage({ children, retry }: { children: ReactNode; retry?: () => void }) {
  return <div role="alert" className="notice error"><AlertCircle size={18} /><div>{children}</div>{retry && <button className="button small secondary" onClick={retry}>Try again</button>}</div>
}

export function Loading() {
  return <div className="empty" role="status"><LoaderCircle className="animate-spin" size={22} /> Loading records…</div>
}

export function Empty({ children }: { children: ReactNode }) {
  return <div className="empty"><Inbox size={23} />{children}</div>
}

type FieldControl = ReactElement<{ id?: string; 'aria-describedby'?: string; 'aria-invalid'?: boolean }>

export function Field({ label, children, error, hint }: { label: string; children: FieldControl; error?: string; hint?: ReactNode }) {
  const id = useId()
  const messageId = error || hint ? id + '-message' : undefined
  return <div className="field"><label htmlFor={id}>{label}</label>
    {cloneElement(children, { id, 'aria-describedby': messageId, 'aria-invalid': error ? true : undefined })}
    {(error || hint) && <small id={messageId} className={error ? 'field-error' : undefined}>{error || hint}</small>}
  </div>
}

export function AccountSelect({ accounts, value, onChange, label = 'Account', masked = true, disabled = false }:
  { accounts: Account[]; value: string; onChange: (value: string) => void; label?: string; masked?: boolean; disabled?: boolean }) {
  return <Field label={label}><select value={value} disabled={disabled} onChange={event => onChange(event.target.value)}>
    <option value="">Select an account</option>
    {accounts.map(account => <option key={account.id} value={account.id}>{account.holderName} · {masked ? mask(account.number) : account.number} · {title(account.type)}</option>)}
  </select></Field>
}

export function Metric({ label, value, detail }: { label: string; value: ReactNode; detail?: ReactNode }) {
  return <div className="metric"><div>{label}</div><strong>{value}</strong>{detail && <small>{detail}</small>}</div>
}

export function Status({ value }: { value: string }) {
  return <span className={'status ' + value.toLowerCase()}><span />{title(value)}</span>
}

export function Pagination({ data, change }: { data: Page<unknown>; change: (page: number) => void }) {
  return <div className="pagination"><span>{data.total ? `${data.page * data.size + 1}–${Math.min((data.page + 1) * data.size, data.total)} of ${data.total}` : '0 records'}</span>
    <div className="actions"><button className="button secondary icon" disabled={data.page <= 0} aria-label="Previous page" onClick={() => change(data.page - 1)}><ChevronLeft size={17} /></button>
      <span>Page {data.page + 1} of {Math.max(data.totalPages, 1)}</span>
      <button className="button secondary icon" disabled={data.page + 1 >= data.totalPages} aria-label="Next page" onClick={() => change(data.page + 1)}><ChevronRight size={17} /></button></div>
  </div>
}

export function EntryIcon({ entry }: { entry: Entry }) {
  const transfer = entry.type.startsWith('TRANSFER')
  const incoming = entry.credit !== '0.00' || entry.type === 'OPENING_DEPOSIT'
  const Icon = transfer ? ArrowLeftRight : incoming ? ArrowDownLeft : ArrowUpRight
  return <span className={'entry-icon ' + (transfer ? 'transfer' : incoming ? 'incoming' : 'outgoing')}><Icon size={17} /></span>
}

export function EntryAmount({ entry }: { entry: Entry }) {
  const debit = entry.debit !== '0.00'
  return <span className={debit ? 'amount debit' : 'amount credit'}>{debit ? '−' : entry.credit !== '0.00' ? '+' : ''}{money(debit ? entry.debit : entry.credit)}</span>
}

export function EntryTable({ items, showAccount = true }: { items: Entry[]; showAccount?: boolean }) {
  if (!items.length) return <Empty>No transactions match these filters.</Empty>
  return <div className="table-wrap"><table>
    <thead><tr><th>Transaction</th>{showAccount && <th>Account</th>}<th>Date <span className="muted">(UTC)</span></th><th className="numeric">Amount</th><th className="numeric">Balance after</th></tr></thead>
    <tbody>{items.map(entry => <tr key={entry.id}>
      <td><div className="table-primary"><EntryIcon entry={entry} /><div><Link to={'/transactions/' + entry.id}>{title(entry.type)}</Link><small className="mono">{entry.reference}</small></div></div></td>
      {showAccount && <td><Link to={'/accounts/' + entry.accountId}>{entry.holderName}</Link><small className="mono">{entry.accountNumber}</small></td>}
      <td className="nowrap">{shortDate(entry.occurredAt)}</td><td className="numeric"><EntryAmount entry={entry} /></td><td className="numeric">{money(entry.balanceAfter)}</td>
    </tr>)}</tbody>
  </table></div>
}

export function Dialog({ title: heading, children, onClose, busy }: { title: string; children: ReactNode; onClose: () => void; busy?: boolean }) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const dialog = ref.current!
    dialog.showModal()
    return () => dialog.close()
  }, [])
  return <dialog ref={ref} className="dialog" aria-labelledby="dialog-title" onCancel={event => { event.preventDefault(); if (!busy) onClose() }}>
    <div className="panel-heading"><h2 id="dialog-title">{heading}</h2><button className="button icon quiet" disabled={busy} onClick={onClose} aria-label="Close dialog"><X size={19} /></button></div>
    <div className="dialog-body">{children}</div>
  </dialog>
}
