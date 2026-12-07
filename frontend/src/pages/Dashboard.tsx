import { useState } from 'react'
import { ArrowDownLeft, ArrowLeftRight, ArrowRight, ArrowUpRight, Landmark, Plus, Wallet } from 'lucide-react'
import { Link } from 'react-router-dom'
import { EntryTable, ErrorMessage, Loading, Metric, PageHeading } from '../components/ui'
import { useData } from '../hooks/useData'
import { query } from '../services/api'
import type { Activity, Dashboard as DashboardData } from '../types'
import { money, shortDate, utcDate } from '../utils/format'

function CashChart({ activity }: { activity: Activity[] }) {
  const max = Math.max(1, ...activity.flatMap(day => [Number(day.deposits), Number(day.withdrawals)]))
  const scale = max === 1 ? 1 : Math.ceil(max / 1000) * 1000
  return <div className="chart" aria-label="Daily deposit and withdrawal amounts">
    <div className="chart-grid" aria-hidden="true">{[1, .75, .5, .25, 0].map(step => <div key={step}><span>{step ? '₹' + new Intl.NumberFormat('en-IN', { notation: 'compact' }).format(scale * step) : '₹0'}</span><i /></div>)}</div>
    <div className="chart-bars">{activity.map(day => <div key={day.date} className="bar-pair" title={shortDate(day.date) + ' · Deposits ' + money(day.deposits) + ' · Withdrawals ' + money(day.withdrawals)}>
      <div className="bar deposit" style={{ height: 100 * Number(day.deposits) / scale + '%' }} />
      <div className="bar withdrawal" style={{ height: 100 * Number(day.withdrawals) / scale + '%' }} />
    </div>)}</div>
    <div className="chart-labels">{activity.filter((_, index) => index === 0 || index === activity.length - 1 || index % Math.ceil(activity.length / 4) === 0)
      .map(day => <span key={day.date}>{shortDate(day.date).split(' ').slice(0, 2).join(' ')}</span>)}</div>
  </div>
}

export default function Dashboard() {
  const [period, setPeriod] = useState('30')
  const result = useData<DashboardData>(query('/dashboard', { start: utcDate(Number(period) - 1), end: utcDate() }))
  const data = result.data
  return <>
    <PageHeading title="Overview" actions={<><Link to="/operations/transfer" className="button secondary"><ArrowLeftRight size={17} />Transfer funds</Link><Link to="/accounts/new" className="button primary"><Plus size={18} />New account</Link></>}>
      Monitor accounts, balances, and activity across your workspace.
    </PageHeading>
    <div className="section-heading"><h2>Banking summary</h2><select aria-label="Reporting period" value={period} onChange={event => setPeriod(event.target.value)}>
        <option value="7">Last 7 days</option><option value="30">Last 30 days</option><option value="90">Last 90 days</option>
    </select></div>
    {result.error && <ErrorMessage retry={result.refresh}>{result.error}</ErrorMessage>}
    {result.loading && <Loading />}
    {data && <>
      <div className="summary-grid">
        <section className="panel balance-card"><div><span className="summary-icon"><Wallet size={19} /></span><span>Total account balances</span></div>
          <strong>{money(data.totalBalances)}</strong><small>Combined balance across all accounts</small></section>
        <section className="panel account-summary"><span className="summary-icon"><Landmark size={19} /></span>
          <Metric label="Total accounts" value={data.totalAccounts} detail={data.activeAccounts + ' active accounts'} />
          <Link to="/accounts" className="text-link">Manage accounts <ArrowRight size={15} /></Link>
        </section>
        <section className="panel flow-summary" aria-label="Period transaction totals">
          <div><span className="entry-icon incoming"><ArrowDownLeft size={17} /></span><span>Deposits</span><strong>{money(data.deposits)}</strong></div>
          <div><span className="entry-icon outgoing"><ArrowUpRight size={17} /></span><span>Withdrawals</span><strong>{money(data.withdrawals)}</strong></div>
          <div><span className="entry-icon transfer"><ArrowLeftRight size={17} /></span><span>Transfers</span><strong>{money(data.transfers)}</strong></div>
        </section>
      </div>
      <div className="dashboard-grid">
        <section className="panel activity-panel"><div className="panel-heading"><div><h2>Cash flow activity</h2><p>{shortDate(data.start)} – {shortDate(data.end)}</p></div>
          <div className="legend"><span><i />Deposits</span><span><i />Withdrawals</span></div></div>
          {data.deposits === '0.00' && data.withdrawals === '0.00' ? <div className="empty chart-empty">No external cash flow in this period.</div> : <CashChart activity={data.activity} />}
        </section>
        <section className="panel mix-panel"><div className="panel-heading"><div><h2>Account mix</h2><p>Distribution by account type</p></div></div>
          <div className="mix-content">
            {data.totalAccounts > 0 && <div className="mix-bar" aria-hidden="true"><i style={{ flexGrow: data.savingsAccounts }} /><i style={{ flexGrow: data.checkingAccounts }} /></div>}
            <div><span><i />Savings accounts</span><strong>{data.savingsAccounts}</strong></div>
            <div><span><i />Checking accounts</span><strong>{data.checkingAccounts}</strong></div>
            <Link to="/accounts" className="text-link">View account directory <ArrowRight size={15} /></Link>
          </div>
        </section>
      </div>
      <section className="panel"><div className="panel-heading"><div><h2>Recent transactions</h2><p>Latest entries posted to the ledger</p></div>
        <Link to="/transactions" className="button secondary small">View all <ArrowRight size={15} /></Link></div><EntryTable items={data.recent} /></section>
    </>}
  </>
}
