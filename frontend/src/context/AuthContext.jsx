import { useCallback, useEffect, useMemo, useState } from 'react';
import { Navigate, useLocation, useNavigate } from 'react-router-dom';
import { apiGet, apiPost, clearAuthToken, getAuthToken, onUnauthorized, setAuthToken, } from '../api/client';
import { LoadingState } from '../components/LoadingState';
import { AuthContext, useAuth } from './useAuth';
export function AuthProvider({ children }) {
    const [user, setUser] = useState(null);
    const [token, setToken] = useState(() => getAuthToken());
    const [loading, setLoading] = useState(() => Boolean(getAuthToken()));
    const navigate = useNavigate();
    const refreshUser = useCallback(async () => {
        const activeToken = getAuthToken();
        if (!activeToken) {
            setUser(null);
            setToken(null);
            setLoading(false);
            return null;
        }
        try {
            const profile = await apiGet('/account', {
                skipUnauthorizedRedirect: true,
            });
            setUser(profile);
            setToken(activeToken);
            return profile;
        }
        catch {
            clearAuthToken();
            setUser(null);
            setToken(null);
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
        })
            .catch(() => {
            if (cancelled)
                return;
            clearAuthToken();
            setUser(null);
            setToken(null);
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
            setLoading(false);
            navigate('/login', { replace: true });
        });
    }, [navigate]);
    const login = useCallback(async (email, password) => {
        const response = await apiPost('/auth/login', { email, password }, { skipAuth: true, skipUnauthorizedRedirect: true });
        setAuthToken(response.token);
        setToken(response.token);
        setUser(response.user);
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
            navigate('/login', { replace: true });
        }
    }, [navigate]);
    const updateLocalUser = useCallback((nextUser) => {
        setUser(nextUser);
    }, []);
    const applySession = useCallback((nextToken, nextUser) => {
        setAuthToken(nextToken);
        setToken(nextToken);
        setUser(nextUser);
    }, []);
    const value = useMemo(() => ({
        user,
        token,
        loading,
        isAuthenticated: Boolean(user && token),
        isLandlord: user?.role === 'LANDLORD',
        login,
        logout,
        refreshUser,
        updateLocalUser,
        applySession,
    }), [user, token, loading, login, logout, refreshUser, updateLocalUser, applySession]);
    return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}
export function RequireAuth({ children }) {
    const { isAuthenticated, loading, user } = useAuth();
    const location = useLocation();
    if (loading) {
        return (<div className="auth-page">
        <LoadingState label="Checking your session"/>
      </div>);
    }
    if (!isAuthenticated || !user) {
        return <Navigate to="/login" state={{ from: location }} replace/>;
    }
    if (user.mustChangePassword && location.pathname !== '/account') {
        return <Navigate to="/account?forcePasswordChange=1" replace/>;
    }
    return <>{children}</>;
}
export function RequireLandlord({ children }) {
    const { isAuthenticated, isLandlord, loading, user } = useAuth();
    const location = useLocation();
    if (loading) {
        return (<div className="auth-page">
        <LoadingState label="Checking permissions"/>
      </div>);
    }
    if (!isAuthenticated || !user) {
        return <Navigate to="/login" state={{ from: location }} replace/>;
    }
    if (user.mustChangePassword && location.pathname !== '/account') {
        return <Navigate to="/account?forcePasswordChange=1" replace/>;
    }
    if (!isLandlord) {
        return <Navigate to="/dashboard" replace/>;
    }
    return <>{children}</>;
}
