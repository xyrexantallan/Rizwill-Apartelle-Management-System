import { useCallback, useMemo, useRef, useState } from 'react';
import { AlertCircle } from 'lucide-react';
import { apiGet, apiPost, apiPut, buildQueryString } from '../../../shared/api/client';
import { AlertBanner, FormField, KeyTag, ModalDialog, PesoAmount } from '../../../shared/components';
import { formatPeso } from '../../../shared/utils/format';
import {
    extractApiErrorMessage,
    extractFieldErrors,
    formatBillingMonth,
    getCurrentPhYearMonth,
    getDefaultDueDateForMonth,
    getMaxDueDateForMonth,
    parseMoney,
    safeRoomStatus,
    toMoneyInput,
} from '../utils/billingHelpers';

function buildInitialForm(mode, editingBill) {
    if (mode === 'edit' && editingBill) {
        return {
            tenantId: String(editingBill.tenantId),
            billingMonth: editingBill.billingMonth,
            rentAmount: toMoneyInput(editingBill.rentAmount),
            utilitiesAmount: toMoneyInput(editingBill.utilitiesAmount),
            otherChargesAmount: toMoneyInput(editingBill.otherChargesAmount),
            dueDate: editingBill.dueDate,
        };
    }
    const month = getCurrentPhYearMonth();
    return {
        tenantId: '',
        billingMonth: month,
        rentAmount: '',
        utilitiesAmount: '0.00',
        otherChargesAmount: '0.00',
        dueDate: getDefaultDueDateForMonth(month, 5),
    };
}

function validateBillForm(form, mode, minPaidAmount = 0) {
    const errors = {};
    if (mode === 'create') {
        if (!form.tenantId) {
            errors.tenantId = 'Select a tenant.';
        }
        if (!/^\d{4}-(0[1-9]|1[0-2])$/.test(form.billingMonth.trim())) {
            errors.billingMonth = 'Select a valid billing month (YYYY-MM).';
        }
    }

    const rent = parseMoney(form.rentAmount);
    if (rent === null || rent < 0) {
        errors.rentAmount = 'Rent amount must be ₱0.00 or higher.';
    }

    const utilities = parseMoney(form.utilitiesAmount);
    if (utilities === null || utilities < 0) {
        errors.utilitiesAmount = 'Utilities amount must be ₱0.00 or higher.';
    }

    const other = parseMoney(form.otherChargesAmount);
    if (other === null || other < 0) {
        errors.otherChargesAmount = 'Other charges must be ₱0.00 or higher.';
    }

    if (!form.dueDate) {
        errors.dueDate = 'Due date is required.';
    } else if (/^\d{4}-(0[1-9]|1[0-2])$/.test(form.billingMonth.trim())) {
        const minDue = `${form.billingMonth.trim()}-01`;
        const maxDue = getMaxDueDateForMonth(form.billingMonth.trim());
        if (form.dueDate < minDue) {
            errors.dueDate = `Due date cannot be earlier than ${minDue}.`;
        } else if (maxDue && form.dueDate > maxDue) {
            errors.dueDate = 'Due date cannot be more than 3 months after the billing month.';
        }
    }

    if (rent !== null && utilities !== null && other !== null) {
        const total = Math.round((rent + utilities + other) * 100) / 100;
        if (total <= 0) {
            errors.total = 'Total bill amount must be greater than ₱0.00.';
        } else if (mode === 'edit' && total < minPaidAmount) {
            errors.total = `Total cannot be less than the amount already paid (${formatPeso(minPaidAmount)}).`;
        }
    }
    return errors;
}

function BillFormContent({ mode, editingBill, tenants, onClose, onSaved, saving, setSaving }) {
    const [form, setForm] = useState(() => buildInitialForm(mode, editingBill));
    const [touched, setTouched] = useState({});
    const [submitted, setSubmitted] = useState(false);
    const [serverError, setServerError] = useState(null);
    const [serverFieldErrors, setServerFieldErrors] = useState({});
    const [rentSuggestion, setRentSuggestion] = useState(null);
    const [rentSuggestionLoading, setRentSuggestionLoading] = useState(false);
    const [rentSuggestionError, setRentSuggestionError] = useState(null);

    const savingRef = useRef(false);
    const suggestRequestRef = useRef(0);

    const activeTenants = useMemo(() => tenants.filter((t) => t.status === 'ACTIVE'), [tenants]);
    const movedOutTenants = useMemo(() => tenants.filter((t) => t.status !== 'ACTIVE'), [tenants]);

    const fetchRentSuggestion = useCallback(async (tenantIdStr) => {
        const reqId = ++suggestRequestRef.current;
        setRentSuggestion(null);
        setRentSuggestionError(null);
        if (!tenantIdStr) {
            setRentSuggestionLoading(false);
            return;
        }
        setRentSuggestionLoading(true);
        try {
            const suggestion = await apiGet(
                `/bills/suggest-rent${buildQueryString({ tenantId: tenantIdStr })}`
            );
            if (suggestRequestRef.current !== reqId) return;
            setRentSuggestion(suggestion);
            setForm((prev) => ({
                ...prev,
                rentAmount: toMoneyInput(suggestion.suggestedRent),
            }));
        } catch (err) {
            if (suggestRequestRef.current !== reqId) return;
            setRentSuggestionError(
                extractApiErrorMessage(err, 'Could not suggest rent for this tenant.')
            );
        } finally {
            if (suggestRequestRef.current === reqId) {
                setRentSuggestionLoading(false);
            }
        }
    }, []);

    const computedTotal = useMemo(() => {
        const r = parseMoney(form.rentAmount) ?? 0;
        const u = parseMoney(form.utilitiesAmount) ?? 0;
        const o = parseMoney(form.otherChargesAmount) ?? 0;
        return Math.max(0, Math.round((r + u + o) * 100) / 100);
    }, [form.rentAmount, form.utilitiesAmount, form.otherChargesAmount]);

    const liveErrors = useMemo(
        () => validateBillForm(form, mode, Number(editingBill?.paidAmount ?? 0)),
        [form, mode, editingBill]
    );

    const visibleError = (field) => {
        if (serverFieldErrors[field]) return serverFieldErrors[field];
        if (submitted || touched[field]) return liveErrors[field];
        return undefined;
    };

    const handleSubmit = async (e) => {
        e.preventDefault();
        if (savingRef.current) return;
        setSubmitted(true);
        setServerError(null);
        setServerFieldErrors({});

        const errs = validateBillForm(form, mode, Number(editingBill?.paidAmount ?? 0));
        if (Object.keys(errs).length > 0) return;

        const rentAmount = parseMoney(form.rentAmount) ?? 0;
        const utilitiesAmount = parseMoney(form.utilitiesAmount) ?? 0;
        const otherChargesAmount = parseMoney(form.otherChargesAmount) ?? 0;

        savingRef.current = true;
        setSaving(true);
        try {
            if (mode === 'create') {
                const created = await apiPost('/bills', {
                    tenantId: Number(form.tenantId),
                    billingMonth: form.billingMonth.trim(),
                    rentAmount,
                    utilitiesAmount,
                    otherChargesAmount,
                    dueDate: form.dueDate,
                });
                onSaved(created, 'create');
            } else if (editingBill) {
                const updated = await apiPut(`/bills/${editingBill.id}`, {
                    rentAmount,
                    utilitiesAmount,
                    otherChargesAmount,
                    dueDate: form.dueDate,
                });
                onSaved(updated, 'edit');
            }
        } catch (err) {
            setServerError(extractApiErrorMessage(err, 'Could not save bill.'));
            setServerFieldErrors(extractFieldErrors(err));
        } finally {
            savingRef.current = false;
            setSaving(false);
        }
    };

    const tenantError = visibleError('tenantId');
    const monthError = visibleError('billingMonth');
    const rentError = visibleError('rentAmount');
    const dueError = visibleError('dueDate');
    const utilitiesError = visibleError('utilitiesAmount');
    const otherError = visibleError('otherChargesAmount');

    return (
        <form onSubmit={handleSubmit} noValidate>
            {serverError && (
                <div style={{ marginBlockEnd: 'var(--space-3)' }}>
                    <AlertBanner variant="error" title="Action denied" message={serverError} />
                </div>
            )}

            {mode === 'edit' && editingBill && (
                <div className="audit-meta-grid">
                    <div className="audit-meta-item">
                        <span className="audit-meta-label">Tenant</span>
                        <span className="audit-meta-value">
                            <strong>{editingBill.tenantName}</strong>
                        </span>
                    </div>
                    <div className="audit-meta-item">
                        <span className="audit-meta-label">Room</span>
                        <span className="audit-meta-value">
                            {editingBill.roomNumber ? (
                                <KeyTag
                                    roomNumber={editingBill.roomNumber}
                                    status={safeRoomStatus(editingBill.roomStatus)}
                                    size="sm"
                                />
                            ) : (
                                '—'
                            )}
                        </span>
                    </div>
                    <div className="audit-meta-item">
                        <span className="audit-meta-label">Billing month</span>
                        <span className="audit-meta-value">
                            {formatBillingMonth(editingBill.billingMonth)}
                        </span>
                    </div>
                    {Number(editingBill.paidAmount) > 0 && (
                        <div className="audit-meta-item">
                            <span className="audit-meta-label">Already paid</span>
                            <span className="audit-meta-value">
                                <PesoAmount amount={editingBill.paidAmount} />
                            </span>
                        </div>
                    )}
                </div>
            )}

            {mode === 'create' && (
                <div className="form-grid mb-3">
                    <FormField id="bill-form-tenant" label="Tenant" required error={tenantError}>
                        <select
                            id="bill-form-tenant"
                            className="form-select"
                            value={form.tenantId}
                            onChange={(e) => {
                                const nextId = e.target.value;
                                setForm((prev) => ({ ...prev, tenantId: nextId }));
                                setTouched((t) => ({ ...t, tenantId: true }));
                                setServerError(null);
                                void fetchRentSuggestion(nextId);
                            }}
                            disabled={saving}
                            required
                            aria-invalid={Boolean(tenantError)}
                        >
                            <option value="">Select tenant…</option>
                            {activeTenants.length > 0 && (
                                <optgroup label="Active tenants">
                                    {activeTenants.map((t) => (
                                        <option key={t.id} value={t.id}>
                                            {t.fullName}
                                            {t.roomNumber
                                                ? ` — Room ${t.roomNumber}`
                                                : ' — No room'}
                                        </option>
                                    ))}
                                </optgroup>
                            )}
                            {movedOutTenants.length > 0 && (
                                <optgroup label="Moved-out tenants">
                                    {movedOutTenants.map((t) => (
                                        <option key={t.id} value={t.id}>
                                            {t.fullName}
                                            {t.roomNumber
                                                ? ` — Room ${t.roomNumber}`
                                                : ' — No room'}
                                        </option>
                                    ))}
                                </optgroup>
                            )}
                        </select>
                    </FormField>

                    <FormField
                        id="bill-form-month"
                        label="Billing month"
                        required
                        error={monthError}
                    >
                        <input
                            id="bill-form-month"
                            type="month"
                            className="form-input"
                            value={form.billingMonth}
                            onChange={(e) => {
                                const nextMonth = e.target.value;
                                setForm((prev) => ({
                                    ...prev,
                                    billingMonth: nextMonth,
                                    dueDate: /^\d{4}-(0[1-9]|1[0-2])$/.test(nextMonth)
                                        ? getDefaultDueDateForMonth(nextMonth, 5)
                                        : prev.dueDate,
                                }));
                                setTouched((t) => ({ ...t, billingMonth: true }));
                            }}
                            disabled={saving}
                            required
                            aria-invalid={Boolean(monthError)}
                        />
                    </FormField>
                </div>
            )}

            {mode === 'create' && rentSuggestionLoading && (
                <p className="text-sm text-muted" style={{ marginBlockEnd: 'var(--space-3)' }}>
                    Calculating suggested room rent…
                </p>
            )}

            {mode === 'create' && rentSuggestionError && (
                <div style={{ marginBlockEnd: 'var(--space-3)' }}>
                    <AlertBanner
                        variant="error"
                        title="Rent suggestion unavailable"
                        message={rentSuggestionError}
                    />
                </div>
            )}

            {mode === 'create' && rentSuggestion && (
                <div
                    style={{
                        display: 'flex',
                        flexWrap: 'wrap',
                        alignItems: 'center',
                        justifyContent: 'space-between',
                        gap: 'var(--space-2)',
                        padding: 'var(--space-2) var(--space-3)',
                        marginBlockEnd: 'var(--space-3)',
                        border: '1px solid var(--color-ruled-line)',
                        borderInlineStart: '3px solid var(--color-wall-teal)',
                        borderRadius: 'var(--radius-sheet)',
                        backgroundColor: 'var(--surface-mint-subtle)',
                    }}
                >
                    <div
                        style={{
                            display: 'flex',
                            flexWrap: 'wrap',
                            alignItems: 'center',
                            gap: 'var(--space-2)',
                        }}
                    >
                        <KeyTag
                            roomNumber={rentSuggestion.roomNumber}
                            status={safeRoomStatus(rentSuggestion.roomStatus)}
                            size="sm"
                        />
                        <span className="text-sm tabular-nums">
                            Suggested rent: <strong>{rentSuggestion.formula}</strong>
                        </span>
                    </div>
                    {form.rentAmount !== toMoneyInput(rentSuggestion.suggestedRent) && (
                        <button
                            type="button"
                            className="btn btn-sm btn-ghost"
                            onClick={() =>
                                setForm((prev) => ({
                                    ...prev,
                                    rentAmount: toMoneyInput(rentSuggestion.suggestedRent),
                                }))
                            }
                        >
                            Use suggested
                        </button>
                    )}
                </div>
            )}

            <div className="form-grid mb-3">
                <FormField
                    id="bill-form-rent"
                    label="Rent (₱)"
                    hint={
                        mode === 'create' && rentSuggestion
                            ? `Formula: ${rentSuggestion.formula} (editable)`
                            : 'Monthly rent charge'
                    }
                    error={rentError}
                >
                    <input
                        id="bill-form-rent"
                        type="number"
                        inputMode="decimal"
                        step="0.01"
                        min="0"
                        className="form-input tabular-nums"
                        value={form.rentAmount}
                        onChange={(e) => {
                            setForm((prev) => ({ ...prev, rentAmount: e.target.value }));
                            setTouched((t) => ({ ...t, rentAmount: true }));
                        }}
                        disabled={saving}
                        aria-invalid={Boolean(rentError)}
                    />
                </FormField>

                <FormField id="bill-form-due" label="Due date" required error={dueError}>
                    <input
                        id="bill-form-due"
                        type="date"
                        min={
                            /^\d{4}-(0[1-9]|1[0-2])$/.test(form.billingMonth.trim())
                                ? `${form.billingMonth.trim()}-01`
                                : undefined
                        }
                        max={getMaxDueDateForMonth(form.billingMonth) ?? undefined}
                        className="form-input tabular-nums"
                        value={form.dueDate}
                        onChange={(e) => {
                            setForm((prev) => ({ ...prev, dueDate: e.target.value }));
                            setTouched((t) => ({ ...t, dueDate: true }));
                        }}
                        disabled={saving}
                        required
                        aria-invalid={Boolean(dueError)}
                    />
                </FormField>
            </div>

            <div className="form-grid mb-3">
                <FormField
                    id="bill-form-utilities"
                    label="Utilities (₱)"
                    hint="Electricity, water, etc."
                    error={utilitiesError}
                >
                    <input
                        id="bill-form-utilities"
                        type="number"
                        inputMode="decimal"
                        step="0.01"
                        min="0"
                        className="form-input tabular-nums"
                        value={form.utilitiesAmount}
                        onChange={(e) => {
                            setForm((prev) => ({ ...prev, utilitiesAmount: e.target.value }));
                            setTouched((t) => ({ ...t, utilitiesAmount: true }));
                        }}
                        disabled={saving}
                        aria-invalid={Boolean(utilitiesError)}
                    />
                </FormField>

                <FormField
                    id="bill-form-other"
                    label="Other charges (₱)"
                    hint="Optional extra fees"
                    error={otherError}
                >
                    <input
                        id="bill-form-other"
                        type="number"
                        inputMode="decimal"
                        step="0.01"
                        min="0"
                        className="form-input tabular-nums"
                        value={form.otherChargesAmount}
                        onChange={(e) => {
                            setForm((prev) => ({ ...prev, otherChargesAmount: e.target.value }));
                            setTouched((t) => ({ ...t, otherChargesAmount: true }));
                        }}
                        disabled={saving}
                        aria-invalid={Boolean(otherError)}
                    />
                </FormField>
            </div>

            <div
                style={{
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'space-between',
                    gap: 'var(--space-2)',
                    padding: 'var(--space-3)',
                    marginBlockStart: 'var(--space-3)',
                    border: '1px solid var(--color-ruled-line)',
                    borderRadius: 'var(--radius-sheet)',
                    backgroundColor: 'var(--surface-mint-subtle)',
                }}
            >
                <span style={{ fontWeight: 600 }}>Total bill amount</span>
                <span style={{ fontSize: 'var(--text-md)', fontWeight: 700 }}>
                    <PesoAmount amount={computedTotal} />
                </span>
            </div>

            {visibleError('total') && (
                <div className="form-error" style={{ marginBlockStart: 'var(--space-2)' }}>
                    <AlertCircle size={15} aria-hidden="true" />
                    <span>{visibleError('total')}</span>
                </div>
            )}

            <div className="button-row button-row--end" style={{ marginBlockStart: 'var(--space-4)' }}>
                <button type="button" className="btn btn-secondary" onClick={onClose} disabled={saving}>
                    Cancel
                </button>
                <button type="submit" className="btn btn-primary" disabled={saving}>
                    {saving ? 'Saving…' : mode === 'edit' ? 'Save bill' : 'Create bill'}
                </button>
            </div>
        </form>
    );
}

export function BillFormModal({ mode, editingBill, tenants, onClose, onSaved }) {
    const [saving, setSaving] = useState(false);

    return (
        <ModalDialog
            open={mode !== null}
            onClose={() => {
                if (!saving) onClose();
            }}
            title={mode === 'edit' ? 'Edit bill' : 'Create bill'}
            description={
                mode === 'edit' && editingBill
                    ? `${editingBill.tenantName} · ${formatBillingMonth(editingBill.billingMonth)}`
                    : 'Select a tenant to calculate suggested room rent, then adjust charges as needed.'
            }
            size="md"
            lightDismiss={!saving}
            busy={saving}
        >
            {mode !== null && (
                <BillFormContent
                    key={`${mode}-${editingBill?.id ?? 'new'}`}
                    mode={mode}
                    editingBill={editingBill}
                    tenants={tenants}
                    onClose={onClose}
                    onSaved={onSaved}
                    saving={saving}
                    setSaving={setSaving}
                />
            )}
        </ModalDialog>
    );
}
