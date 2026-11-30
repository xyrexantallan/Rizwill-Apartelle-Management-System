import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { AppLayout } from './components';
import { AuthProvider, RequireAuth, RequireLandlord } from './context/AuthContext';
import { AuditTrailPage } from './pages/AuditTrailPage';
import { BillingPage } from './pages/BillingPage';
import { BlocklistPage } from './pages/BlocklistPage';
import { DashboardPage } from './pages/DashboardPage';
import { ForgotPasswordPage } from './pages/ForgotPasswordPage';
import { LoginPage } from './pages/LoginPage';
import { MyAccountPage } from './pages/MyAccountPage';
import { OverdueBillsPage } from './pages/OverdueBillsPage';
import { PaymentsPage } from './pages/PaymentsPage';
import { ReceiptPage } from './pages/ReceiptPage';
import { RepairApprovalsPage } from './pages/RepairApprovalsPage';
import { RepairRequestsPage } from './pages/RepairRequestsPage';
import { ResetPasswordPage } from './pages/ResetPasswordPage';
import { RoomsPage } from './pages/RoomsPage';
import { SettingsPage } from './pages/SettingsPage';
import { TenantsPage } from './pages/TenantsPage';
import { TenantStatementPage } from './pages/TenantStatementPage';
import { UsersPage } from './pages/UsersPage';
import { VisitorLogPage } from './pages/VisitorLogPage';
export function App() {
    return (<BrowserRouter>
      <AuthProvider>
        <Routes>
          {/* Public authentication routes */}
          <Route path="/login" element={<LoginPage />}/>
          <Route path="/forgot-password" element={<ForgotPasswordPage />}/>
          <Route path="/reset-password" element={<ResetPasswordPage />}/>

          {/* Authenticated routes share one persistent AppLayout so the sidebar never remounts */}
          <Route path="/" element={<Navigate to="/dashboard" replace/>}/>
          <Route element={<RequireAuth>
                <AppLayout />
              </RequireAuth>}>
            <Route path="/dashboard" element={<DashboardPage />}/>
            <Route path="/rooms" element={<RoomsPage />}/>
            <Route path="/tenants" element={<TenantsPage />}/>
            <Route path="/tenants/:id/statement" element={<TenantStatementPage />}/>
            <Route path="/billing" element={<BillingPage />}/>
            <Route path="/billing/overdue" element={<OverdueBillsPage />}/>
            <Route path="/overdue" element={<OverdueBillsPage />}/>
            <Route path="/payments" element={<PaymentsPage />}/>
            <Route path="/payments/:id/receipt" element={<ReceiptPage />}/>
            <Route path="/repairs" element={<RepairRequestsPage />}/>
            <Route path="/repairs/approvals" element={<RequireLandlord>
                  <RepairApprovalsPage />
                </RequireLandlord>}/>
            <Route path="/visitors" element={<VisitorLogPage />}/>
            <Route path="/blocklist" element={<BlocklistPage />}/>
            <Route path="/users" element={<RequireLandlord>
                  <UsersPage />
                </RequireLandlord>}/>
            <Route path="/audit" element={<RequireLandlord>
                  <AuditTrailPage />
                </RequireLandlord>}/>
            <Route path="/settings" element={<RequireLandlord>
                  <SettingsPage />
                </RequireLandlord>}/>
            <Route path="/account" element={<MyAccountPage />}/>
          </Route>

          <Route path="*" element={<Navigate to="/dashboard" replace/>}/>
        </Routes>
      </AuthProvider>
    </BrowserRouter>);
}
export default App;
