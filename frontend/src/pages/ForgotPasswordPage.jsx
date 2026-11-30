import { useEffect, useId, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowLeft, Mail } from 'lucide-react';
import { apiPost, ApiError } from '../api/client';
import { AlertBanner, FormField, KeyTag } from '../components';
import { validateEmail } from '../utils/format';

const GENERIC_SUCCESS_MESSAGE =
    'If an account with that email exists, password reset instructions have been sent.';

export function ForgotPasswordPage() {
    const [email, setEmail] = useState('');
    const [emailError, setEmailError] = useState(null);
    const [serverError, setServerError] = useState(null);
    const [resultMessage, setResultMessage] = useState(null);
    const [submitting, setSubmitting] = useState(false);
    const submittingRef = useRef(false);
    const emailRef = useRef(null);
    const emailId = useId();

    useEffect(() => {
        document.title = 'Forgot password | Rizwill Apartelle';
    }, []);

    const handleSubmit = async (event) => {
        event.preventDefault();
        if (submittingRef.current)
            return;
        setServerError(null);
        const nextErr = validateEmail(email).error ?? null;
        setEmailError(nextErr);
        if (nextErr) {
            emailRef.current?.focus();
            return;
        }
        submittingRef.current = true;
        setSubmitting(true);
        try {
            const response = await apiPost('/auth/forgot-password', { email: email.trim() }, { skipAuth: true, skipUnauthorizedRedirect: true });
            setResultMessage(response?.message || GENERIC_SUCCESS_MESSAGE);
        }
        catch (err) {
            if (err instanceof ApiError) {
                setServerError(err.message);
                if (err.fieldErrors?.email)
                    setEmailError(err.fieldErrors.email);
            }
            else {
                setServerError('Unable to process password reset request right now.');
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
                    <h1 className="auth-wordmark">Reset password</h1>
                    <p className="auth-subtitle">
                        Enter your account email and we will send a single-use password reset link valid for
                        30 minutes.
                    </p>
                </header>

                {serverError && <AlertBanner variant="error" title="Request failed" message={serverError} />}

                {resultMessage && (
                    <AlertBanner
                        variant="success"
                        title="Check your email"
                        message={resultMessage}
                        actions={
                            <Link to="/login" className="btn btn-sm btn-secondary">
                                Back to sign in
                            </Link>
                        }
                    />
                )}

                <form onSubmit={handleSubmit} noValidate>
                    <FormField id={emailId} label="Account email" hint="Registered account email" required error={emailError}>
                        {(fieldProps) => (
                            <input
                                {...fieldProps}
                                ref={emailRef}
                                type="email"
                                name="email"
                                className="form-input"
                                value={email}
                                onChange={(e) => {
                                    setEmail(e.target.value);
                                    if (emailError)
                                        setEmailError(null);
                                    if (serverError)
                                        setServerError(null);
                                }}
                                onBlur={() => {
                                    if (email.trim())
                                        setEmailError(validateEmail(email).error ?? null);
                                }}
                                autoComplete="email"
                                inputMode="email"
                                autoCapitalize="none"
                                autoCorrect="off"
                                spellCheck={false}
                                required
                                disabled={submitting}
                            />
                        )}
                    </FormField>

                    <div style={{ marginBlockStart: 'var(--space-4)' }}>
                        <button type="submit" className="btn btn-primary" style={{ width: '100%' }} disabled={submitting}>
                            <Mail size={18} aria-hidden="true" />
                            <span>{submitting ? 'Sending link…' : 'Send reset link'}</span>
                        </button>
                    </div>
                </form>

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
