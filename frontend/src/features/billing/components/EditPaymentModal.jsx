import { useMemo, useRef, useState } from 'react';
import { apiPut } from '../../../shared/api/client';
import { AlertBanner, FormField, KeyTag, ModalDialog, PesoAmount } from '../../../shared/components';
import { formatPeso, getTodayPhIso } from '../../../shared/utils/format';
import {
    extractApiErrorMessage,
    extractFieldErrors,
    formatBillingMonth,
    parseRequiredMoney,
    safeRoomStatus,
    toMoneyInput,
    validatePaymentReference,
} from '../utils/billingHelpers';
import { PaymentMethodToggle } from './PaymentMethodToggle';
import { PaymentReferenceField } from './PaymentReferenceField';

function validateEditForm(form, maxAllowedAmount) {
    const errors = {};
    const amount = parseRequiredMoney(form.amount);
    if (amount === null || amount <= 0) {
        errors.amount = 'Enter a payment amount greater than ₱0.00.';
    } else if (maxAllowedAmount !== null && amount > maxAllowedAmount + 0.0001) {
        errors.amount = `Amount cannot exceed ${formatPeso(maxAllowedAmount)} for this bill.`;
    }
    const refCheck = validatePaymentReference(form.method, form.referenceNumber);
    if (!refCheck.valid) {
        errors.referenceNumber = refCheck.error;
    }
    const todayPh = getTodayPhIso();
    if (!form.paymentDate) {
        errors.paymentDate = 'Payment date is required.';
    } else if (form.paymentDate > todayPh) {
        errors.paymentDate = 'Payment date cannot be in the future.';
    }
    return errors;
}

function EditPaymentForm({ payment, onClose, onSaved, saving, setSaving }) {
    const [form, setForm] = useState({
        amount: toMoneyInput(payment.amount),
        method: payment.method,
        referenceNumber: payment.referenceNumber ?? '',
        paymentDate: payment.paymentDate,
    });
    const [touched, setTouched] = useState({});
    const [submitted, setSubmitted] = useState(false);
    const [serverError, setServerError] = useState(null);
    const [fieldErrors, setFieldErrors] = useState({});
    const [refVerify, setRefVerify] = useState({ checking: false, duplicate: false });
    const savingRef = useRef(false);

    const maxAllowed = useMemo(() => {
        if (payment.onVoidedBill || payment.billBalance == null) return null;
        return Math.round((Number(payment.billBalance) + Number(payment.amount)) * 100) / 100;
    }, [payment]);

    const liveErrors = useMemo(() => validateEditForm(form, maxAllowed), [form, maxAllowed]);

    const visibleError = (field) => {
        if (fieldErrors[field]) return fieldErrors[field];
        if (submitted || touched[field]) return liveErrors[field];
        return undefined;
    };

    const handleSubmit = async (e) => {
        e.preventDefault();
        if (savingRef.current) return;
        setSubmitted(true);
        setServerError(null);
        setFieldErrors({});

        const errs = validateEditForm(form, maxAllowed);
        if (Object.keys(errs).length > 0) return;
        if (form.method !== 'CASH' && refVerify.duplicate) return;

        const payload = {
            amount: parseRequiredMoney(form.amount),
            method: form.method,
            referenceNumber: form.method === 'CASH' ? null : form.referenceNumber.trim() || null,
            paymentDate: form.paymentDate,
        };

        savingRef.current = true;
        setSaving(true);
        try {
            const updated = await apiPut(`/payments/${payment.id}`, payload);
            onSaved(updated);
        } catch (err) {
            setServerError(extractApiErrorMessage(err, 'Could not update payment.'));
            setFieldErrors(extractFieldErrors(err));
        } finally {
            savingRef.current = false;
            setSaving(false);
        }
    };

    const amountError = visibleError('amount');
    const dateError = visibleError('paymentDate');

    return (
        <form onSubmit={handleSubmit} noValidate>
            {serverError && (
                <div className="mb-3">
                    <AlertBanner variant="error" title="Update denied" message={serverError} />
                </div>
            )}

            <div className="audit-meta-grid">
                <div className="audit-meta-item">
                    <span className="audit-meta-label">Room</span>
                    <span className="audit-meta-value">
                        {payment.roomNumber ? (
                            <KeyTag
                                roomNumber={payment.roomNumber}
                                status={safeRoomStatus(payment.roomStatus)}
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
                        {formatBillingMonth(payment.billingMonth, true)}
                    </span>
                </div>
                {maxAllowed !== null && (
                    <div className="audit-meta-item">
                        <span className="audit-meta-label">Max allowed</span>
                        <span className="audit-meta-value">
                            <PesoAmount amount={maxAllowed} />
                        </span>
                    </div>
                )}
            </div>

            <FormField id="edit-payment-amount" label="Amount (₱)" required error={amountError}>
                <input
                    id="edit-payment-amount"
                    type="number"
                    inputMode="decimal"
                    step="0.01"
                    min="0.01"
                    max={maxAllowed ?? undefined}
                    className="form-input tabular-nums"
                    value={form.amount}
                    onChange={(e) => {
                        setForm((prev) => ({ ...prev, amount: e.target.value }));
                        setTouched((t) => ({ ...t, amount: true }));
                    }}
                    disabled={saving}
                    required
                    aria-invalid={Boolean(amountError)}
                />
            </FormField>

            <PaymentMethodToggle
                value={form.method}
                onChange={(m) =>
                    setForm((prev) => ({
                        ...prev,
                        method: m,
                        referenceNumber: m === 'CASH' ? '' : prev.referenceNumber,
                    }))
                }
                disabled={saving}
            />

            {form.method !== 'CASH' && (
                <PaymentReferenceField
                    id="edit-payment-ref"
                    method={form.method}
                    value={form.referenceNumber}
                    excludePaymentId={payment.id}
                    onChange={(nextValue) => {
                        setForm((prev) => ({ ...prev, referenceNumber: nextValue }));
                        setFieldErrors((prev) => ({ ...prev, referenceNumber: undefined }));
                        setServerError(null);
                    }}
                    onBlur={() => setTouched((t) => ({ ...t, referenceNumber: true }))}
                    error={fieldErrors.referenceNumber}
                    touched={Boolean(touched.referenceNumber)}
                    submitted={submitted}
                    disabled={saving}
                    onVerificationChange={setRefVerify}
                />
            )}

            <FormField id="edit-payment-date" label="Payment date" required error={dateError}>
                <input
                    id="edit-payment-date"
                    type="date"
                    max={getTodayPhIso()}
                    className="form-input tabular-nums"
                    value={form.paymentDate}
                    onChange={(e) => {
                        setForm((prev) => ({ ...prev, paymentDate: e.target.value }));
                        setTouched((t) => ({ ...t, paymentDate: true }));
                    }}
                    disabled={saving}
                    required
                    aria-invalid={Boolean(dateError)}
                />
            </FormField>

            <div className="button-row button-row--end" style={{ marginBlockStart: 'var(--space-4)' }}>
                <button type="button" className="btn btn-secondary" onClick={onClose} disabled={saving}>
                    Cancel
                </button>
                <button type="submit" className="btn btn-primary" disabled={saving}>
                    {saving ? 'Updating…' : 'Update payment'}
                </button>
            </div>
        </form>
    );
}

export function EditPaymentModal({ payment, onClose, onSaved }) {
    const [saving, setSaving] = useState(false);

    return (
        <ModalDialog
            open={payment !== null}
            onClose={() => {
                if (!saving) onClose();
            }}
            title="Edit payment"
            description={
                payment ? `Receipt ${payment.receiptNumber} · ${payment.tenantName}` : undefined
            }
            size="sm"
            lightDismiss={false}
            busy={saving}
        >
            {payment && (
                <EditPaymentForm
                    key={payment.id}
                    payment={payment}
                    onClose={onClose}
                    onSaved={onSaved}
                    saving={saving}
                    setSaving={setSaving}
                />
            )}
        </ModalDialog>
    );
}
