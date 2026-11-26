import { useEffect, useId, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowLeft, Mail } from 'lucide-react';
import { apiPost, ApiError } from '../api/client';
import { AlertBanner, FormField, KeyTag } from '../components';
import { validateEmail } from '../utils/format';
function extractResetPath(response) {
    if (response.devResetToken) {
        return `/reset-password?token=${encodeURIComponent(response.devResetToken)}`;
    }
    if (response.devResetLink) {
        try {
            const parsed = new URL(response.devResetLink);
            return `${parsed.pathname}${parsed.search}`;
        }
        catch {
            return response.devResetLink;
        }
    }
    return null;
}
export function ForgotPasswordPage() {
    const [email, setEmail] = useState('');
    const [emailError, setEmailError] = useState(null);
    const [serverError, setServerError] = useState(null);
    const [result, setResult] = useState(null);
    const [submitting, setSubmitting] = useState(false);
    const emailRef = useRef(null);
    const emailId = useId();
    useEffect(() => {
        document.title = 'Forgot password | Rizwill Apartelle';
    }, []);
    const handleSubmit = async (event) => {
        event.preventDefault();
        setServerError(null);
        const nextErr = validateEmail(email).error ?? null;
        setEmailError(nextErr);
        if (nextErr) {
            emailRef.current?.focus();
            return;
        }
        setSubmitting(true);
        try {
            const response = await apiPost('/auth/forgot-password', { email: email.trim() }, { skipAuth: true, skipUnauthorizedRedirect: true });
            setResult(response);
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
            setSubmitting(false);
        }
    };
    const devResetPath = result ? extractResetPath(result) : null;
    return (<main className="auth-page">
      <div className="auth-sheet">
        <div className="auth-key-rack" aria-hidden="true">
          <KeyTag roomNumber="101" status="OCCUPIED" size="sm"/>
          <KeyTag roomNumber="102" status="AVAILABLE" size="sm"/>
          <KeyTag roomNumber="201" status="OCCUPIED" size="sm"/>
        </div>

        <header className="auth-header">
          <h1 className="auth-wordmark">Reset password</h1>
          <p className="auth-subtitle">
            Enter your account email and we will prepare a single-use password reset link valid for
            30 minutes.
          </p>
        </header>

        {serverError && (<AlertBanner variant="error" title="Request failed" message={serverError}/>)}

        {result && (<AlertBanner variant="success" title="Reset instructions prepared" message={result.message}/>)}

        {devResetPath && (<div className="dev-preview-box">
            <div className="dev-preview-title">
              Prototype mode — email delivery preview
            </div>
            <p className="text-sm text-muted">
              SMTP is not configured in this local environment. Use the single-use reset link below
              to continue testing:
            </p>
            <div>
              <Link to={devResetPath} className="btn btn-sm btn-secondary">
                Open reset password page
              </Link>
            </div>
          </div>)}

        <form onSubmit={handleSubmit} noValidate>
          <FormField id={emailId} label="Account email" hint="Use the email address registered on your Landlord or Caretaker account." required error={emailError}>
            {(fieldProps) => (<input {...fieldProps} ref={emailRef} type="email" name="email" className="form-input" value={email} onChange={(e) => {
                setEmail(e.target.value);
                if (emailError)
                    setEmailError(null);
                if (serverError)
                    setServerError(null);
            }} onBlur={() => {
                if (email.trim())
                    setEmailError(validateEmail(email).error ?? null);
            }} autoComplete="email" inputMode="email" autoCapitalize="none" autoCorrect="off" spellCheck={false} required disabled={submitting}/>)}
          </FormField>

          <div style={{ marginBlockStart: 'var(--space-4)' }}>
            <button type="submit" className="btn btn-primary" style={{ width: '100%' }} disabled={submitting}>
              <Mail size={18} aria-hidden="true"/>
              <span>{submitting ? 'Sending link…' : 'Send reset link'}</span>
            </button>
          </div>
        </form>

        <div className="auth-footer-links">
          <Link to="/login" style={{ display: 'inline-flex', alignItems: 'center', gap: '4px' }}>
            <ArrowLeft size={15} aria-hidden="true"/>
            <span>Back to sign in</span>
          </Link>
        </div>
      </div>
    </main>);
}
