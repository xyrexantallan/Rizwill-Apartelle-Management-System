import { useCallback, useEffect, useMemo, useState } from 'react';
import { Navigate, useLocation, useNavigate } from 'react-router-dom';
import { ApiError, apiGet, apiPost, clearAuthToken, getAuthToken, onUnauthorized, setAuthToken } from '../api/client';
import { AlertBanner } from '../components/AlertBanner';
import { LoadingState } from '../components/LoadingState';
import { extractApiErrorMessage } from '../utils/apiHelpers';
import { AuthContext, useAuth } from './useAuth';

function isAuthRejection(err) {
    return err instanceof ApiError && (err.status === 401 || err.status === 403);
}

function SessionRecoveryCard({ error, loading, onRetry, onLogout }) {
    return (
        <div className="auth-page">
            <div className="auth-sheet">
                <AlertBanner
                    variant="error"
                    title="Unable to verify session"
                    message={error}
                    primaryAction={{
                        label: loading ? 'Retrying…' : 'Retry',
                        onClick: () => void onRetry(),
                        disabled: loading,
                    }}
                    secondaryAction={{
                        label: 'Sign out',
                        onClick: () => void onLogout(),
                        disabled: loading,
                    }}
                />
            </div>
        </div>
    );
}

export function AuthProvider({ children }) {
    const [user, setUser] = useState(null);
    const [token, setToken] = useState(() => getAuthToken());
    const [loading, setLoading] = useState(() => Boolean(getAuthToken()));
    const [sessionError, setSessionError] = useState(null);
    const navigate = useNavigate();

    const refreshUser = useCallback(async () => {
        const activeToken = getAuthToken();
        if (!activeToken) {
            setUser(null);
            setToken(null);
            setSessionError(null);
            setLoading(false);
            return null;
        }
        try {
            const profile = await apiGet('/account', {
                skipUnauthorizedRedirect: true,
            });
            setUser(profile);
            setToken(activeToken);
            setSessionError(null);
            return profile;
        }
        catch (err) {
            if (isAuthRejection(err)) {
                clearAuthToken();
                setUser(null);
                setToken(null);
                setSessionError(null);
                return null;
            }
            setSessionError(
                extractApiErrorMessage(err, 'Unable to reach the server to verify your session. Please retry.')
            );
            return null;
        }
        finally {
            setLoading(false);
        }
    }, []);

    useEffect(() => {
        const activeToken = getAuthToken();
        if (!activeToken)
            return;
        let cancelled = false;
        apiGet('/account', { skipUnauthorizedRedirect: true })
            .then((profile) => {
                if (cancelled)
                    return;
                setUser(profile);
                setToken(activeToken);
                setSessionError(null);
            })
            .catch((err) => {
                if (cancelled)
                    return;
                if (isAuthRejection(err)) {
                    clearAuthToken();
                    setUser(null);
                    setToken(null);
                    setSessionError(null);
                    return;
                }
                setSessionError(
                    extractApiErrorMessage(err, 'Unable to reach the server to verify your session. Please retry.')
                );
            })
            .finally(() => {
                if (!cancelled) {
                    setLoading(false);
                }
            });
        return () => {
            cancelled = true;
        };
    }, []);

    useEffect(() => {
        return onUnauthorized(() => {
            setUser(null);
            setToken(null);
            setSessionError(null);
            setLoading(false);
            navigate('/login', { replace: true });
        });
    }, [navigate]);

    const retrySession = useCallback(async () => {
        setLoading(true);
        setSessionError(null);
        return refreshUser();
    }, [refreshUser]);

    const login = useCallback(async (email, password) => {
        const response = await apiPost('/auth/login', { email, password }, { skipAuth: true, skipUnauthorizedRedirect: true });
        setAuthToken(response.token);
        setToken(response.token);
        setUser(response.user);
        setSessionError(null);
        return response.user;
    }, []);

    const logout = useCallback(async () => {
        try {
            if (getAuthToken()) {
                await apiPost('/auth/logout', undefined, { skipUnauthorizedRedirect: true });
            }
        }
        catch {
            // Ignore logout transport errors; clear local session regardless
        }
        finally {
            clearAuthToken();
            setUser(null);
            setToken(null);
            setSessionError(null);
            navigate('/login', { replace: true });
        }
    }, [navigate]);

    const updateLocalUser = useCallback((nextUser) => {
        setUser(nextUser);
    }, []);

    const applySession = useCallback((tokenOrSession, maybeUser) => {
        const nextToken =
            typeof tokenOrSession === 'object' && tokenOrSession !== null
                ? tokenOrSession.token
                : tokenOrSession;
        const nextUser =
            typeof tokenOrSession === 'object' && tokenOrSession !== null
                ? tokenOrSession.user
                : maybeUser;
        setAuthToken(nextToken);
        setToken(nextToken);
        setUser(nextUser);
        setSessionError(null);
    }, []);

    const value = useMemo(() => ({
        user,
        token,
        loading,
        sessionError,
        isAuthenticated: Boolean(user && token),
        isLandlord: user?.role === 'LANDLORD',
        login,
        logout,
        refreshUser,
        retrySession,
        updateLocalUser,
        applySession,
    }), [user, token, loading, sessionError, login, logout, refreshUser, retrySession, updateLocalUser, applySession]);

    return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function RequireAuth({ children }) {
    const { isAuthenticated, loading, user, sessionError, retrySession, logout } = useAuth();
    const location = useLocation();
    if (loading) {
        return (
            <div className="auth-page">
                <LoadingState label="Checking your session" />
            </div>
        );
    }
    if ((!isAuthenticated || !user) && sessionError) {
        return <SessionRecoveryCard error={sessionError} loading={loading} onRetry={retrySession} onLogout={logout} />;
    }
    if (!isAuthenticated || !user) {
        return <Navigate to="/login" state={{ from: location }} replace />;
    }
    if (user.mustChangePassword && location.pathname !== '/account') {
        return <Navigate to="/account?forcePasswordChange=1" replace />;
    }
    return <>{children}</>;
}

export function RequireLandlord({ children }) {
    const { isAuthenticated, isLandlord, loading, user, sessionError, retrySession, logout } = useAuth();
    const location = useLocation();
    if (loading) {
        return (
            <div className="auth-page">
                <LoadingState label="Checking permissions" />
            </div>
        );
    }
    if ((!isAuthenticated || !user) && sessionError) {
        return <SessionRecoveryCard error={sessionError} loading={loading} onRetry={retrySession} onLogout={logout} />;
    }
    if (!isAuthenticated || !user) {
        return <Navigate to="/login" state={{ from: location }} replace />;
    }
    if (user.mustChangePassword && location.pathname !== '/account') {
        return <Navigate to="/account?forcePasswordChange=1" replace />;
    }
    if (!isLandlord) {
        return <Navigate to="/dashboard" replace />;
    }
    return <>{children}</>;
}
