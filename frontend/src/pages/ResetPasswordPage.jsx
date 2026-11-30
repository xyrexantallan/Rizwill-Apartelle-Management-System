import { useEffect, useId, useRef, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { ArrowLeft, Eye, EyeOff, KeyRound } from 'lucide-react';
import { apiPost, ApiError } from '../api/client';
import { AlertBanner, FormField, KeyTag, LoadingState, PasswordChecklist } from '../components';
import { validatePasswordStrength } from '../utils/format';

export function ResetPasswordPage() {
    const [searchParams] = useSearchParams();
    const navigate = useNavigate();
    const token = (searchParams.get('token') ?? '').trim();

    const [validationState, setValidationState] = useState({
        checkedToken: null,
        valid: false,
        error: null,
    });
    const [tokenInvalidation, setTokenInvalidation] = useState(null);
    const [completedToken, setCompletedToken] = useState(null);

    const [newPassword, setNewPassword] = useState('');
    const [confirmPassword, setConfirmPassword] = useState('');
    const [showPassword, setShowPassword] = useState(false);
    const [passwordError, setPasswordError] = useState(null);
    const [confirmError, setConfirmError] = useState(null);
    const [serverError, setServerError] = useState(null);
    const [submitting, setSubmitting] = useState(false);
    const submittingRef = useRef(false);
    const passwordRef = useRef(null);
    const confirmRef = useRef(null);
    const passwordId = useId();
    const rulesId = useId();
    const confirmId = useId();

    useEffect(() => {
        document.title = 'Choose a new password | Rizwill Apartelle';
    }, []);

    useEffect(() => {
        if (!token)
            return undefined;
        let cancelled = false;
        apiPost('/auth/validate-reset-token', { token }, { skipAuth: true, skipUnauthorizedRedirect: true })
            .then((res) => {
                if (cancelled)
                    return;
                if (res.valid) {
                    setTokenInvalidation(null);
                    setValidationState({
                        checkedToken: token,
                        valid: true,
                        error: null,
                    });
                }
                else {
                    setValidationState({
                        checkedToken: token,
                        valid: false,
                        error: res.message || 'This reset link is invalid, expired, or has already been used.',
                    });
                }
            })
            .catch((err) => {
                if (cancelled)
                    return;
                const message =
                    err instanceof ApiError
                        ? err.message
                        : 'Unable to validate this reset link. Please request a new one.';
                setValidationState({
                    checkedToken: token,
                    valid: false,
                    error: message,
                });
            });
        return () => {
            cancelled = true;
        };
    }, [token]);

    const settledForToken = Boolean(token) && validationState.checkedToken === token;
    const checkingToken = Boolean(token) && !settledForToken;
    const activeInvalidation =
        tokenInvalidation && tokenInvalidation.token === token ? tokenInvalidation.message : null;
    const tokenValid = settledForToken && validationState.valid && !activeInvalidation;
    const tokenError = !token
        ? 'This password reset link is missing a reset token. Request a new link to continue.'
        : activeInvalidation ?? (settledForToken ? validationState.error : null);
    const completed = Boolean(token) && completedToken === token;

    const handleSubmit = async (event) => {
        event.preventDefault();
        if (submittingRef.current)
            return;
        setServerError(null);
        const strength = validatePasswordStrength(newPassword);
        const nextPasswordErr = !newPassword
            ? 'New password is required.'
            : strength.valid
                ? null
                : (strength.error ?? 'Password does not meet requirements.');
        const nextConfirmErr = !confirmPassword
            ? 'Please confirm your new password.'
            : confirmPassword !== newPassword
                ? 'Passwords do not match.'
                : null;
        setPasswordError(nextPasswordErr);
        setConfirmError(nextConfirmErr);
        if (nextPasswordErr) {
            passwordRef.current?.focus();
            return;
        }
        if (nextConfirmErr) {
            confirmRef.current?.focus();
            return;
        }
        submittingRef.current = true;
        setSubmitting(true);
        try {
            await apiPost('/auth/reset-password', { token, newPassword }, { skipAuth: true, skipUnauthorizedRedirect: true });
            setCompletedToken(token);
        }
        catch (err) {
            if (err instanceof ApiError) {
                setServerError(err.message);
                if (err.code === 'SAME_AS_CURRENT_PASSWORD' ||
                    err.code === 'WEAK_PASSWORD' ||
                    err.code === 'PASSWORD_TOO_LONG' ||
                    err.fieldErrors?.newPassword) {
                    setPasswordError(err.fieldErrors?.newPassword ?? err.message);
                    passwordRef.current?.focus();
                }
                if ((err.status === 400 || err.status === 410) && err.code.includes('TOKEN')) {
                    setTokenInvalidation({ token, message: err.message });
                }
            }
            else {
                setServerError('Unable to reset password right now. Please try again.');
            }
        }
        finally {
            submittingRef.current = false;
            setSubmitting(false);
        }
    };

    return (
        <main className="auth-page">
            <div className="auth-sheet">
                <div className="auth-key-rack" aria-hidden="true">
                    <KeyTag roomNumber="101" status="OCCUPIED" size="sm" />
                    <KeyTag roomNumber="102" status="AVAILABLE" size="sm" />
                    <KeyTag roomNumber="201" status="OCCUPIED" size="sm" />
                </div>

                <header className="auth-header">
                    <h1 className="auth-wordmark">Choose a new password</h1>
                    <p className="auth-subtitle">Set a strong password for your Rizwill Apartelle account.</p>
                </header>

                {checkingToken ? (
                    <LoadingState label="Validating reset link" />
                ) : completed ? (
                    <>
                        <AlertBanner
                            variant="success"
                            title="Password updated"
                            message="Your password has been reset. You can now sign in with your new password."
                        />
                        <button
                            type="button"
                            className="btn btn-primary"
                            onClick={() =>
                                navigate('/login', {
                                    replace: true,
                                    state: { notice: 'Password updated. Sign in with your new password.' },
                                })
                            }
                        >
                            Continue to sign in
                        </button>
                    </>
                ) : !tokenValid ? (
                    <>
                        <AlertBanner
                            variant="error"
                            title="Reset link denied"
                            message={tokenError ?? 'This reset link is invalid, expired, or has already been used.'}
                        />
                        <div className="button-row">
                            <Link to="/forgot-password" className="btn btn-primary">
                                Request a new reset link
                            </Link>
                            <Link to="/login" className="btn btn-secondary">
                                Back to sign in
                            </Link>
                        </div>
                    </>
                ) : (
                    <form onSubmit={handleSubmit} noValidate>
                        {serverError && (
                            <div style={{ marginBlockEnd: 'var(--space-3)' }}>
                                <AlertBanner variant="error" title="Reset denied" message={serverError} />
                            </div>
                        )}

                        <FormField id={passwordId} label="New password" required error={passwordError}>
                            {(fieldProps) => (
                                <>
                                    <PasswordChecklist id={rulesId} password={newPassword} />
                                    <div className="password-input-wrap">
                                        <input
                                            {...fieldProps}
                                            ref={passwordRef}
                                            type={showPassword ? 'text' : 'password'}
                                            name="newPassword"
                                            className="form-input"
                                            value={newPassword}
                                            aria-describedby={[rulesId, fieldProps['aria-describedby']].filter(Boolean).join(' ')}
                                            onChange={(e) => {
                                                setNewPassword(e.target.value);
                                                if (passwordError)
                                                    setPasswordError(null);
                                                if (serverError)
                                                    setServerError(null);
                                            }}
                                            onBlur={() => {
                                                if (newPassword) {
                                                    const res = validatePasswordStrength(newPassword);
                                                    setPasswordError(res.valid ? null : (res.error ?? null));
                                                }
                                            }}
                                            autoComplete="new-password"
                                            enterKeyHint="next"
                                            maxLength={72}
                                            required
                                            disabled={submitting}
                                        />
                                        <button
                                            type="button"
                                            className="btn btn-secondary btn-icon"
                                            onClick={() => setShowPassword((prev) => !prev)}
                                            aria-pressed={showPassword}
                                            aria-label={showPassword ? 'Hide password' : 'Show password'}
                                            disabled={submitting}
                                        >
                                            {showPassword ? <EyeOff size={18} aria-hidden="true" /> : <Eye size={18} aria-hidden="true" />}
                                        </button>
                                    </div>
                                </>
                            )}
                        </FormField>

                        <FormField id={confirmId} label="Confirm new password" required error={confirmError}>
                            {(fieldProps) => (
                                <input
                                    {...fieldProps}
                                    ref={confirmRef}
                                    type={showPassword ? 'text' : 'password'}
                                    name="confirmPassword"
                                    className="form-input"
                                    value={confirmPassword}
                                    onChange={(e) => {
                                        setConfirmPassword(e.target.value);
                                        if (confirmError)
                                            setConfirmError(null);
                                    }}
                                    onBlur={() => {
                                        if (confirmPassword && confirmPassword !== newPassword) {
                                            setConfirmError('Passwords do not match.');
                                        }
                                    }}
                                    autoComplete="new-password"
                                    enterKeyHint="done"
                                    maxLength={72}
                                    required
                                    disabled={submitting}
                                />
                            )}
                        </FormField>

                        <div style={{ marginBlockStart: 'var(--space-4)' }}>
                            <button type="submit" className="btn btn-primary" style={{ width: '100%' }} disabled={submitting}>
                                <KeyRound size={18} aria-hidden="true" />
                                <span>{submitting ? 'Saving password…' : 'Update password'}</span>
                            </button>
                        </div>
                    </form>
                )}

                <div className="auth-footer-links">
                    <Link to="/login" style={{ display: 'inline-flex', alignItems: 'center', gap: '4px' }}>
                        <ArrowLeft size={15} aria-hidden="true" />
                        <span>Back to sign in</span>
                    </Link>
                </div>
            </div>
        </main>
    );
}
