import { Suspense, lazy } from 'react';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { AlertBanner, AppLayout, ErrorBoundary, LoadingState } from './components';
import { AuthProvider, RequireAuth, RequireLandlord } from './context/AuthContext';
import { useAuth } from './context/useAuth';

const AuditTrailPage = lazy(() => import('./pages/AuditTrailPage').then((m) => ({ default: m.AuditTrailPage })));
const BillingPage = lazy(() => import('./pages/BillingPage').then((m) => ({ default: m.BillingPage })));
const BlocklistPage = lazy(() => import('./pages/BlocklistPage').then((m) => ({ default: m.BlocklistPage })));
const DashboardPage = lazy(() => import('./pages/DashboardPage').then((m) => ({ default: m.DashboardPage })));
const ForgotPasswordPage = lazy(() =>
    import('./pages/ForgotPasswordPage').then((m) => ({ default: m.ForgotPasswordPage }))
);
const LoginPage = lazy(() => import('./pages/LoginPage').then((m) => ({ default: m.LoginPage })));
const MyAccountPage = lazy(() => import('./pages/MyAccountPage').then((m) => ({ default: m.MyAccountPage })));
const OverdueBillsPage = lazy(() =>
    import('./pages/OverdueBillsPage').then((m) => ({ default: m.OverdueBillsPage }))
);
const PaymentsPage = lazy(() => import('./pages/PaymentsPage').then((m) => ({ default: m.PaymentsPage })));
const ReceiptPage = lazy(() => import('./pages/ReceiptPage').then((m) => ({ default: m.ReceiptPage })));
const RepairApprovalsPage = lazy(() =>
    import('./pages/RepairApprovalsPage').then((m) => ({ default: m.RepairApprovalsPage }))
);
const RepairRequestsPage = lazy(() =>
    import('./pages/RepairRequestsPage').then((m) => ({ default: m.RepairRequestsPage }))
);
const ResetPasswordPage = lazy(() =>
    import('./pages/ResetPasswordPage').then((m) => ({ default: m.ResetPasswordPage }))
);
const RoomsPage = lazy(() => import('./pages/RoomsPage').then((m) => ({ default: m.RoomsPage })));
const SettingsPage = lazy(() => import('./pages/SettingsPage').then((m) => ({ default: m.SettingsPage })));
const TenantsPage = lazy(() => import('./pages/TenantsPage').then((m) => ({ default: m.TenantsPage })));
const TenantStatementPage = lazy(() =>
    import('./pages/TenantStatementPage').then((m) => ({ default: m.TenantStatementPage }))
);
const UsersPage = lazy(() => import('./pages/UsersPage').then((m) => ({ default: m.UsersPage })));
const VisitorLogPage = lazy(() => import('./pages/VisitorLogPage').then((m) => ({ default: m.VisitorLogPage })));

function SessionRecoveryGate({ children }) {
    const { isAuthenticated, user, loading, sessionError, retrySession, logout } = useAuth();
    if (!loading && (!isAuthenticated || !user) && sessionError) {
        return (
            <div className="auth-page">
                <div className="auth-sheet">
                    <AlertBanner
                        variant="error"
                        title="Unable to verify session"
                        message={sessionError}
                        primaryAction={{
                            label: 'Retry',
                            onClick: () => void retrySession(),
                        }}
                        secondaryAction={{
                            label: 'Sign out',
                            onClick: () => void logout(),
                        }}
                    />
                </div>
            </div>
        );
    }
    return children;
}

export function App() {
    return (
        <BrowserRouter>
            <AuthProvider>
                <ErrorBoundary>
                    <Suspense fallback={<LoadingState label="Loading page" />}>
                        <Routes>
                            {/* Public authentication routes */}
                            <Route path="/login" element={<LoginPage />} />
                            <Route path="/forgot-password" element={<ForgotPasswordPage />} />
                            <Route path="/reset-password" element={<ResetPasswordPage />} />

                            {/* Authenticated routes share one persistent AppLayout so the sidebar never remounts */}
                            <Route path="/" element={<Navigate to="/dashboard" replace />} />
                            <Route
                                element={
                                    <SessionRecoveryGate>
                                        <RequireAuth>
                                            <AppLayout />
                                        </RequireAuth>
                                    </SessionRecoveryGate>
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
                                <Route
                                    path="/audit"
                                    element={
                                        <RequireLandlord>
                                            <AuditTrailPage />
                                        </RequireLandlord>
                                    }
                                />
                                <Route
                                    path="/settings"
                                    element={
                                        <RequireLandlord>
                                            <SettingsPage />
                                        </RequireLandlord>
                                    }
                                />
                                <Route path="/account" element={<MyAccountPage />} />
                            </Route>

                            <Route path="*" element={<Navigate to="/dashboard" replace />} />
                        </Routes>
                    </Suspense>
                </ErrorBoundary>
            </AuthProvider>
        </BrowserRouter>
    );
}

export default App;
