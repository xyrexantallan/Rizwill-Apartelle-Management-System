import { useEffect, useId, useMemo, useRef, useState } from 'react';
import { CreditCard } from 'lucide-react';
import { apiGet, apiPost, createIdempotencyKey } from '../api/client';
import { formatPeso, getTodayPhIso } from '../utils/format';
import { extractApiErrorMessage, extractFieldErrors, safeRoomStatus } from '../utils/apiHelpers';
import {
    formatBillingMonth,
    parseRequiredMoney,
    toMoneyInput,
    validatePaymentReference,
} from '../pages/billingHelpers';
import { AlertBanner } from './AlertBanner';
import { FormField } from './FormField';
import { KeyTag } from './KeyTag';
import { ModalDialog } from './ModalDialog';
import { PaymentMethodToggle } from './PaymentMethodToggle';
import { PaymentReferenceField } from './PaymentReferenceField';
import { PesoAmount } from './PesoAmount';
import { StatusChip } from './StatusChip';

function validatePaymentForm(form, targetBill, requireBillSelect) {
    const errors = {};
    if (requireBillSelect && !form.billId) {
        errors.billId = 'Select an unpaid or partial bill.';
    }
    const amount = parseRequiredMoney(form.amount);
    if (amount === null || amount <= 0) {
        errors.amount = 'Enter a payment amount greater than ₱0.00.';
    } else if (targetBill && amount > Number(targetBill.balanceAmount) + 0.0001) {
        errors.amount = `Amount cannot exceed the remaining balance of ${formatPeso(targetBill.balanceAmount)}.`;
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
    if (form.notes.trim().length > 1000) {
        errors.notes = 'Notes must not exceed 1000 characters.';
    }
    return errors;
}

function RecordPaymentForm({
    fixedBill,
    preselectBillId,
    onClose,
    onSuccess,
    saving,
    setSaving,
}) {
    const hasFixedBill = Boolean(fixedBill);
    const [payableBills, setPayableBills] = useState([]);
    const [payableLoading, setPayableLoading] = useState(!hasFixedBill);
    const [payableError, setPayableError] = useState(null);
    const [payableTick, setPayableTick] = useState(0);

    const [form, setForm] = useState(() => ({
        billId: fixedBill ? String(fixedBill.id) : preselectBillId ? String(preselectBillId) : '',
        amount:
            fixedBill && Number(fixedBill.balanceAmount) > 0
                ? toMoneyInput(fixedBill.balanceAmount)
                : '',
        method: 'CASH',
        referenceNumber: '',
        paymentDate: getTodayPhIso(),
        notes: '',
    }));
    const [touched, setTouched] = useState({});
    const [submitted, setSubmitted] = useState(false);
    const [serverError, setServerError] = useState(null);
    const [fieldErrors, setFieldErrors] = useState({});
    const [refVerify, setRefVerify] = useState({ checking: false, duplicate: false });

    const savingRef = useRef(false);
    const idemKeyRef = useRef('');
    const uid = useId();

    useEffect(() => {
        idemKeyRef.current = createIdempotencyKey();
    }, []);

    useEffect(() => {
        if (hasFixedBill) return;
        let cancelled = false;
        apiGet('/bills/payable')
            .then(async (res) => {
                if (cancelled) return;
                const list = Array.isArray(res) ? res : [];
                const byId = new Map(list.map((b) => [b.id, b]));
                let preselected = null;
                if (preselectBillId) {
                    const numericId = Number(preselectBillId);
                    if (Number.isFinite(numericId) && numericId > 0) {
                        preselected = byId.get(numericId) ?? null;
                        if (!preselected) {
                            try {
                                const single = await apiGet(`/bills/${numericId}`);
                                if (
                                    !cancelled &&
                                    (single?.status === 'UNPAID' || single?.status === 'PARTIAL')
                                ) {
                                    byId.set(single.id, single);
                                    preselected = single;
                                }
                            } catch {
                                // Leave unselected if bill does not exist
                            }
                        }
                    }
                }
                if (cancelled) return;
                const sorted = Array.from(byId.values()).sort((a, b) => {
                    if (a.overdue !== b.overdue) return a.overdue ? -1 : 1;
                    return a.dueDate.localeCompare(b.dueDate);
                });
                setPayableBills(sorted);
                if (preselected) {
                    setForm((prev) => ({
                        ...prev,
                        billId: String(preselected.id),
                        amount:
                            Number(preselected.balanceAmount) > 0
                                ? toMoneyInput(preselected.balanceAmount)
                                : '',
                    }));
                } else if (preselectBillId) {
                    setForm((prev) =>
                        prev.billId === String(preselectBillId)
                            ? { ...prev, billId: '', amount: '' }
                            : prev
                    );
                }
                setPayableError(null);
            })
            .catch((err) => {
                if (!cancelled) {
                    setPayableBills([]);
                    setPayableError(extractApiErrorMessage(err, 'Unable to load unpaid bills.'));
                }
            })
            .finally(() => {
                if (!cancelled) {
                    setPayableLoading(false);
                }
            });
        return () => {
            cancelled = true;
        };
    }, [hasFixedBill, preselectBillId, payableTick]);

    const selectedBill = useMemo(() => {
        if (fixedBill) return fixedBill;
        return payableBills.find((b) => String(b.id) === form.billId) ?? null;
    }, [fixedBill, payableBills, form.billId]);

    const liveErrors = useMemo(
        () => validatePaymentForm(form, selectedBill, !hasFixedBill),
        [form, selectedBill, hasFixedBill]
    );

    const visibleError = (field) => {
        if (fieldErrors[field]) return fieldErrors[field];
        if (submitted || touched[field]) return liveErrors[field];
        return undefined;
    };

    const retryPayable = () => {
        setPayableLoading(true);
        setPayableError(null);
        setPayableTick((t) => t + 1);
    };

    const handleSubmit = async (e) => {
        e.preventDefault();
        if (savingRef.current) return;
        setSubmitted(true);
        setServerError(null);
        setFieldErrors({});

        const errs = validatePaymentForm(form, selectedBill, !hasFixedBill);
        if (Object.keys(errs).length > 0) return;
        if (form.method !== 'CASH' && refVerify.duplicate) return;

        const targetBillId = fixedBill ? fixedBill.id : Number(form.billId);
        const payload = {
            billId: targetBillId,
            amount: parseRequiredMoney(form.amount),
            method: form.method,
            referenceNumber: form.method === 'CASH' ? null : form.referenceNumber.trim() || null,
            paymentDate: form.paymentDate,
            notes: form.notes.trim() || null,
        };
        const idemKey = idemKeyRef.current || createIdempotencyKey();
        idemKeyRef.current = idemKey;

        savingRef.current = true;
        setSaving(true);
        try {
            const created = await apiPost('/payments', payload, {
                headers: { 'Idempotency-Key': idemKey },
            });
            onSuccess(created, selectedBill);
        } catch (err) {
            setServerError(extractApiErrorMessage(err, 'Could not record payment.'));
            setFieldErrors(extractFieldErrors(err));
        } finally {
            savingRef.current = false;
            setSaving(false);
        }
    };

    return (
        <form onSubmit={handleSubmit} noValidate>
            {!hasFixedBill && payableError && (
                <div className="mb-3">
                    <AlertBanner
                        variant="error"
                        title="Could not load unpaid bills"
                        message={payableError}
                        primaryAction={{ label: 'Retry', onClick: retryPayable }}
                    />
                </div>
            )}

            {serverError && (
                <div className="mb-3">
                    <AlertBanner variant="error" title="Payment denied" message={serverError} />
                </div>
            )}

            {!hasFixedBill && (
                <FormField
                    id={`${uid}-bill`}
                    label="Unpaid or partial bill"
                    required
                    hint={
                        payableLoading
                            ? 'Loading unpaid bills…'
                            : !payableError && payableBills.length === 0
                              ? 'No unpaid or partial bills available.'
                              : undefined
                    }
                    error={visibleError('billId')}
                >
                    {(fieldProps) => (
                        <select
                            {...fieldProps}
                            className="form-select"
                            value={form.billId}
                            onChange={(e) => {
                                const nextBillId = e.target.value;
                                const picked = payableBills.find(
                                    (b) => String(b.id) === nextBillId
                                );
                                setForm((prev) => ({
                                    ...prev,
                                    billId: nextBillId,
                                    amount: picked ? toMoneyInput(picked.balanceAmount) : '',
                                }));
                                setTouched((t) => ({ ...t, billId: true }));
                                setServerError(null);
                            }}
                            disabled={saving || payableLoading}
                            required
                        >
                            <option value="">Select bill…</option>
                            {payableBills.map((b) => (
                                <option key={b.id} value={b.id}>
                                    {b.tenantName}
                                    {b.roomNumber ? ` · Room ${b.roomNumber}` : ''} ·{' '}
                                    {formatBillingMonth(b.billingMonth, true)} · Balance{' '}
                                    {formatPeso(b.balanceAmount)}
                                </option>
                            ))}
                        </select>
                    )}
                </FormField>
            )}

            {selectedBill && (
                <div className="callout-strip">
                    <div className="row-wrap">
                        {selectedBill.roomNumber && (
                            <KeyTag
                                roomNumber={selectedBill.roomNumber}
                                status={safeRoomStatus(selectedBill.roomStatus)}
                                size="sm"
                            />
                        )}
                        <StatusChip status={selectedBill.status} />
                        {selectedBill.overdue && (
                            <span
                                className="text-sm tabular-nums"
                                style={{ color: 'var(--color-stamp-red)', fontWeight: 600 }}
                            >
                                {selectedBill.daysOverdue}d overdue
                            </span>
                        )}
                    </div>
                    <div className="tabular-nums">
                        <span className="text-sm text-muted">
                            {hasFixedBill ? 'Remaining balance: ' : 'Balance: '}
                        </span>
                        <strong>
                            <PesoAmount amount={selectedBill.balanceAmount} />
                        </strong>
                    </div>
                </div>
            )}

            <FormField
                id={`${uid}-amount`}
                label={hasFixedBill ? 'Amount received (₱)' : 'Amount (₱)'}
                required
                hint={
                    selectedBill
                        ? hasFixedBill
                            ? `Up to ${formatPeso(selectedBill.balanceAmount)}`
                            : `Remaining balance: ${formatPeso(selectedBill.balanceAmount)}`
                        : undefined
                }
                error={visibleError('amount')}
            >
                {(fieldProps) => (
                    <input
                        {...fieldProps}
                        type="number"
                        inputMode="decimal"
                        step="0.01"
                        min="0.01"
                        max={selectedBill ? Number(selectedBill.balanceAmount) : undefined}
                        className="form-input tabular-nums"
                        placeholder="0.00"
                        value={form.amount}
                        onChange={(e) => {
                            setForm((prev) => ({ ...prev, amount: e.target.value }));
                            setTouched((t) => ({ ...t, amount: true }));
                        }}
                        disabled={saving}
                        required
                    />
                )}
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
                    id={`${uid}-ref`}
                    method={form.method}
                    value={form.referenceNumber}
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

            <FormField
                id={`${uid}-date`}
                label="Payment date"
                required
                error={visibleError('paymentDate')}
            >
                {(fieldProps) => (
                    <input
                        {...fieldProps}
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
                    />
                )}
            </FormField>

            <FormField
                id={`${uid}-notes`}
                label="Notes"
                hint="Optional"
                error={visibleError('notes')}
            >
                {(fieldProps) => (
                    <input
                        {...fieldProps}
                        type="text"
                        className="form-input"
                        placeholder="Optional note"
                        value={form.notes}
                        onChange={(e) => setForm((prev) => ({ ...prev, notes: e.target.value }))}
                        disabled={saving}
                    />
                )}
            </FormField>

            <div className="button-row button-row--end mt-4">
                <button
                    type="button"
                    className="btn btn-secondary money-touch-target"
                    onClick={onClose}
                    disabled={saving}
                >
                    Cancel
                </button>
                <button
                    type="submit"
                    className="btn btn-primary money-touch-target"
                    disabled={saving}
                >
                    <CreditCard size={15} aria-hidden="true" />
                    <span>{saving ? 'Recording…' : 'Record payment'}</span>
                </button>
            </div>
        </form>
    );
}

export function RecordPaymentModal({
    open,
    bill = null,
    preselectBillId = null,
    sessionKey = 0,
    onClose,
    onSuccess,
}) {
    const [saving, setSaving] = useState(false);

    const handleClose = () => {
        if (saving) return;
        onClose();
    };

    const handleSuccess = (created, selectedBill) => {
        setSaving(false);
        onSuccess(created, selectedBill);
    };

    return (
        <ModalDialog
            open={open}
            onClose={handleClose}
            title="Record payment"
            description={
                bill
                    ? `${bill.tenantName} · ${formatBillingMonth(bill.billingMonth)}`
                    : 'Record a partial or full payment against an unpaid bill.'
            }
            size={bill ? 'sm' : 'md'}
            lightDismiss={!saving}
            busy={saving}
        >
            {open && (
                <RecordPaymentForm
                    key={`${bill?.id ?? 'select'}-${preselectBillId ?? ''}-${sessionKey}`}
                    fixedBill={bill}
                    preselectBillId={preselectBillId}
                    onClose={handleClose}
                    onSuccess={handleSuccess}
                    saving={saving}
                    setSaving={setSaving}
                />
            )}
        </ModalDialog>
    );
}
