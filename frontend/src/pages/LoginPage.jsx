import { useEffect, useId, useRef, useState } from 'react';
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom';
import { Eye, EyeOff, LogIn } from 'lucide-react';
import { ApiError } from '../api/client';
import { AlertBanner, FormField, KeyTag, LoadingState } from '../components';
import { useAuth } from '../context/useAuth';
import { validateEmail } from '../utils/format';
export function LoginPage() {
    const { isAuthenticated, loading, user, login } = useAuth();
    const location = useLocation();
    const navigate = useNavigate();
    const state = location.state ?? null;
    const [email, setEmail] = useState('');
    const [password, setPassword] = useState('');
    const [showPassword, setShowPassword] = useState(false);
    const [emailError, setEmailError] = useState(null);
    const [passwordError, setPasswordError] = useState(null);
    const [serverError, setServerError] = useState(null);
    const [submitting, setSubmitting] = useState(false);
    const submittingRef = useRef(false);
    const emailRef = useRef(null);
    const passwordRef = useRef(null);
    const emailId = useId();
    const passwordId = useId();
    useEffect(() => {
        document.title = 'Sign in | Rizwill Apartelle';
    }, []);
    if (loading) {
        return (<div className="auth-page">
        <LoadingState label="Checking your session"/>
      </div>);
    }
    if (isAuthenticated && user) {
        if (user.mustChangePassword) {
            return <Navigate to="/account?forcePasswordChange=1" replace/>;
        }
        return <Navigate to="/dashboard" replace/>;
    }
    const validatePassword = (value) => {
        if (!value)
            return 'Password is required.';
        return null;
    };
    const handleSubmit = async (event) => {
        event.preventDefault();
        if (submittingRef.current)
            return;
        setServerError(null);
        const nextEmailErr = validateEmail(email).error ?? null;
        const nextPasswordErr = validatePassword(password);
        setEmailError(nextEmailErr);
        setPasswordError(nextPasswordErr);
        if (nextEmailErr) {
            emailRef.current?.focus();
            return;
        }
        if (nextPasswordErr) {
            passwordRef.current?.focus();
            return;
        }
        submittingRef.current = true;
        setSubmitting(true);
        try {
            const loggedIn = await login(email.trim(), password);
            if (loggedIn.mustChangePassword) {
                navigate('/account?forcePasswordChange=1', { replace: true });
                return;
            }
            const target = state?.from
                ? `${state.from.pathname}${state.from.search ?? ''}`
                : '/dashboard';
            navigate(target === '/login' ? '/dashboard' : target, { replace: true });
        }
        catch (err) {
            if (err instanceof ApiError) {
                setServerError(err.message);
                if (err.fieldErrors?.email)
                    setEmailError(err.fieldErrors.email);
                if (err.fieldErrors?.password)
                    setPasswordError(err.fieldErrors.password);
            }
            else {
                setServerError('Unable to sign in right now. Please try again.');
            }
        }
        finally {
            submittingRef.current = false;
            setSubmitting(false);
        }
    };
    return (<main className="auth-page">
      <div className="auth-sheet">
        <div className="auth-key-rack" aria-hidden="true">
          <KeyTag roomNumber="101" status="OCCUPIED" size="sm"/>
          <KeyTag roomNumber="102" status="AVAILABLE" size="sm"/>
          <KeyTag roomNumber="201" status="OCCUPIED" size="sm"/>
        </div>

        <header className="auth-header">
          <h1 className="auth-wordmark">Rizwill Apartelle</h1>
          <p className="auth-subtitle">Sign in to the boarding house management ledger.</p>
        </header>

        {state?.notice && !serverError && (<AlertBanner variant="success" message={state.notice}/>)}

        {serverError && (<AlertBanner variant="error" title="Sign in denied" message={serverError}/>)}

        <form onSubmit={handleSubmit} noValidate>
          <FormField id={emailId} label="Email address" required error={emailError}>
            {(fieldProps) => (<input {...fieldProps} ref={emailRef} type="email" name="email" className="form-input" value={email} onChange={(e) => {
                setEmail(e.target.value);
                if (emailError)
                    setEmailError(null);
                if (serverError)
                    setServerError(null);
            }} onBlur={() => {
                if (email.trim())
                    setEmailError(validateEmail(email).error ?? null);
            }} autoComplete="username" inputMode="email" autoCapitalize="none" autoCorrect="off" spellCheck={false} enterKeyHint="next" required disabled={submitting}/>)}
          </FormField>

          <FormField id={passwordId} label="Password" required error={passwordError}>
            {(fieldProps) => (<div className="password-input-wrap">
                <input {...fieldProps} ref={passwordRef} type={showPassword ? 'text' : 'password'} name="password" className="form-input" value={password} onChange={(e) => {
                setPassword(e.target.value);
                if (passwordError)
                    setPasswordError(null);
                if (serverError)
                    setServerError(null);
            }} autoComplete="current-password" enterKeyHint="done" required disabled={submitting}/>
                <button type="button" className="btn btn-secondary btn-icon" onClick={() => setShowPassword((prev) => !prev)} aria-pressed={showPassword} aria-label={showPassword ? 'Hide password' : 'Show password'} disabled={submitting}>
                  {showPassword ? <EyeOff size={18} aria-hidden="true"/> : <Eye size={18} aria-hidden="true"/>}
                </button>
              </div>)}
          </FormField>

          <div style={{ marginBlockStart: 'var(--space-4)' }}>
            <button type="submit" className="btn btn-primary" style={{ width: '100%' }} disabled={submitting}>
              <LogIn size={18} aria-hidden="true"/>
              <span>{submitting ? 'Signing in…' : 'Sign in'}</span>
            </button>
          </div>
        </form>

        <div className="auth-footer-links">
          <Link to="/forgot-password">Forgot password?</Link>
          <span className="text-muted">Staff accounts are managed by the Landlord.</span>
        </div>
      </div>
    </main>);
}
