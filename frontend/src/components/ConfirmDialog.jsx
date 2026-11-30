import { useId, useRef, useState } from 'react';
import { FormField } from './FormField';
import { ModalDialog } from './ModalDialog';
export function ConfirmDialog({ open, onClose, onConfirm, title, message, confirmLabel = 'Confirm', cancelLabel = 'Cancel', variant = 'primary', requireReason = false, minReasonLength = 0, reasonLabel = 'Reason', reasonPlaceholder = 'Enter the reason for this action', loading = false, }) {
    const [prevOpen, setPrevOpen] = useState(open);
    const [reason, setReason] = useState('');
    const [reasonError, setReasonError] = useState(null);
    const submittingRef = useRef(false);
    const reasonId = useId();
    if (open !== prevOpen) {
        setPrevOpen(open);
        if (!open) {
            setReason('');
            setReasonError(null);
        }
    }
    const handleClose = () => {
        if (loading || submittingRef.current)
            return;
        setReason('');
        setReasonError(null);
        onClose();
    };
    const handleSubmit = async (event) => {
        event.preventDefault();
        if (loading || submittingRef.current)
            return;
        const trimmed = reason.trim();
        if (requireReason && !trimmed) {
            setReasonError(`${reasonLabel} is required.`);
            return;
        }
        if (requireReason && minReasonLength > 0 && (trimmed.length < minReasonLength || !/\p{L}/u.test(trimmed))) {
            setReasonError(`Please enter a clear reason (at least ${minReasonLength} characters).`);
            return;
        }
        setReasonError(null);
        submittingRef.current = true;
        try {
            await onConfirm(requireReason ? trimmed : undefined);
            setReason('');
        }
        catch {
            // Callers handle error feedback; prevent unhandled promise rejection
        }
        finally {
            submittingRef.current = false;
        }
    };
    return (<ModalDialog open={open} onClose={handleClose} title={title} size="sm" lightDismiss={false} busy={loading}>
      <form onSubmit={handleSubmit} noValidate>
        <p className="prose" style={{ marginBlockEnd: requireReason ? 'var(--space-3)' : 'var(--space-4)' }}>
          {message}
        </p>

        {requireReason && (<FormField id={reasonId} label={reasonLabel} required error={reasonError}>
            {(fieldProps) => (<textarea {...fieldProps} className="form-textarea" value={reason} onChange={(e) => {
                    setReason(e.target.value);
                    if (reasonError)
                        setReasonError(null);
                }} placeholder={reasonPlaceholder} required autoFocus disabled={loading}/>)}
          </FormField>)}

        <div className="button-row button-row--end" style={{ marginBlockStart: 'var(--space-4)' }}>
          <button type="button" className="btn btn-secondary" onClick={handleClose} disabled={loading} autoFocus={variant === 'danger' && !requireReason}>
            {cancelLabel}
          </button>
          <button type="submit" className={`btn ${variant === 'danger' ? 'btn-danger' : 'btn-primary'}`} disabled={loading}>
            {loading ? 'Working…' : confirmLabel}
          </button>
        </div>
      </form>
    </ModalDialog>);
}
