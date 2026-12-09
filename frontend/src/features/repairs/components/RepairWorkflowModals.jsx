import { useRef, useState } from 'react';
import { ApiError, apiPost } from '../../../shared/api/client';
import { AlertBanner, FormField, KeyTag, ModalDialog, PesoAmount } from '../../../shared/components';
import { formatPeso, formatPhDate, formatPhPhoneDisplay, getTodayPhIso, validatePhPhone } from '../../../shared/utils/format';
import { computeCostVariance, formatVarianceText, getRoomStatusSafe } from '../utils/repairHelpers';

function validateDispatchForm(form) {
    const errors = {};
    const trimmedName = form.repairerName.trim();
    if (!trimmedName) {
        errors.repairerName = 'Repairer name is required.';
    } else if (trimmedName.length < 2 || !/\p{L}/u.test(trimmedName)) {
        errors.repairerName = 'Repairer name must be at least 2 characters and contain letters.';
    } else if (trimmedName.length > 150) {
        errors.repairerName = 'Repairer name must be at most 150 characters.';
    }
    const phoneResult = validatePhPhone(form.repairerContact, true);
    if (!phoneResult.valid) {
        errors.repairerContact = phoneResult.error;
    }
    return errors;
}

function validateCompleteForm(form, reportedDate, todayIso) {
    const errors = {};
    const trimmedCost = form.actualCost.trim();
    const cost = Number(trimmedCost);
    if (!trimmedCost || !Number.isFinite(cost) || cost <= 0) {
        errors.actualCost = 'Actual cost must be greater than ₱0.00.';
    } else if (cost > 1000000) {
        errors.actualCost = 'Actual cost cannot exceed ₱1,000,000.00.';
    }
    if (!form.resolvedDate) {
        errors.resolvedDate = 'Resolved date is required.';
    } else if (form.resolvedDate < reportedDate) {
        errors.resolvedDate = `Resolved date cannot be earlier than ${formatPhDate(reportedDate)}.`;
    } else if (form.resolvedDate > todayIso) {
        errors.resolvedDate = 'Resolved date cannot be in the future.';
    }
    return errors;
}

function DispatchForm({ repair, onClose, onDispatched, dispatching, setDispatching }) {
    const [form, setForm] = useState({
        repairerName: repair.repairerName ?? '',
        repairerContact: repair.repairerContact ?? '',
    });
    const [errors, setErrors] = useState({});
    const dispatchingRef = useRef(false);

    const phoneCheck = form.repairerContact.trim()
        ? validatePhPhone(form.repairerContact, true)
        : null;

    const updateField = (key, value) => {
        const next = { ...form, [key]: value };
        setForm(next);
        const checked = validateDispatchForm(next);
        setErrors((prev) => ({
            ...prev,
            form: undefined,
            [key]: value.trim() ? checked[key] : undefined,
        }));
    };

    const handleSubmit = async (event) => {
        event.preventDefault();
        if (dispatchingRef.current) return;
        const nextErrors = validateDispatchForm(form);
        setErrors(nextErrors);
        if (nextErrors.repairerName || nextErrors.repairerContact) return;

        dispatchingRef.current = true;
        setDispatching(true);
        try {
            const updated = await apiPost(`/repairs/${repair.id}/dispatch`, {
                repairerName: form.repairerName.trim(),
                repairerContact: form.repairerContact.trim(),
            });
            onDispatched(updated);
        } catch (err) {
            if (err instanceof ApiError) {
                setErrors((prev) => ({
                    ...prev,
                    repairerName: err.fieldErrors?.repairerName ?? prev.repairerName,
                    repairerContact: err.fieldErrors?.repairerContact ?? prev.repairerContact,
                    form: err.message,
                }));
            } else {
                setErrors((prev) => ({ ...prev, form: 'Unable to dispatch repairer right now.' }));
            }
        } finally {
            dispatchingRef.current = false;
            setDispatching(false);
        }
    };

    return (
        <form onSubmit={handleSubmit} noValidate>
            {errors.form && (
                <div style={{ marginBlockEnd: 'var(--space-3)' }}>
                    <AlertBanner variant="error" title="Could not dispatch" message={errors.form} />
                </div>
            )}

            <div className="transfer-preview">
                <KeyTag
                    roomNumber={repair.roomNumber}
                    status={getRoomStatusSafe(repair.roomStatus)}
                    size="sm"
                />
                <div style={{ minWidth: 0 }}>
                    <div style={{ fontWeight: 600 }}>{repair.categoryLabel}</div>
                    <div className="text-sm text-muted">
                        Estimate: <PesoAmount amount={repair.estimatedCost} />
                    </div>
                </div>
            </div>

            <FormField
                id="dispatch-repairer-name"
                label="Repairer name"
                required
                error={errors.repairerName}
            >
                <input
                    id="dispatch-repairer-name"
                    type="text"
                    className="form-input"
                    value={form.repairerName}
                    onChange={(e) => updateField('repairerName', e.target.value)}
                    maxLength={150}
                    placeholder="e.g. Mang Rudy Plumbing"
                    disabled={dispatching}
                    required
                    aria-invalid={Boolean(errors.repairerName)}
                />
            </FormField>

            <FormField
                id="dispatch-repairer-contact"
                label="Repairer mobile number"
                required
                hint={
                    phoneCheck?.valid
                        ? `Normalized: ${formatPhPhoneDisplay(phoneCheck.normalized)}`
                        : '09XXXXXXXXX or +639XXXXXXXXX'
                }
                error={errors.repairerContact}
            >
                <input
                    id="dispatch-repairer-contact"
                    type="tel"
                    inputMode="tel"
                    className="form-input tabular-nums"
                    value={form.repairerContact}
                    onChange={(e) => updateField('repairerContact', e.target.value)}
                    placeholder="0917 555 0192"
                    disabled={dispatching}
                    required
                    aria-invalid={Boolean(errors.repairerContact)}
                />
            </FormField>

            <div className="button-row button-row--end" style={{ marginBlockStart: 'var(--space-4)' }}>
                <button
                    type="button"
                    className="btn btn-secondary"
                    onClick={onClose}
                    disabled={dispatching}
                >
                    Cancel
                </button>
                <button type="submit" className="btn btn-primary" disabled={dispatching}>
                    {dispatching ? 'Dispatching…' : 'Dispatch'}
                </button>
            </div>
        </form>
    );
}

export function DispatchRepairModal({ repair, onClose, onDispatched }) {
    const [dispatching, setDispatching] = useState(false);

    return (
        <ModalDialog
            open={repair !== null}
            onClose={() => {
                if (!dispatching) onClose();
            }}
            title="Dispatch repairer"
            description={
                repair
                    ? `Assign a technician for Room ${repair.roomNumber} (${repair.categoryLabel}).`
                    : undefined
            }
            size="sm"
            lightDismiss={false}
            busy={dispatching}
        >
            {repair && (
                <DispatchForm
                    key={repair.id}
                    repair={repair}
                    onClose={onClose}
                    onDispatched={onDispatched}
                    dispatching={dispatching}
                    setDispatching={setDispatching}
                />
            )}
        </ModalDialog>
    );
}

function CompleteForm({
    repair,
    isLandlord,
    caretakerOverrunPercent,
    onClose,
    onCompleted,
    completing,
    setCompleting,
}) {
    const todayIso = getTodayPhIso();
    const [form, setForm] = useState({
        actualCost: String(repair.estimatedCost),
        resolvedDate: todayIso,
        remarks: repair.remarks ?? '',
    });
    const [errors, setErrors] = useState({});
    const completingRef = useRef(false);

    const parsedActual = Number(form.actualCost.trim());
    const variance =
        form.actualCost.trim() !== '' && Number.isFinite(parsedActual) && parsedActual > 0
            ? computeCostVariance(repair.estimatedCost, parsedActual, caretakerOverrunPercent)
            : null;

    const updateField = (key, value) => {
        const next = { ...form, [key]: value };
        setForm(next);
        const checked = validateCompleteForm(next, repair.reportedDate, todayIso);
        setErrors((prev) => ({
            ...prev,
            form: undefined,
            [key]: String(value).trim() ? checked[key] : undefined,
        }));
    };

    const handleSubmit = async (event) => {
        event.preventDefault();
        if (completingRef.current) return;
        const nextErrors = validateCompleteForm(form, repair.reportedDate, todayIso);
        setErrors(nextErrors);
        if (nextErrors.actualCost || nextErrors.resolvedDate) return;
        if (!isLandlord && variance?.exceedsCaretakerCap) return;

        completingRef.current = true;
        setCompleting(true);
        try {
            const updated = await apiPost(`/repairs/${repair.id}/complete`, {
                actualCost: Number(form.actualCost),
                resolvedDate: form.resolvedDate,
                remarks: form.remarks.trim() || null,
            });
            onCompleted(updated);
        } catch (err) {
            if (err instanceof ApiError) {
                setErrors((prev) => ({
                    ...prev,
                    actualCost: err.fieldErrors?.actualCost ?? prev.actualCost,
                    resolvedDate: err.fieldErrors?.resolvedDate ?? prev.resolvedDate,
                    form: err.message,
                }));
            } else {
                setErrors((prev) => ({
                    ...prev,
                    form: 'Unable to mark this repair done right now.',
                }));
            }
        } finally {
            completingRef.current = false;
            setCompleting(false);
        }
    };

    return (
        <form onSubmit={handleSubmit} noValidate>
            {errors.form && (
                <div style={{ marginBlockEnd: 'var(--space-3)' }}>
                    <AlertBanner variant="error" title="Action denied" message={errors.form} />
                </div>
            )}

            <div className="audit-meta-grid">
                <div className="audit-meta-item">
                    <span className="audit-meta-label">Room</span>
                    <div>
                        <KeyTag
                            roomNumber={repair.roomNumber}
                            status={getRoomStatusSafe(repair.roomStatus)}
                            size="sm"
                        />
                    </div>
                </div>
                <div className="audit-meta-item">
                    <span className="audit-meta-label">Estimated cost</span>
                    <span className="audit-meta-value">
                        <PesoAmount amount={repair.estimatedCost} />
                    </span>
                </div>
                <div className="audit-meta-item">
                    <span className="audit-meta-label">Reported date</span>
                    <span className="audit-meta-value tabular-nums">
                        {formatPhDate(repair.reportedDate)}
                    </span>
                </div>
            </div>

            <div className="form-grid">
                <FormField
                    id="complete-actual-cost"
                    label="Actual cost (₱)"
                    required
                    error={errors.actualCost}
                >
                    <input
                        id="complete-actual-cost"
                        type="number"
                        inputMode="decimal"
                        step="0.01"
                        min="0.01"
                        max="1000000"
                        className="form-input tabular-nums"
                        value={form.actualCost}
                        onChange={(e) => updateField('actualCost', e.target.value)}
                        placeholder="0.00"
                        disabled={completing}
                        required
                        aria-invalid={Boolean(errors.actualCost)}
                    />
                </FormField>

                <FormField
                    id="complete-resolved-date"
                    label="Resolved date"
                    required
                    hint={`Between ${formatPhDate(repair.reportedDate)} and today.`}
                    error={errors.resolvedDate}
                >
                    <input
                        id="complete-resolved-date"
                        type="date"
                        className="form-input tabular-nums"
                        value={form.resolvedDate}
                        min={repair.reportedDate}
                        max={todayIso}
                        onChange={(e) => updateField('resolvedDate', e.target.value)}
                        disabled={completing}
                        required
                        aria-invalid={Boolean(errors.resolvedDate)}
                    />
                </FormField>
            </div>

            <div style={{ marginBlockStart: 'var(--space-3)' }}>
                <FormField
                    id="complete-remarks"
                    label="Remarks (optional)"
                    hint="Notes about the repair work or parts replaced"
                >
                    <textarea
                        id="complete-remarks"
                        className="form-textarea"
                        value={form.remarks}
                        onChange={(e) => setForm((p) => ({ ...p, remarks: e.target.value }))}
                        maxLength={1000}
                        disabled={completing}
                    />
                </FormField>
            </div>

            {variance && (
                <div style={{ marginBlockStart: 'var(--space-3)' }}>
                    <div
                        className="audit-meta-grid"
                        style={{
                            marginBlockEnd:
                                !isLandlord && variance.exceedsCaretakerCap ? 'var(--space-3)' : 0,
                        }}
                    >
                        <div className="audit-meta-item">
                            <span className="audit-meta-label">Estimated</span>
                            <span className="audit-meta-value">
                                <PesoAmount amount={repair.estimatedCost} />
                            </span>
                        </div>
                        <div className="audit-meta-item">
                            <span className="audit-meta-label">Actual</span>
                            <span className="audit-meta-value">
                                <PesoAmount amount={parsedActual} />
                            </span>
                        </div>
                        <div className="audit-meta-item">
                            <span className="audit-meta-label">Variance</span>
                            <span
                                className="audit-meta-value tabular-nums"
                                style={{
                                    fontWeight: 600,
                                    color:
                                        variance.variance > 0
                                            ? 'var(--color-stamp-red)'
                                            : variance.variance < 0
                                              ? 'var(--color-stamp-green)'
                                              : 'var(--color-ink)',
                                }}
                            >
                                {formatVarianceText(variance.variance, variance.percent)}
                            </span>
                        </div>
                    </div>

                    {!isLandlord && variance.exceedsCaretakerCap && (
                        <AlertBanner
                            variant="warning"
                            title={`Exceeds +${caretakerOverrunPercent}% Caretaker completion cap`}
                            message={`Actual cost is more than ${caretakerOverrunPercent}% above the estimate (max ${formatPeso(variance.caretakerMaxCost)} for Caretakers). Only the Landlord can complete it.`}
                        />
                    )}
                </div>
            )}

            <div className="button-row button-row--end" style={{ marginBlockStart: 'var(--space-4)' }}>
                <button
                    type="button"
                    className="btn btn-secondary"
                    onClick={onClose}
                    disabled={completing}
                >
                    Cancel
                </button>
                <button
                    type="submit"
                    className="btn btn-primary"
                    disabled={completing || (!isLandlord && Boolean(variance?.exceedsCaretakerCap))}
                >
                    {completing ? 'Completing…' : 'Mark done'}
                </button>
            </div>
        </form>
    );
}

export function CompleteRepairModal({
    repair,
    isLandlord,
    caretakerOverrunPercent,
    onClose,
    onCompleted,
}) {
    const [completing, setCompleting] = useState(false);

    return (
        <ModalDialog
            open={repair !== null}
            onClose={() => {
                if (!completing) onClose();
            }}
            title="Mark repair done"
            description={
                repair
                    ? `Record final cost and completion date for Room ${repair.roomNumber}.`
                    : undefined
            }
            size="md"
            lightDismiss={false}
            busy={completing}
        >
            {repair && (
                <CompleteForm
                    key={repair.id}
                    repair={repair}
                    isLandlord={isLandlord}
                    caretakerOverrunPercent={caretakerOverrunPercent}
                    onClose={onClose}
                    onCompleted={onCompleted}
                    completing={completing}
                    setCompleting={setCompleting}
                />
            )}
        </ModalDialog>
    );
}
