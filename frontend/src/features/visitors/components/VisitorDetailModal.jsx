import { useRef, useState } from 'react';
import { Pencil, Trash2 } from 'lucide-react';
import { ApiError, apiPut } from '../../../shared/api/client';
import {
    AlertBanner,
    FormField,
    KeyTag,
    LoadingState,
    ModalDialog,
    RubberStamp,
    StatusChip,
} from '../../../shared/components';
import {
    formatElapsedMinutes,
    formatPhDate,
    formatPhDateTime,
    formatPhPhoneDisplay,
    validatePersonName,
} from '../../../shared/utils/format';
import {
    CATEGORY_LABELS,
    getNowPhDatetimeLocal,
    normalizeDatetimeLocalForApi,
    toDatetimeLocalValue,
} from '../utils/visitorHelpers';

function VisitorEditForm({ visitor, activeTenants, onCancel, onUpdated, saving, setSaving }) {
    const [form, setForm] = useState({
        visitorName: visitor.visitorName,
        contactNumber: visitor.contactNumber ?? '',
        purpose: visitor.purpose,
        tenantId: String(visitor.tenantId),
        idVerified: Boolean(visitor.idVerified),
        timeOut: toDatetimeLocalValue(visitor.timeOut),
    });
    const [error, setError] = useState(null);
    const savingRef = useRef(false);

    const handleSubmit = async (event) => {
        event.preventDefault();
        if (savingRef.current) return;

        const nameRes = validatePersonName(form.visitorName, {
            requireTwoParts: false,
            minLength: 2,
            label: 'Visitor name',
        });
        if (!nameRes.valid) {
            setError(nameRes.error);
            return;
        }

        const trimmedPurpose = form.purpose.trim();
        if (trimmedPurpose.length < 2 || !/\p{L}/u.test(trimmedPurpose)) {
            setError('Purpose of visit must contain valid text (at least 2 characters).');
            return;
        }
        if (visitor.status === 'ALLOWED' && !form.idVerified) {
            setError('Physical ID verification is required for allowed visitors.');
            return;
        }

        const normalizedTimeOut = normalizeDatetimeLocalForApi(form.timeOut);
        if (normalizedTimeOut) {
            const minTimeIn = visitor.timeIn ? visitor.timeIn.slice(0, 19) : '';
            if (minTimeIn && normalizedTimeOut < minTimeIn) {
                setError('Time out cannot be earlier than time in.');
                return;
            }
            if (normalizedTimeOut.slice(0, 16) > getNowPhDatetimeLocal()) {
                setError('Time out cannot be in the future.');
                return;
            }
        }

        savingRef.current = true;
        setSaving(true);
        setError(null);
        try {
            const trimmedEditPhone = form.contactNumber.trim();
            const updated = await apiPut(`/visitors/${visitor.id}`, {
                visitorName: form.visitorName.trim(),
                contactNumber: trimmedEditPhone || null,
                purpose: trimmedPurpose,
                tenantId: Number(form.tenantId),
                idVerified: form.idVerified,
                timeOut: normalizedTimeOut,
            });
            onUpdated(updated);
        } catch (err) {
            setError(
                err instanceof ApiError ? err.message : 'Unable to update visitor log right now.'
            );
        } finally {
            savingRef.current = false;
            setSaving(false);
        }
    };

    return (
        <form onSubmit={handleSubmit} noValidate>
            {error && (
                <div style={{ marginBlockEnd: 'var(--space-3)' }}>
                    <AlertBanner variant="error" title="Update denied" message={error} />
                </div>
            )}

            <FormField id="visitor-edit-name" label="Visitor name" required>
                <input
                    id="visitor-edit-name"
                    type="text"
                    className="form-input"
                    value={form.visitorName}
                    onChange={(e) => setForm((p) => ({ ...p, visitorName: e.target.value }))}
                    required
                    disabled={saving}
                />
            </FormField>

            <FormField
                id="visitor-edit-phone"
                label="Contact number (optional)"
                hint="Optional — PH mobile (09XX or +639XX)"
            >
                <input
                    id="visitor-edit-phone"
                    type="tel"
                    className="form-input tabular-nums"
                    value={form.contactNumber}
                    onChange={(e) => setForm((p) => ({ ...p, contactNumber: e.target.value }))}
                    disabled={saving}
                />
            </FormField>

            <FormField id="visitor-edit-tenant" label="Tenant visited" required>
                <select
                    id="visitor-edit-tenant"
                    className="form-select"
                    value={form.tenantId}
                    onChange={(e) => setForm((p) => ({ ...p, tenantId: e.target.value }))}
                    required
                    disabled={saving}
                >
                    {visitor.tenantId != null &&
                        !activeTenants.some((t) => String(t.id) === String(visitor.tenantId)) && (
                            <option value={String(visitor.tenantId)}>
                                {visitor.tenantName ?? `Tenant #${visitor.tenantId}`} (Moved out —
                                current record)
                            </option>
                        )}
                    {activeTenants.map((t) => (
                        <option key={t.id} value={String(t.id)}>
                            {t.fullName}
                            {t.roomNumber ? ` — Room ${t.roomNumber}` : ''}
                        </option>
                    ))}
                </select>
            </FormField>

            <FormField id="visitor-edit-purpose" label="Purpose" required>
                <input
                    id="visitor-edit-purpose"
                    type="text"
                    className="form-input"
                    value={form.purpose}
                    onChange={(e) => setForm((p) => ({ ...p, purpose: e.target.value }))}
                    required
                    disabled={saving}
                />
            </FormField>

            {visitor.status === 'ALLOWED' && (
                <FormField
                    id="visitor-edit-timeout"
                    label="Time out (optional)"
                    hint={`Between ${formatPhDate(visitor.timeIn)} and now`}
                >
                    <input
                        id="visitor-edit-timeout"
                        type="datetime-local"
                        min={toDatetimeLocalValue(visitor.timeIn)}
                        max={getNowPhDatetimeLocal()}
                        className="form-input tabular-nums"
                        value={form.timeOut}
                        onChange={(e) => setForm((p) => ({ ...p, timeOut: e.target.value }))}
                        disabled={saving}
                    />
                </FormField>
            )}

            <div className="visitor-checkin-extras">
                <label className="checkbox-field" htmlFor="visitor-edit-id-verified">
                    <input
                        id="visitor-edit-id-verified"
                        type="checkbox"
                        checked={form.idVerified}
                        onChange={(e) => setForm((p) => ({ ...p, idVerified: e.target.checked }))}
                        disabled={saving || visitor.status === 'ALLOWED'}
                    />
                    <span>Valid physical ID visually checked</span>
                </label>
            </div>

            <div className="button-row button-row--end" style={{ marginBlockStart: 'var(--space-4)' }}>
                <button type="button" className="btn btn-secondary" onClick={onCancel} disabled={saving}>
                    Cancel
                </button>
                <button type="submit" className="btn btn-primary" disabled={saving}>
                    {saving ? 'Saving…' : 'Save changes'}
                </button>
            </div>
        </form>
    );
}

export function VisitorDetailModal({
    visitor,
    loading,
    error,
    activeTenants,
    isLandlord,
    onClose,
    onUpdated,
    onDelete,
}) {
    const [editing, setEditing] = useState(false);
    const [saving, setSaving] = useState(false);

    const handleClose = () => {
        if (saving) return;
        setEditing(false);
        onClose();
    };

    return (
        <ModalDialog
            open={Boolean(visitor) || loading || Boolean(error)}
            onClose={handleClose}
            title={visitor ? visitor.visitorName : 'Visitor details'}
            size="md"
            busy={saving}
            footer={
                visitor && !editing ? (
                    <div className="button-row button-row--end" style={{ width: '100%' }}>
                        <button
                            type="button"
                            className="btn btn-secondary"
                            onClick={() => setEditing(true)}
                        >
                            <Pencil size={15} aria-hidden="true" />
                            <span>Edit</span>
                        </button>
                        {isLandlord && visitor.status !== 'DENIED' && (
                            <button
                                type="button"
                                className="btn btn-danger-outline"
                                onClick={() => onDelete(visitor)}
                            >
                                <Trash2 size={15} aria-hidden="true" />
                                <span>Delete</span>
                            </button>
                        )}
                    </div>
                ) : undefined
            }
        >
            {loading ? (
                <LoadingState label="Loading visitor record" />
            ) : error ? (
                <AlertBanner variant="error" message={error} />
            ) : visitor && editing ? (
                <VisitorEditForm
                    key={visitor.id}
                    visitor={visitor}
                    activeTenants={activeTenants}
                    onCancel={() => setEditing(false)}
                    onUpdated={(updated) => {
                        setEditing(false);
                        onUpdated(updated);
                    }}
                    saving={saving}
                    setSaving={setSaving}
                />
            ) : visitor ? (
                <>
                    <div
                        style={{
                            display: 'flex',
                            flexWrap: 'wrap',
                            alignItems: 'center',
                            justifyContent: 'space-between',
                            gap: 'var(--space-3)',
                            marginBlockEnd: 'var(--space-3)',
                        }}
                    >
                        <div style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: '8px' }}>
                            {visitor.roomNumber && (
                                <KeyTag
                                    roomNumber={visitor.roomNumber}
                                    status={visitor.status === 'DENIED' ? 'UNAVAILABLE' : 'OCCUPIED'}
                                    size="md"
                                />
                            )}
                            <StatusChip status={visitor.status} size="md" />
                        </div>
                        {visitor.status === 'DENIED' && <RubberStamp variant="DENIED" size="sm" />}
                    </div>

                    <div className="audit-meta-grid">
                        <div className="audit-meta-item">
                            <span className="audit-meta-label">Contact number</span>
                            <span className="audit-meta-value tabular-nums">
                                {visitor.contactNumber
                                    ? formatPhPhoneDisplay(visitor.contactNumber)
                                    : 'Not provided'}
                            </span>
                        </div>
                        <div className="audit-meta-item">
                            <span className="audit-meta-label">Visiting tenant</span>
                            <span className="audit-meta-value">{visitor.tenantName}</span>
                        </div>
                        <div className="audit-meta-item">
                            <span className="audit-meta-label">Purpose</span>
                            <span className="audit-meta-value">{visitor.purpose}</span>
                        </div>
                        <div className="audit-meta-item">
                            <span className="audit-meta-label">ID verification</span>
                            <span className="audit-meta-value">
                                {visitor.idVerified ? 'Physical ID checked' : 'ID not checked'}
                            </span>
                        </div>
                        <div className="audit-meta-item">
                            <span className="audit-meta-label">Time in</span>
                            <span className="audit-meta-value tabular-nums">
                                {formatPhDateTime(visitor.timeIn)}
                            </span>
                        </div>
                        <div className="audit-meta-item">
                            <span className="audit-meta-label">Time out</span>
                            <span className="audit-meta-value tabular-nums">
                                {visitor.status === 'DENIED'
                                    ? 'Entry denied'
                                    : visitor.timeOut
                                      ? formatPhDateTime(visitor.timeOut)
                                      : formatElapsedMinutes(visitor.elapsedMinutes)}
                            </span>
                        </div>
                        {visitor.recordedByName && (
                            <div className="audit-meta-item">
                                <span className="audit-meta-label">Recorded by</span>
                                <span className="audit-meta-value">{visitor.recordedByName}</span>
                            </div>
                        )}
                    </div>

                    {visitor.denialReason && (
                        <div style={{ marginBlockEnd: 'var(--space-3)' }}>
                            <AlertBanner
                                variant="error"
                                title="Entry denied"
                                message={visitor.denialReason}
                            />
                        </div>
                    )}

                    {visitor.matchedBlocklistName && (
                        <div className="matched-entry-box">
                            <div>
                                <div className="audit-meta-label">Matched blocklist entry</div>
                                <strong>{visitor.matchedBlocklistName}</strong>
                            </div>
                            {visitor.matchedBlocklistCategory && (
                                <div>
                                    <div className="audit-meta-label">Category</div>
                                    <strong>{CATEGORY_LABELS[visitor.matchedBlocklistCategory]}</strong>
                                </div>
                            )}
                            {visitor.matchedBlocklistReason && (
                                <div style={{ gridColumn: '1 / -1' }}>
                                    <div className="audit-meta-label">Blocklist reason</div>
                                    <div>{visitor.matchedBlocklistReason}</div>
                                </div>
                            )}
                        </div>
                    )}
                </>
            ) : null}
        </ModalDialog>
    );
}
