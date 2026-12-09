import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { AppLayout } from '../shared/components';
import { AuthProvider, RequireAuth, RequireLandlord } from '../shared/context/AuthContext';
import { ForgotPasswordPage, LoginPage, ResetPasswordPage } from '../features/auth';
import {
    BillingPage,
    OverdueBillsPage,
    PaymentsPage,
    ReceiptPage,
    TenantStatementPage,
} from '../features/billing';
import { DashboardPage } from '../features/dashboard';
import { RepairApprovalsPage, RepairRequestsPage } from '../features/repairs';
import { RoomsPage } from '../features/rooms';
import { TenantsPage } from '../features/tenants';
import { MyAccountPage, UsersPage } from '../features/users';
import { BlocklistPage, VisitorLogPage } from '../features/visitors';

export function App() {
    return (
        <BrowserRouter>
            <AuthProvider>
                <Routes>
                    <Route path="/login" element={<LoginPage />} />
                    <Route path="/forgot-password" element={<ForgotPasswordPage />} />
                    <Route path="/reset-password" element={<ResetPasswordPage />} />

                    <Route path="/" element={<Navigate to="/dashboard" replace />} />
                    <Route
                        element={
                            <RequireAuth>
                                <AppLayout />
                            </RequireAuth>
                        }
                    >
                        <Route path="/dashboard" element={<DashboardPage />} />
                        <Route path="/rooms" element={<RoomsPage />} />
                        <Route path="/tenants" element={<TenantsPage />} />
                        <Route path="/tenants/:id/statement" element={<TenantStatementPage />} />
                        <Route path="/billing" element={<BillingPage />} />
                        <Route path="/billing/overdue" element={<OverdueBillsPage />} />
                        <Route path="/overdue" element={<OverdueBillsPage />} />
                        <Route path="/payments" element={<PaymentsPage />} />
                        <Route path="/payments/:id/receipt" element={<ReceiptPage />} />
                        <Route path="/repairs" element={<RepairRequestsPage />} />
                        <Route
                            path="/repairs/approvals"
                            element={
                                <RequireLandlord>
                                    <RepairApprovalsPage />
                                </RequireLandlord>
                            }
                        />
                        <Route path="/visitors" element={<VisitorLogPage />} />
                        <Route path="/blocklist" element={<BlocklistPage />} />
                        <Route
                            path="/users"
                            element={
                                <RequireLandlord>
                                    <UsersPage />
                                </RequireLandlord>
                            }
                        />
                        <Route path="/account" element={<MyAccountPage />} />
                    </Route>

                    <Route path="*" element={<Navigate to="/dashboard" replace />} />
                </Routes>
            </AuthProvider>
        </BrowserRouter>
    );
}

export default App;
