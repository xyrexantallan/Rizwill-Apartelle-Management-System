import { useId, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { Eye, EyeOff, KeyRound, Save } from 'lucide-react';
import { apiPost, apiPut, ApiError } from '../api/client';
import { AlertBanner, AppShell, FormField, PasswordChecklist, StatusChip } from '../components';
import { useAuth } from '../context/useAuth';
import { formatPhDate, validateEmail, validatePasswordStrength, validatePersonName } from '../utils/format';

export function MyAccountPage() {
    const { user, applySession } = useAuth();
    const [searchParams, setSearchParams] = useSearchParams();
    const mustChange = searchParams.get('forcePasswordChange') === '1' || Boolean(user?.mustChangePassword);

    // Profile form state (tracks draft edits while staying synced to refreshed user profile)
    const [fullNameDraft, setFullNameDraft] = useState(null);
    const [emailDraft, setEmailDraft] = useState(null);
    const fullName = fullNameDraft ?? user?.fullName ?? '';
    const email = emailDraft ?? user?.email ?? '';
    const [profileCurrentPassword, setProfileCurrentPassword] = useState('');
    const [showProfilePassword, setShowProfilePassword] = useState(false);
    const [nameError, setNameError] = useState(null);
    const [emailError, setEmailError] = useState(null);
    const [profileCurrentPwdError, setProfileCurrentPwdError] = useState(null);
    const [profileError, setProfileError] = useState(null);
    const [profileSuccess, setProfileSuccess] = useState(null);
    const [savingProfile, setSavingProfile] = useState(false);

    // Change password form state
    const [currentPassword, setCurrentPassword] = useState('');
    const [newPassword, setNewPassword] = useState('');
    const [confirmPassword, setConfirmPassword] = useState('');
    const [showPasswords, setShowPasswords] = useState(false);
    const [currentPwdError, setCurrentPwdError] = useState(null);
    const [newPwdError, setNewPwdError] = useState(null);
    const [confirmPwdError, setConfirmPwdError] = useState(null);
    const [pwdServerError, setPwdServerError] = useState(null);
    const [pwdSuccess, setPwdSuccess] = useState(null);
    const [savingPassword, setSavingPassword] = useState(false);

    const savingProfileRef = useRef(false);
    const savingPasswordRef = useRef(false);
    const nameRef = useRef(null);
    const emailRef = useRef(null);
    const profileCurrentPwdRef = useRef(null);
    const currentPwdRef = useRef(null);
    const newPwdRef = useRef(null);
    const confirmPwdRef = useRef(null);

    const nameId = useId();
    const emailId = useId();
    const profileCurrentPwdId = useId();
    const currentPwdId = useId();
    const newPwdId = useId();
    const newPwdRulesId = useId();
    const confirmPwdId = useId();

    const normalizedCurrentEmail = (user?.email ?? '').trim().toLowerCase();
    const normalizedInputEmail = email.trim().toLowerCase();
    const emailChanged = Boolean(normalizedCurrentEmail) && normalizedInputEmail !== normalizedCurrentEmail;

    const handleProfileSubmit = async (event) => {
        event.preventDefault();
        if (savingProfileRef.current)
            return;
        setProfileError(null);
        setProfileSuccess(null);

        const nameCheck = validatePersonName(fullName, { requireTwoParts: false, minLength: 2, label: 'Full name' });
        const emailCheck = validateEmail(email);
        const nextNameErr = nameCheck.valid ? null : nameCheck.error;
        const nextEmailErr = emailCheck.valid ? null : emailCheck.error;
        const nextProfilePwdErr =
            emailChanged && !profileCurrentPassword
                ? 'Current password is required to confirm your email change.'
                : null;

        setNameError(nextNameErr);
        setEmailError(nextEmailErr);
        setProfileCurrentPwdError(nextProfilePwdErr);

        if (nextNameErr) {
            nameRef.current?.focus();
            return;
        }
        if (nextEmailErr) {
            emailRef.current?.focus();
            return;
        }
        if (nextProfilePwdErr) {
            profileCurrentPwdRef.current?.focus();
            return;
        }

        savingProfileRef.current = true;
        setSavingProfile(true);
        try {
            const res = await apiPut('/account', {
                fullName: nameCheck.normalized,
                email: emailCheck.normalized,
                currentPassword: emailChanged ? profileCurrentPassword : null,
            });
            applySession(res);
            setFullNameDraft(null);
            setEmailDraft(null);
            setProfileCurrentPassword('');
            setShowProfilePassword(false);
            setProfileCurrentPwdError(null);
            setProfileSuccess(
                emailChanged
                    ? 'Profile and sign-in email updated. Your session has been refreshed.'
                    : 'Profile saved.'
            );
        }
        catch (err) {
            if (err instanceof ApiError) {
                setProfileError(err.message);
                if (err.code === 'CURRENT_PASSWORD_REQUIRED' ||
                    err.code === 'INVALID_CURRENT_PASSWORD' ||
                    err.fieldErrors?.currentPassword) {
                    setProfileCurrentPwdError(err.fieldErrors?.currentPassword ?? err.message);
                    profileCurrentPwdRef.current?.focus();
                }
                if (err.code === 'DUPLICATE_EMAIL' || err.fieldErrors?.email) {
                    setEmailError(err.fieldErrors?.email ?? err.message);
                    emailRef.current?.focus();
                }
                if (err.code === 'INVALID_USER_NAME' || err.fieldErrors?.fullName) {
                    setNameError(err.fieldErrors?.fullName ?? err.message);
                    nameRef.current?.focus();
                }
            }
            else {
                setProfileError('Unable to update profile right now.');
            }
        }
        finally {
            savingProfileRef.current = false;
            setSavingProfile(false);
        }
    };

    const handlePasswordSubmit = async (event) => {
        event.preventDefault();
        if (savingPasswordRef.current)
            return;
        setPwdServerError(null);
        setPwdSuccess(null);

        const nextCurrErr = !currentPassword ? 'Current password is required.' : null;
        const strength = validatePasswordStrength(newPassword);
        const nextNewErr = !newPassword
            ? 'New password is required.'
            : currentPassword && newPassword === currentPassword
                ? 'New password must be different from your current password.'
                : strength.valid
                    ? null
                    : (strength.error ?? 'Password does not meet requirements.');
        const nextConfirmErr = !confirmPassword
            ? 'Please confirm your new password.'
            : confirmPassword !== newPassword
                ? 'Passwords do not match.'
                : null;

        setCurrentPwdError(nextCurrErr);
        setNewPwdError(nextNewErr);
        setConfirmPwdError(nextConfirmErr);

        if (nextCurrErr) {
            currentPwdRef.current?.focus();
            return;
        }
        if (nextNewErr) {
            newPwdRef.current?.focus();
            return;
        }
        if (nextConfirmErr) {
            confirmPwdRef.current?.focus();
            return;
        }

        savingPasswordRef.current = true;
        setSavingPassword(true);
        try {
            const response = await apiPost('/account/change-password', {
                currentPassword,
                newPassword,
            });
            // Backend rotates tokenVersion on password change — apply the new JWT immediately
            applySession(response);
            setCurrentPassword('');
            setNewPassword('');
            setConfirmPassword('');
            if (searchParams.has('forcePasswordChange')) {
                const nextParams = new URLSearchParams(searchParams);
                nextParams.delete('forcePasswordChange');
                setSearchParams(nextParams, { replace: true });
            }
            setPwdSuccess('Password updated. Your session has been refreshed.');
        }
        catch (err) {
            if (err instanceof ApiError) {
                setPwdServerError(err.message);
                if (err.code === 'INVALID_CURRENT_PASSWORD' || err.fieldErrors?.currentPassword) {
                    setCurrentPwdError(err.fieldErrors?.currentPassword ?? err.message);
                    currentPwdRef.current?.focus();
                }
                if (err.code === 'SAME_AS_CURRENT_PASSWORD' ||
                    err.code === 'WEAK_PASSWORD' ||
                    err.code === 'PASSWORD_TOO_LONG' ||
                    err.fieldErrors?.newPassword) {
                    setNewPwdError(err.fieldErrors?.newPassword ?? err.message);
                    newPwdRef.current?.focus();
                }
            }
            else {
                setPwdServerError('Unable to change password right now.');
            }
        }
        finally {
            savingPasswordRef.current = false;
            setSavingPassword(false);
        }
    };

    const profilePanel = (
        <section className="ledger-panel" aria-labelledby="profile-section-heading">
            <div className="ledger-panel-header">
                <h2 id="profile-section-heading">Profile details</h2>
                <p className="text-muted text-sm">
                    Update the name and email address shown on receipts and audit records.
                </p>
            </div>

            {profileError && <AlertBanner variant="error" title="Update denied" message={profileError} />}
            {profileSuccess && (
                <AlertBanner variant="success" message={profileSuccess} onDismiss={() => setProfileSuccess(null)} />
            )}

            <form onSubmit={handleProfileSubmit} noValidate>
                <FormField id={nameId} label="Full name" required error={nameError}>
                    {(fieldProps) => (
                        <input
                            {...fieldProps}
                            ref={nameRef}
                            type="text"
                            name="fullName"
                            className="form-input"
                            value={fullName}
                            onChange={(e) => {
                                setFullNameDraft(e.target.value);
                                if (nameError)
                                    setNameError(null);
                                if (profileError)
                                    setProfileError(null);
                            }}
                            autoComplete="name"
                            maxLength={150}
                            required
                            disabled={savingProfile}
                        />
                    )}
                </FormField>

                <FormField id={emailId} label="Email address" required error={emailError}>
                    {(fieldProps) => (
                        <input
                            {...fieldProps}
                            ref={emailRef}
                            type="email"
                            name="email"
                            className="form-input"
                            value={email}
                            onChange={(e) => {
                                setEmailDraft(e.target.value);
                                if (emailError)
                                    setEmailError(null);
                                if (profileError)
                                    setProfileError(null);
                            }}
                            autoComplete="email"
                            inputMode="email"
                            autoCapitalize="none"
                            autoCorrect="off"
                            spellCheck={false}
                            maxLength={190}
                            required
                            disabled={savingProfile}
                        />
                    )}
                </FormField>

                {emailChanged && (
                    <FormField
                        id={profileCurrentPwdId}
                        label="Current password"
                        hint="Required to confirm changing your sign-in email."
                        required
                        error={profileCurrentPwdError}
                    >
                        {(fieldProps) => (
                            <div className="password-input-wrap">
                                <input
                                    {...fieldProps}
                                    ref={profileCurrentPwdRef}
                                    type={showProfilePassword ? 'text' : 'password'}
                                    name="profileCurrentPassword"
                                    className="form-input"
                                    value={profileCurrentPassword}
                                    onChange={(e) => {
                                        setProfileCurrentPassword(e.target.value);
                                        if (profileCurrentPwdError)
                                            setProfileCurrentPwdError(null);
                                        if (profileError)
                                            setProfileError(null);
                                    }}
                                    autoComplete="current-password"
                                    required
                                    disabled={savingProfile}
                                />
                                <button
                                    type="button"
                                    className="btn btn-secondary btn-icon"
                                    onClick={() => setShowProfilePassword((prev) => !prev)}
                                    aria-pressed={showProfilePassword}
                                    aria-label={showProfilePassword ? 'Hide password' : 'Show password'}
                                    disabled={savingProfile}
                                >
                                    {showProfilePassword ? <EyeOff size={18} aria-hidden="true" /> : <Eye size={18} aria-hidden="true" />}
                                </button>
                            </div>
                        )}
                    </FormField>
                )}

                <div className="button-row" style={{ marginBlockStart: 'var(--space-3)' }}>
                    <button type="submit" className="btn btn-primary" disabled={savingProfile}>
                        <Save size={17} aria-hidden="true" />
                        <span>{savingProfile ? 'Saving…' : 'Save profile'}</span>
                    </button>
                </div>
            </form>
        </section>
    );

    const passwordPanel = (
        <section className="ledger-panel" aria-labelledby="password-section-heading">
            <div className="ledger-panel-header">
                <h2 id="password-section-heading">Change password</h2>
                <p className="text-muted text-sm">
                    Changing your password signs out any other open sessions for your account.
                </p>
            </div>

            {pwdServerError && <AlertBanner variant="error" title="Password change denied" message={pwdServerError} />}
            {pwdSuccess && (
                <AlertBanner
                    variant="success"
                    message={pwdSuccess}
                    actions={
                        <Link to="/dashboard" className="btn btn-sm btn-secondary">
                            Go to dashboard
                        </Link>
                    }
                    onDismiss={() => setPwdSuccess(null)}
                />
            )}

            <form onSubmit={handlePasswordSubmit} noValidate>
                <FormField id={currentPwdId} label="Current password" required error={currentPwdError}>
                    {(fieldProps) => (
                        <div className="password-input-wrap">
                            <input
                                {...fieldProps}
                                ref={currentPwdRef}
                                type={showPasswords ? 'text' : 'password'}
                                name="currentPassword"
                                className="form-input"
                                value={currentPassword}
                                onChange={(e) => {
                                    setCurrentPassword(e.target.value);
                                    if (currentPwdError)
                                        setCurrentPwdError(null);
                                    if (pwdServerError)
                                        setPwdServerError(null);
                                }}
                                autoComplete="current-password"
                                required
                                disabled={savingPassword}
                            />
                            <button
                                type="button"
                                className="btn btn-secondary btn-icon"
                                onClick={() => setShowPasswords((prev) => !prev)}
                                aria-pressed={showPasswords}
                                aria-label={showPasswords ? 'Hide passwords' : 'Show passwords'}
                                disabled={savingPassword}
                            >
                                {showPasswords ? <EyeOff size={18} aria-hidden="true" /> : <Eye size={18} aria-hidden="true" />}
                            </button>
                        </div>
                    )}
                </FormField>

                <FormField id={newPwdId} label="New password" required error={newPwdError}>
                    {(fieldProps) => (
                        <>
                            <PasswordChecklist id={newPwdRulesId} password={newPassword} />
                            <input
                                {...fieldProps}
                                ref={newPwdRef}
                                type={showPasswords ? 'text' : 'password'}
                                name="newPassword"
                                className="form-input"
                                value={newPassword}
                                aria-describedby={[newPwdRulesId, fieldProps['aria-describedby']].filter(Boolean).join(' ')}
                                onChange={(e) => {
                                    setNewPassword(e.target.value);
                                    if (newPwdError)
                                        setNewPwdError(null);
                                    if (pwdServerError)
                                        setPwdServerError(null);
                                }}
                                onBlur={() => {
                                    if (newPassword) {
                                        const res = validatePasswordStrength(newPassword);
                                        setNewPwdError(res.valid ? null : (res.error ?? null));
                                    }
                                }}
                                autoComplete="new-password"
                                maxLength={72}
                                required
                                disabled={savingPassword}
                            />
                        </>
                    )}
                </FormField>

                <FormField id={confirmPwdId} label="Confirm new password" required error={confirmPwdError}>
                    {(fieldProps) => (
                        <input
                            {...fieldProps}
                            ref={confirmPwdRef}
                            type={showPasswords ? 'text' : 'password'}
                            name="confirmPassword"
                            className="form-input"
                            value={confirmPassword}
                            onChange={(e) => {
                                setConfirmPassword(e.target.value);
                                if (confirmPwdError)
                                    setConfirmPwdError(null);
                            }}
                            onBlur={() => {
                                if (confirmPassword && confirmPassword !== newPassword) {
                                    setConfirmPwdError('Passwords do not match.');
                                }
                            }}
                            autoComplete="new-password"
                            maxLength={72}
                            required
                            disabled={savingPassword}
                        />
                    )}
                </FormField>

                <div className="button-row" style={{ marginBlockStart: 'var(--space-3)' }}>
                    <button type="submit" className="btn btn-primary" disabled={savingPassword}>
                        <KeyRound size={17} aria-hidden="true" />
                        <span>{savingPassword ? 'Updating…' : 'Update password'}</span>
                    </button>
                </div>
            </form>
        </section>
    );

    return (
        <AppShell title="My account" subtitle="Profile details and password security">
            {mustChange && (
                <AlertBanner
                    variant="warning"
                    title="Password change required"
                    message="You signed in with a temporary password. Set a new permanent password below before navigating to other pages."
                />
            )}

            {user && (
                <div className="account-meta-strip">
                    <span>
                        Role: <strong>{user.role === 'LANDLORD' ? 'Landlord' : 'Caretaker'}</strong>
                    </span>
                    <span aria-hidden="true">·</span>
                    <StatusChip status={user.active ? 'ACTIVE' : 'DISABLED'} />
                    <span aria-hidden="true">·</span>
                    <span>
                        Member since <strong>{formatPhDate(user.createdAt)}</strong>
                    </span>
                </div>
            )}

            <div className="account-grid">
                {mustChange ? (
                    <>
                        {passwordPanel}
                        {profilePanel}
                    </>
                ) : (
                    <>
                        {profilePanel}
                        {passwordPanel}
                    </>
                )}
            </div>
        </AppShell>
    );
}
