import { useEffect, useRef, useState } from 'react';
import { AlertCircle } from 'lucide-react';
import { ApiError, apiGet, apiPost, buildQueryString } from '../../../shared/api/client';
import { AlertBanner, FormField, ModalDialog, RubberStamp } from '../../../shared/components';
import { formatPhDate, validatePersonName } from '../../../shared/utils/format';
import { CATEGORY_LABELS } from '../utils/visitorHelpers';

const DEFAULT_CHECKIN = {
    visitorName: '',
    contactNumber: '',
    purpose: '',
    tenantId: '',
    idVerified: false,
};

function VisitorCheckInForm({ activeTenants, onClose, onAllowed, onDenied, submitting, setSubmitting }) {
    const [form, setForm] = useState(DEFAULT_CHECKIN);
    const [errors, setErrors] = useState({});
    const [result, setResult] = useState(null);
    const [suggestions, setSuggestions] = useState([]);
    const [showSuggestions, setShowSuggestions] = useState(false);
    const [activeSuggestionIdx, setActiveSuggestionIdx] = useState(-1);
    const [selectedPriorDenials, setSelectedPriorDenials] = useState(0);

    const submittingRef = useRef(false);
    const nameRef = useRef(null);
    const tenantRef = useRef(null);
    const purposeRef = useRef(null);
    const idVerifiedRef = useRef(null);

    const suggestionsListId = 'visitor-checkin-suggestions';

    useEffect(() => {
        const q = form.visitorName.trim();
        if (q.length < 2) return;
        let cancelled = false;
        const timer = window.setTimeout(() => {
            apiGet(`/visitors/suggest${buildQueryString({ q })}`)
                .then((items) => {
                    if (!cancelled) {
                        setSuggestions(items);
                        setActiveSuggestionIdx(-1);
                    }
                })
                .catch(() => {
                    if (!cancelled) {
                        setSuggestions([]);
                        setActiveSuggestionIdx(-1);
                    }
                });
        }, 200);
        return () => {
            cancelled = true;
            window.clearTimeout(timer);
        };
    }, [form.visitorName]);

    const handleResetForm = () => {
        setForm(DEFAULT_CHECKIN);
        setErrors({});
        setResult(null);
        setSuggestions([]);
        setShowSuggestions(false);
        setActiveSuggestionIdx(-1);
        setSelectedPriorDenials(0);
    };

    const handleSelectSuggestion = (item) => {
        setForm((prev) => ({
            ...prev,
            visitorName: item.visitorName,
            contactNumber: item.contactNumber ?? '',
        }));
        setSelectedPriorDenials(item.previouslyDeniedCount);
        setShowSuggestions(false);
        setActiveSuggestionIdx(-1);
        setSuggestions([]);
        setErrors((prev) => ({ ...prev, visitorName: undefined, contactNumber: undefined }));
    };

    const handleSubmit = async (event) => {
        event.preventDefault();
        if (submittingRef.current) return;

        const nextErrors = {};
        const nameRes = validatePersonName(form.visitorName, {
            requireTwoParts: false,
            minLength: 2,
            label: 'Visitor name',
        });
        if (!nameRes.valid) nextErrors.visitorName = nameRes.error;

        const trimmedPurpose = form.purpose.trim();
        if (!trimmedPurpose) {
            nextErrors.purpose = 'Purpose of visit is required.';
        } else if (trimmedPurpose.length < 2 || !/\p{L}/u.test(trimmedPurpose)) {
            nextErrors.purpose = 'Purpose of visit must contain valid text (at least 2 characters).';
        }
        if (!form.tenantId) nextErrors.tenantId = 'Select the tenant being visited.';
        if (!form.idVerified) {
            nextErrors.idVerified =
                'Confirm that you visually checked a valid physical ID matching the visitor name.';
        }

        setErrors(nextErrors);
        if (nextErrors.visitorName) {
            nameRef.current?.focus();
            return;
        }
        if (nextErrors.tenantId) {
            tenantRef.current?.focus();
            return;
        }
        if (nextErrors.purpose) {
            purposeRef.current?.focus();
            return;
        }
        if (nextErrors.idVerified) {
            idVerifiedRef.current?.focus();
            return;
        }

        submittingRef.current = true;
        setSubmitting(true);
        setErrors({});
        try {
            const trimmedPhone = form.contactNumber.trim();
            const response = await apiPost('/visitors/check-in', {
                visitorName: form.visitorName.trim(),
                contactNumber: trimmedPhone || null,
                purpose: trimmedPurpose,
                tenantId: Number(form.tenantId),
                idVerified: form.idVerified,
            });
            if (response.decision === 'ALLOWED') {
                onAllowed(form.visitorName.trim());
            } else if (response.decision === 'DENIED') {
                setResult(response);
                onDenied();
            }
        } catch (err) {
            if (err instanceof ApiError) {
                setErrors({
                    form: err.message,
                    visitorName: err.fieldErrors?.visitorName,
                    contactNumber: err.fieldErrors?.contactNumber,
                    purpose: err.fieldErrors?.purpose,
                    tenantId: err.fieldErrors?.tenantId,
                });
            } else {
                setErrors({ form: 'Unable to record visitor right now. Please try again.' });
            }
        } finally {
            submittingRef.current = false;
            setSubmitting(false);
        }
    };

    if (result?.decision === 'DENIED') {
        return (
            <div className="visitor-denied-panel" role="alert">
                <div className="visitor-denied-header">
                    <div>
                        <h2 style={{ color: 'var(--color-stamp-red)', marginBlockEnd: '4px' }}>
                            Entry denied
                        </h2>
                        <p className="prose">{result.message}</p>
                        <p className="text-sm text-muted" style={{ marginBlockStart: '4px' }}>
                            This denied attempt has been recorded in the visitor log.
                        </p>
                    </div>
                    <RubberStamp variant="DENIED" size="md" animate />
                </div>

                {result.matchedBlocklistEntry && (
                    <div className="matched-entry-box">
                        <div>
                            <div className="audit-meta-label">Blocklist name</div>
                            <strong>{result.matchedBlocklistEntry.fullName}</strong>
                        </div>
                        <div>
                            <div className="audit-meta-label">Category</div>
                            <strong>
                                {CATEGORY_LABELS[result.matchedBlocklistEntry.reasonCategory]}
                            </strong>
                        </div>
                        <div>
                            <div className="audit-meta-label">Duration</div>
                            <strong>
                                {result.matchedBlocklistEntry.permanent
                                    ? 'Permanent'
                                    : `Until ${formatPhDate(result.matchedBlocklistEntry.expiresAt)}`}
                            </strong>
                        </div>
                        <div style={{ gridColumn: '1 / -1' }}>
                            <div className="audit-meta-label">Reason</div>
                            <div>{result.matchedBlocklistEntry.reason}</div>
                        </div>
                    </div>
                )}

                <div className="button-row button-row--end">
                    <button type="button" className="btn btn-secondary" onClick={handleResetForm}>
                        Record another visitor
                    </button>
                    <button type="button" className="btn btn-primary" onClick={onClose}>
                        Close
                    </button>
                </div>
            </div>
        );
    }

    const isSuggestionsOpen = showSuggestions && suggestions.length > 0;
    const activeOptionId =
        isSuggestionsOpen && activeSuggestionIdx >= 0 && activeSuggestionIdx < suggestions.length
            ? `${suggestionsListId}-opt-${activeSuggestionIdx}`
            : undefined;

    return (
        <form className="visitor-checkin-form" onSubmit={handleSubmit} noValidate>
            {errors.form && (
                <div style={{ marginBlockEnd: 'var(--space-3)' }}>
                    <AlertBanner variant="error" title="Check-in denied" message={errors.form} />
                </div>
            )}

            {selectedPriorDenials > 0 && (
                <div style={{ marginBlockEnd: 'var(--space-3)' }}>
                    <AlertBanner
                        variant="warning"
                        message={`Returning visitor notice: previously denied ${selectedPriorDenials} ${selectedPriorDenials === 1 ? 'time' : 'times'}.`}
                    />
                </div>
            )}

            <FormField
                id="visitor-checkin-name"
                label="Visitor full name"
                required
                error={errors.visitorName}
            >
                <div className="autocomplete-wrap">
                    <input
                        id="visitor-checkin-name"
                        ref={nameRef}
                        type="text"
                        role="combobox"
                        aria-autocomplete="list"
                        aria-expanded={isSuggestionsOpen}
                        aria-controls={isSuggestionsOpen ? suggestionsListId : undefined}
                        aria-activedescendant={activeOptionId}
                        aria-invalid={Boolean(errors.visitorName)}
                        className="form-input"
                        value={form.visitorName}
                        onChange={(e) => {
                            const val = e.target.value;
                            setForm((prev) => ({ ...prev, visitorName: val }));
                            setSelectedPriorDenials(0);
                            setActiveSuggestionIdx(-1);
                            setShowSuggestions(val.trim().length >= 2);
                            if (val.trim().length < 2) setSuggestions([]);
                            if (errors.visitorName) {
                                setErrors((p) => ({ ...p, visitorName: undefined }));
                            }
                        }}
                        onFocus={() => {
                            if (suggestions.length > 0) setShowSuggestions(true);
                        }}
                        onBlur={() => {
                            window.setTimeout(() => {
                                setShowSuggestions(false);
                                setActiveSuggestionIdx(-1);
                            }, 180);
                        }}
                        onKeyDown={(e) => {
                            if (!isSuggestionsOpen) {
                                if (e.key === 'ArrowDown' && suggestions.length > 0) {
                                    e.preventDefault();
                                    setShowSuggestions(true);
                                    setActiveSuggestionIdx(0);
                                }
                                return;
                            }
                            if (e.key === 'ArrowDown') {
                                e.preventDefault();
                                setActiveSuggestionIdx((idx) => (idx + 1) % suggestions.length);
                            } else if (e.key === 'ArrowUp') {
                                e.preventDefault();
                                setActiveSuggestionIdx((idx) =>
                                    idx <= 0 ? suggestions.length - 1 : idx - 1
                                );
                            } else if (
                                e.key === 'Enter' &&
                                activeSuggestionIdx >= 0 &&
                                activeSuggestionIdx < suggestions.length
                            ) {
                                e.preventDefault();
                                handleSelectSuggestion(suggestions[activeSuggestionIdx]);
                            } else if (e.key === 'Escape') {
                                e.preventDefault();
                                e.stopPropagation();
                                setShowSuggestions(false);
                                setActiveSuggestionIdx(-1);
                            }
                        }}
                        placeholder="Full name"
                        autoComplete="off"
                        maxLength={150}
                        required
                        autoFocus
                        disabled={submitting}
                    />
                    {isSuggestionsOpen && (
                        <ul
                            id={suggestionsListId}
                            className="autocomplete-list"
                            role="listbox"
                            aria-label="Returning visitors"
                        >
                            {suggestions.map((s, idx) => {
                                const isActive = activeSuggestionIdx === idx;
                                return (
                                    <li
                                        key={`${s.visitorName}-${s.contactNumber ?? ''}`}
                                        id={`${suggestionsListId}-opt-${idx}`}
                                        role="option"
                                        aria-selected={isActive}
                                    >
                                        <button
                                            type="button"
                                            tabIndex={-1}
                                            className="autocomplete-item-btn"
                                            style={
                                                isActive
                                                    ? { backgroundColor: 'var(--color-ledger-mint)' }
                                                    : undefined
                                            }
                                            onMouseEnter={() => setActiveSuggestionIdx(idx)}
                                            onMouseDown={(e) => {
                                                e.preventDefault();
                                                handleSelectSuggestion(s);
                                            }}
                                        >
                                            <strong>{s.visitorName}</strong>
                                            <span className="text-sm text-muted tabular-nums">
                                                {s.maskedContactNumber
                                                    ? `${s.maskedContactNumber} · `
                                                    : ''}
                                                Last visit {formatPhDate(s.lastVisitDate)}
                                                {s.previouslyDeniedCount > 0
                                                    ? ` · Previously denied ${s.previouslyDeniedCount}x`
                                                    : ''}
                                            </span>
                                        </button>
                                    </li>
                                );
                            })}
                        </ul>
                    )}
                </div>
            </FormField>

            <FormField
                id="visitor-checkin-phone"
                label="Contact number (optional)"
                hint="09XX or +639XX"
                error={errors.contactNumber}
            >
                <input
                    id="visitor-checkin-phone"
                    type="tel"
                    inputMode="tel"
                    className="form-input tabular-nums"
                    value={form.contactNumber}
                    onChange={(e) => {
                        setForm((prev) => ({ ...prev, contactNumber: e.target.value }));
                        if (errors.contactNumber) {
                            setErrors((p) => ({ ...p, contactNumber: undefined }));
                        }
                    }}
                    placeholder="0917 123 4567"
                    disabled={submitting}
                    aria-invalid={Boolean(errors.contactNumber)}
                />
            </FormField>

            <FormField
                id="visitor-checkin-tenant"
                label="Tenant visited"
                required
                error={errors.tenantId}
            >
                <select
                    id="visitor-checkin-tenant"
                    ref={tenantRef}
                    className="form-select"
                    value={form.tenantId}
                    onChange={(e) => {
                        setForm((prev) => ({ ...prev, tenantId: e.target.value }));
                        if (errors.tenantId) setErrors((p) => ({ ...p, tenantId: undefined }));
                    }}
                    required
                    disabled={submitting}
                    aria-invalid={Boolean(errors.tenantId)}
                >
                    <option value="" disabled>
                        Select active tenant…
                    </option>
                    {activeTenants.map((t) => (
                        <option key={t.id} value={String(t.id)}>
                            {t.fullName}
                            {t.roomNumber ? ` — Room ${t.roomNumber}` : ' — Unassigned'}
                        </option>
                    ))}
                </select>
            </FormField>

            <FormField
                id="visitor-checkin-purpose"
                label="Purpose of visit"
                required
                error={errors.purpose}
            >
                <input
                    id="visitor-checkin-purpose"
                    ref={purposeRef}
                    type="text"
                    className="form-input"
                    value={form.purpose}
                    onChange={(e) => {
                        setForm((prev) => ({ ...prev, purpose: e.target.value }));
                        if (errors.purpose) setErrors((p) => ({ ...p, purpose: undefined }));
                    }}
                    placeholder="e.g. Family visit, delivery"
                    maxLength={300}
                    required
                    disabled={submitting}
                    aria-invalid={Boolean(errors.purpose)}
                />
            </FormField>

            <div className="visitor-checkin-extras">
                <div className="form-field">
                    <label className="checkbox-field" htmlFor="visitor-checkin-id-verified">
                        <input
                            id="visitor-checkin-id-verified"
                            ref={idVerifiedRef}
                            type="checkbox"
                            checked={form.idVerified}
                            aria-invalid={errors.idVerified ? 'true' : 'false'}
                            aria-describedby="visitor-checkin-id-verified-hint"
                            onChange={(e) => {
                                setForm((prev) => ({ ...prev, idVerified: e.target.checked }));
                                if (e.target.checked && errors.idVerified) {
                                    setErrors((p) => ({ ...p, idVerified: undefined }));
                                }
                            }}
                            required
                            disabled={submitting}
                        />
                        <span>
                            Valid physical ID visually checked{' '}
                            <span className="form-required-mark" aria-hidden="true">
                                *
                            </span>
                        </span>
                    </label>
                    <span id="visitor-checkin-id-verified-hint" className="form-hint">
                        Check name against physical ID — do not record ID numbers.
                    </span>
                    {errors.idVerified && (
                        <div className="form-error">
                            <AlertCircle size={15} strokeWidth={2} aria-hidden="true" />
                            <span>{errors.idVerified}</span>
                        </div>
                    )}
                </div>
            </div>

            <div className="button-row button-row--end visitor-checkin-actions">
                <button type="button" className="btn btn-secondary" onClick={onClose} disabled={submitting}>
                    Cancel
                </button>
                <button type="submit" className="btn btn-primary" disabled={submitting}>
                    {submitting ? 'Checking blocklist…' : 'Record visitor'}
                </button>
            </div>
        </form>
    );
}

export function VisitorCheckInModal({
    open,
    sessionKey,
    activeTenants,
    onClose,
    onAllowed,
    onDenied,
}) {
    const [submitting, setSubmitting] = useState(false);

    return (
        <ModalDialog
            open={open}
            onClose={() => {
                if (!submitting) onClose();
            }}
            title="Record visitor"
            description="Screens the visitor against the active blocklist before allowing entry."
            size="md"
            lightDismiss={!submitting}
            busy={submitting}
        >
            {open && (
                <VisitorCheckInForm
                    key={sessionKey}
                    activeTenants={activeTenants}
                    onClose={onClose}
                    onAllowed={onAllowed}
                    onDenied={onDenied}
                    submitting={submitting}
                    setSubmitting={setSubmitting}
                />
            )}
        </ModalDialog>
    );
}
