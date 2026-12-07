import { Navigate, Route, Routes } from 'react-router-dom'
import Layout from './components/Layout'
import Dashboard from './pages/Dashboard'
import { Accounts, AccountDetails, CreateAccount } from './pages/Accounts'
import Operations from './pages/Operations'
import { Transactions, TransactionDetails } from './pages/Transactions'
import Statements from './pages/Statements'
import { InterestPage, SettingsPage } from './pages/Administration'

export default function App() {
  return <Routes><Route element={<Layout />}>
    <Route index element={<Dashboard />} />
    <Route path="accounts" element={<Accounts />} />
    <Route path="accounts/new" element={<CreateAccount />} />
    <Route path="accounts/:id" element={<AccountDetails />} />
    <Route path="operations" element={<Navigate to="/operations/deposit" replace />} />
    <Route path="operations/:kind" element={<Operations />} />
    <Route path="transactions" element={<Transactions />} />
    <Route path="transactions/:id" element={<TransactionDetails />} />
    <Route path="statements" element={<Statements />} />
    <Route path="interest" element={<InterestPage />} />
    <Route path="settings" element={<SettingsPage />} />
    <Route path="*" element={<Navigate to="/" replace />} />
  </Route></Routes>
}
