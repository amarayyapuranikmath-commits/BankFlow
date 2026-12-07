import { useState } from 'react'
import { ArrowLeftRight, CalendarDays, ChevronDown, CircleDollarSign, FileText, Landmark, LayoutDashboard, Menu, PanelLeftClose, PanelLeftOpen, ReceiptText, Settings2, X } from 'lucide-react'
import { Link, NavLink, Outlet, useLocation } from 'react-router-dom'
import { Brand } from './ui'

const groups = [
  { label: 'Workspace', links: [
    { path: '/', label: 'Overview', icon: LayoutDashboard },
    { path: '/accounts', label: 'Accounts', icon: Landmark },
    { path: '/operations', label: 'Banking operations', icon: ArrowLeftRight },
    { path: '/transactions', label: 'Transactions', icon: ReceiptText },
    { path: '/statements', label: 'Statements', icon: FileText },
  ] },
  { label: 'Administration', links: [
    { path: '/interest', label: 'Interest', icon: CircleDollarSign },
    { path: '/settings', label: 'Settings', icon: Settings2 },
  ] },
]

export default function Layout() {
  const { pathname } = useLocation()
  const current = groups.flatMap(group => group.links).find(link => link.path === '/' ? pathname === '/' : pathname.startsWith(link.path))
  const [collapsed, setCollapsed] = useState(false)
  const [open, setOpen] = useState(false)
  const currentDate = new Intl.DateTimeFormat('en-IN', { weekday: 'short', day: 'numeric', month: 'long', year: 'numeric' }).format(new Date())
  const Collapse = collapsed ? PanelLeftOpen : PanelLeftClose
  return <div className={'shell' + (collapsed ? ' collapsed' : '') + (open ? ' mobile-open' : '')}>
    <a href="#main" className="skip">Skip to content</a>
    {open && <button className="scrim" onClick={() => setOpen(false)} aria-label="Close navigation" />}
    <aside id="navigation" className="sidebar">
      <div className="sidebar-brand"><Link to="/" aria-label="BankFlow home" onClick={() => setOpen(false)}><Brand /></Link>
        <button className="button icon quiet sidebar-toggle" onClick={() => setCollapsed(!collapsed)} aria-label={collapsed ? 'Expand navigation' : 'Collapse navigation'}><Collapse size={17} /></button>
        <button className="button icon quiet mobile-close" onClick={() => setOpen(false)} aria-label="Close navigation"><X size={19} /></button>
      </div>
      <nav aria-label="Main navigation">
        {groups.map(group => <div className="nav-group" key={group.label}>
          <div className="nav-label">{group.label}</div>
          {group.links.map(({ path, label, icon: Icon }) => <NavLink end={path === '/'} key={path} to={path} title={label} onClick={() => setOpen(false)}>
            <Icon size={18} strokeWidth={1.75} /><span>{label}</span>
          </NavLink>)}
        </div>)}
      </nav>
      <div className="sidebar-footer"><div className="workspace-mark"><Landmark size={16} /></div><div><strong>BankFlow Workspace</strong><small>CodeNova · Batch 02</small></div></div>
    </aside>
    <div className="main-shell">
      <header className="topbar"><div className="breadcrumb"><button className="button icon quiet mobile-menu" onClick={() => setOpen(!open)} aria-label="Open navigation" aria-controls="navigation" aria-expanded={open}><Menu size={21} /></button><span>Workspace</span><ChevronDown className="crumb-arrow" size={14} /><strong>{current?.label || 'Overview'}</strong></div>
      <div className="top-meta"><span className="top-date"><CalendarDays size={16} />{currentDate}</span><span className="local-badge"><i />Local demo</span></div></header>
      <main id="main" tabIndex={-1}><Outlet /></main>
    </div>
  </div>
}
