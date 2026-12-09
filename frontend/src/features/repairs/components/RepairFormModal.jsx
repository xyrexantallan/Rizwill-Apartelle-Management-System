import { useRef, useState } from 'react';
import { ApiError, apiPost, apiPut } from '../../../shared/api/client';
import { AlertBanner, FormField, ModalDialog } from '../../../shared/components';
import { formatPeso, getTodayPhIso } from '../../../shared/utils/format';
import {
    REPAIR_CATEGORIES,
    REPAIR_CATEGORY_LABELS,
    REPAIR_PRIORITIES,
    REPAIR_PRIORITY_LABELS,
    ROOM_STATUS_LABELS,
} from '../utils/repairHelpers';

function buildInitialForm(mode, repair) {
    if (mode === 'edit' && repair) {
        return {
            roomId: String(repair.roomId),
            category: repair.category,
            priority: repair.priority,
            estimatedCost: String(repair.estimatedCost),
            reportedDate: repair.reportedDate,
            description: repair.description,
        };
    }
    return {
        roomId: '',
        category: 'PLUMBING',
        priority: 'MEDIUM',
        estimatedCost: '',
        reportedDate: getTodayPhIso(),
        description: '',
    };
}

function validateRepairForm(form, todayIso) {
    const errors = {};
    if (!form.roomId) {
        errors.roomId = 'Select a room.';
    }
    const trimmedCost = form.estimatedCost.trim();
    const cost = Number(trimmedCost);
    if (!trimmedCost || !Number.isFinite(cost) || cost <= 0) {
        errors.estimatedCost = 'Estimated cost must be greater than ₱0.00.';
    } else if (cost > 1000000) {
        errors.estimatedCost = 'Estimated cost cannot exceed ₱1,000,000.00.';
    }
    if (!form.reportedDate) {
        errors.reportedDate = 'Reported date is required.';
    } else if (form.reportedDate < '2015-01-01') {
        errors.reportedDate = 'Reported date cannot be earlier than 2015-01-01.';
    } else if (form.reportedDate > todayIso) {
        errors.reportedDate = 'Reported date cannot be in the future.';
    }
    const trimmedDesc = form.description.trim();
    if (!trimmedDesc) {
        errors.description = 'Description is required.';
    } else if (trimmedDesc.length > 2000) {
        errors.description = 'Description must be at most 2000 characters.';
    } else if (trimmedDesc.length < 5 || !/\p{L}/u.test(trimmedDesc)) {
        errors.description = 'Description must be at least 5 characters and describe the issue.';
    }
    return errors;
}

function RepairFormContent({
    mode,
    repair,
    rooms,
    autoApproveLimit,
    onClose,
    onSaved,
    saving,
    setSaving,
}) {
    const todayIso = getTodayPhIso();
    const [form, setForm] = useState(() => buildInitialForm(mode, repair));
    const [errors, setErrors] = useState({});
    const savingRef = useRef(false);
    const roomSelectRef = useRef(null);
    const costInputRef = useRef(null);
    const reportedDateRef = useRef(null);
    const descRef = useRef(null);

    const parsedEstimate = Number(form.estimatedCost.trim());
    const hasValidEstimate =
        form.estimatedCost.trim() !== '' && Number.isFinite(parsedEstimate) && parsedEstimate > 0;
    const willAutoApprove = hasValidEstimate && parsedEstimate <= autoApproveLimit;

    const updateField = (key, value) => {
        const next = { ...form, [key]: value };
        setForm(next);
        const checked = validateRepairForm(next, todayIso);
        setErrors((prev) => {
            const updated = { ...prev, form: undefined };
            if (key === 'roomId') updated.roomId = value ? undefined : checked.roomId;
            else if (key === 'estimatedCost')
                updated.estimatedCost = String(value).trim() ? checked.estimatedCost : undefined;
            else if (key === 'reportedDate')
                updated.reportedDate = value ? checked.reportedDate : undefined;
            else if (key === 'description')
                updated.description = String(value).trim() ? checked.description : undefined;
            return updated;
        });
    };

    const handleSubmit = async (event) => {
        event.preventDefault();
        if (savingRef.current) return;
        const nextErrors = validateRepairForm(form, todayIso);
        setErrors(nextErrors);
        if (nextErrors.roomId) {
            roomSelectRef.current?.focus();
            return;
        }
        if (nextErrors.estimatedCost) {
            costInputRef.current?.focus();
            return;
        }
        if (nextErrors.reportedDate) {
            reportedDateRef.current?.focus();
            return;
        }
        if (nextErrors.description) {
            descRef.current?.focus();
            return;
        }

        const payload = {
            roomId: Number(form.roomId),
            category: form.category,
            priority: form.priority,
            estimatedCost: Number(form.estimatedCost),
            reportedDate: form.reportedDate,
            description: form.description.trim(),
        };

        savingRef.current = true;
        setSaving(true);
        try {
            const saved =
                mode === 'edit' && repair
                    ? await apiPut(`/repairs/${repair.id}`, payload)
                    : await apiPost('/repairs', payload);
            onSaved(saved, mode);
        } catch (err) {
            if (err instanceof ApiError) {
                setErrors((prev) => ({
                    ...prev,
                    roomId: err.fieldErrors?.roomId ?? prev.roomId,
                    category: err.fieldErrors?.category ?? prev.category,
                    priority: err.fieldErrors?.priority ?? prev.priority,
                    estimatedCost: err.fieldErrors?.estimatedCost ?? prev.estimatedCost,
                    reportedDate: err.fieldErrors?.reportedDate ?? prev.reportedDate,
                    description: err.fieldErrors?.description ?? prev.description,
                    form: err.message,
                }));
            } else {
                setErrors((prev) => ({
                    ...prev,
                    form: 'Unable to save repair request right now.',
                }));
            }
        } finally {
            savingRef.current = false;
            setSaving(false);
        }
    };

    return (
        <form onSubmit={handleSubmit} noValidate>
            {errors.form && (
                <div style={{ marginBlockEnd: 'var(--space-3)' }}>
                    <AlertBanner variant="error" title="Request not saved" message={errors.form} />
                </div>
            )}

            <div className="form-grid">
                <FormField id="repair-form-room" label="Room" required error={errors.roomId}>
                    <select
                        id="repair-form-room"
                        ref={roomSelectRef}
                        className="form-select"
                        value={form.roomId}
                        onChange={(e) => updateField('roomId', e.target.value)}
                        disabled={saving}
                        required
                        aria-invalid={Boolean(errors.roomId)}
                    >
                        <option value="" disabled>
                            Select a room
                        </option>
                        {rooms.map((rm) => (
                            <option key={rm.id} value={String(rm.id)}>
                                Room {rm.roomNumber} — {ROOM_STATUS_LABELS[rm.status]}
                            </option>
                        ))}
                    </select>
                </FormField>

                <FormField id="repair-form-category" label="Category" required error={errors.category}>
                    <select
                        id="repair-form-category"
                        className="form-select"
                        value={form.category}
                        onChange={(e) => updateField('category', e.target.value)}
                        disabled={saving}
                        required
                    >
                        {REPAIR_CATEGORIES.map((cat) => (
                            <option key={cat} value={cat}>
                                {REPAIR_CATEGORY_LABELS[cat]}
                            </option>
                        ))}
                    </select>
                </FormField>
            </div>

            <div className="form-grid" style={{ marginBlockStart: 'var(--space-3)' }}>
                <FormField id="repair-form-priority" label="Priority" required error={errors.priority}>
                    <select
                        id="repair-form-priority"
                        className="form-select"
                        value={form.priority}
                        onChange={(e) => updateField('priority', e.target.value)}
                        disabled={saving}
                        required
                    >
                        {REPAIR_PRIORITIES.map((p) => (
                            <option key={p} value={p}>
                                {REPAIR_PRIORITY_LABELS[p]}
                            </option>
                        ))}
                    </select>
                </FormField>

                <FormField
                    id="repair-form-reported-date"
                    label="Reported date"
                    required
                    hint="Today or earlier"
                    error={errors.reportedDate}
                >
                    <input
                        id="repair-form-reported-date"
                        ref={reportedDateRef}
                        type="date"
                        className="form-input tabular-nums"
                        value={form.reportedDate}
                        min="2015-01-01"
                        max={todayIso}
                        onChange={(e) => updateField('reportedDate', e.target.value)}
                        disabled={saving}
                        required
                        aria-invalid={Boolean(errors.reportedDate)}
                    />
                </FormField>
            </div>

            <div style={{ marginBlockStart: 'var(--space-3)' }}>
                <FormField
                    id="repair-form-estimate"
                    label="Estimated cost (₱)"
                    required
                    hint={`Auto-approve limit: ${formatPeso(autoApproveLimit)}`}
                    error={errors.estimatedCost}
                >
                    <input
                        id="repair-form-estimate"
                        ref={costInputRef}
                        type="number"
                        inputMode="decimal"
                        step="0.01"
                        min="0.01"
                        max="1000000"
                        className="form-input tabular-nums"
                        value={form.estimatedCost}
                        onChange={(e) => updateField('estimatedCost', e.target.value)}
                        placeholder="0.00"
                        disabled={saving}
                        required
                        aria-invalid={Boolean(errors.estimatedCost)}
                    />
                </FormField>
            </div>

            {hasValidEstimate && (
                <div style={{ marginBlockEnd: 'var(--space-3)' }}>
                    <AlertBanner
                        variant={willAutoApprove ? 'info' : 'warning'}
                        message={
                            willAutoApprove
                                ? `Within ${formatPeso(autoApproveLimit)} — auto-approved.`
                                : `Exceeds ${formatPeso(autoApproveLimit)} — requires Landlord approval.`
                        }
                    />
                </div>
            )}

            <FormField
                id="repair-form-description"
                label="Issue description"
                required
                hint="Issue and parts/work needed"
                error={errors.description}
            >
                <textarea
                    id="repair-form-description"
                    ref={descRef}
                    className="form-textarea"
                    value={form.description}
                    onChange={(e) => updateField('description', e.target.value)}
                    maxLength={2000}
                    placeholder="e.g. Leaking sink trap under the bathroom basin"
                    disabled={saving}
                    required
                    aria-invalid={Boolean(errors.description)}
                />
            </FormField>

            <div className="button-row button-row--end" style={{ marginBlockStart: 'var(--space-4)' }}>
                <button type="button" className="btn btn-secondary" onClick={onClose} disabled={saving}>
                    Cancel
                </button>
                <button type="submit" className="btn btn-primary" disabled={saving}>
                    {saving ? 'Saving…' : mode === 'edit' ? 'Save changes' : 'Submit request'}
                </button>
            </div>
        </form>
    );
}

export function RepairFormModal({
    mode,
    repair,
    rooms,
    autoApproveLimit,
    onClose,
    onSaved,
}) {
    const [saving, setSaving] = useState(false);

    return (
        <ModalDialog
            open={mode !== null}
            onClose={() => {
                if (!saving) onClose();
            }}
            title={mode === 'edit' ? 'Edit repair request' : 'New repair request'}
            description={
                mode === 'edit'
                    ? 'Changes re-check the auto-approval limit.'
                    : 'Vacant and unavailable rooms can also be logged for repairs.'
            }
            size="md"
            lightDismiss={false}
            busy={saving}
        >
            {mode !== null && (
                <RepairFormContent
                    key={`${mode}-${repair?.id ?? 'new'}`}
                    mode={mode}
                    repair={repair}
                    rooms={rooms}
                    autoApproveLimit={autoApproveLimit}
                    onClose={onClose}
                    onSaved={onSaved}
                    saving={saving}
                    setSaving={setSaving}
                />
            )}
        </ModalDialog>
    );
}
