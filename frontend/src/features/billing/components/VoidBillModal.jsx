import { useRef, useState } from 'react';
import { apiPost } from '../../../shared/api/client';
import { AlertBanner, FormField, KeyTag, ModalDialog, PesoAmount } from '../../../shared/components';
import { extractApiErrorMessage, formatBillingMonth, safeRoomStatus } from '../utils/billingHelpers';

function VoidBillForm({ bill, onClose, onVoided, voiding, setVoiding }) {
    const [reason, setReason] = useState('');
    const [touched, setTouched] = useState(false);
    const [submitted, setSubmitted] = useState(false);
    const [serverError, setServerError] = useState(null);
    const voidingRef = useRef(false);

    const hasPaidPayments = Number(bill.paidAmount) > 0;
    const reasonError =
        (submitted || touched) && !reason.trim() ? 'Void reason is required.' : undefined;

    const handleSubmit = async (e) => {
        e.preventDefault();
        if (voidingRef.current) return;
        setSubmitted(true);
        setServerError(null);
        if (!reason.trim()) return;

        voidingRef.current = true;
        setVoiding(true);
        try {
            const voided = await apiPost(`/bills/${bill.id}/void`, { reason: reason.trim() });
            onVoided(voided);
        } catch (err) {
            setServerError(extractApiErrorMessage(err, 'Could not void bill.'));
        } finally {
            voidingRef.current = false;
            setVoiding(false);
        }
    };

    return (
        <form onSubmit={handleSubmit} noValidate>
            {serverError && (
                <div style={{ marginBlockEnd: 'var(--space-3)' }}>
                    <AlertBanner variant="error" title="Cannot void bill" message={serverError} />
                </div>
            )}

            <div className="audit-meta-grid">
                <div className="audit-meta-item">
                    <span className="audit-meta-label">Room</span>
                    <span className="audit-meta-value">
                        {bill.roomNumber ? (
                            <KeyTag
                                roomNumber={bill.roomNumber}
                                status={safeRoomStatus(bill.roomStatus)}
                                size="sm"
                            />
                        ) : (
                            '—'
                        )}
                    </span>
                </div>
                <div className="audit-meta-item">
                    <span className="audit-meta-label">Bill total</span>
                    <span className="audit-meta-value">
                        <PesoAmount amount={bill.totalAmount} />
                    </span>
                </div>
                <div className="audit-meta-item">
                    <span className="audit-meta-label">Already paid</span>
                    <span className="audit-meta-value">
                        <strong>
                            <PesoAmount amount={bill.paidAmount} />
                        </strong>
                    </span>
                </div>
            </div>

            {hasPaidPayments && (
                <div style={{ marginBlockEnd: 'var(--space-3)' }}>
                    <AlertBanner
                        variant="warning"
                        title="Payments already recorded"
                        message="This bill has payments on record. Existing payments remain in the payment log marked 'On voided bill'."
                    />
                </div>
            )}

            <FormField id="void-bill-reason" label="Reason for voiding" required error={reasonError}>
                <textarea
                    id="void-bill-reason"
                    className="form-textarea"
                    placeholder="e.g., Duplicate bill created in error"
                    value={reason}
                    onChange={(e) => {
                        setReason(e.target.value);
                        setTouched(true);
                    }}
                    disabled={voiding}
                    required
                    aria-invalid={Boolean(reasonError)}
                />
            </FormField>

            <div className="button-row button-row--end" style={{ marginBlockStart: 'var(--space-4)' }}>
                <button
                    type="button"
                    className="btn btn-secondary"
                    onClick={onClose}
                    disabled={voiding}
                    autoFocus
                >
                    Cancel
                </button>
                <button type="submit" className="btn btn-danger" disabled={voiding}>
                    {voiding ? 'Voiding…' : 'Void bill'}
                </button>
            </div>
        </form>
    );
}

export function VoidBillModal({ bill, onClose, onVoided }) {
    const [voiding, setVoiding] = useState(false);

    return (
        <ModalDialog
            open={bill !== null}
            onClose={() => {
                if (!voiding) onClose();
            }}
            title="Void bill"
            description={
                bill ? `${bill.tenantName} · ${formatBillingMonth(bill.billingMonth)}` : undefined
            }
            size="sm"
            lightDismiss={false}
            busy={voiding}
        >
            {bill && (
                <VoidBillForm
                    key={bill.id}
                    bill={bill}
                    onClose={onClose}
                    onVoided={onVoided}
                    voiding={voiding}
                    setVoiding={setVoiding}
                />
            )}
        </ModalDialog>
    );
}
