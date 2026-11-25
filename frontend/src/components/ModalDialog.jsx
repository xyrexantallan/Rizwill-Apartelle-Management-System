import { useEffect, useId, useRef } from 'react';
import { X } from 'lucide-react';
function isPointerOutsideDialog(event, dialog) {
    const rect = dialog.getBoundingClientRect();
    return (event.clientX < rect.left ||
        event.clientX > rect.right ||
        event.clientY < rect.top ||
        event.clientY > rect.bottom);
}
/**
 * Native <dialog> modal following modern-web-guidance (dialog, light-dismiss-a-dialog,
 * prevent-page-scroll-under-modal-dialog):
 * - Uses dialog.showModal() so the browser manages top-layer stacking, inert background,
 *   focus containment, Esc dismissal, and focus return to invoker.
 * - When `busy` is true (e.g., mid-submit), sets closedby="none", blocks the native
 *   `cancel` event, and disables the Close button so Esc/× never desyncs React state.
 * - Resets dialog.returnValue = '' on close so stale return values never leak.
 */
export function ModalDialog({ open, onClose, title, description, size = 'md', lightDismiss = true, busy = false, footer, children, className = '', }) {
    const dialogRef = useRef(null);
    const onCloseRef = useRef(onClose);
    const busyRef = useRef(busy);
    const titleId = useId();
    const descId = useId();
    useEffect(() => {
        onCloseRef.current = onClose;
    }, [onClose]);
    useEffect(() => {
        busyRef.current = busy;
    }, [busy]);
    useEffect(() => {
        const dialog = dialogRef.current;
        if (!dialog)
            return;
        if (open) {
            if (!dialog.open) {
                dialog.showModal();
            }
        }
        else if (dialog.open) {
            dialog.close();
        }
    }, [open]);
    useEffect(() => {
        const dialog = dialogRef.current;
        if (!dialog)
            return;
        const handleCancel = (event) => {
            if (busyRef.current) {
                event.preventDefault();
            }
        };
        const handleClose = () => {
            dialog.returnValue = '';
            if (!busyRef.current) {
                onCloseRef.current();
            }
        };
        dialog.addEventListener('cancel', handleCancel);
        dialog.addEventListener('close', handleClose);
        return () => {
            dialog.removeEventListener('cancel', handleCancel);
            dialog.removeEventListener('close', handleClose);
        };
    }, []);
    // Fallback for browsers without native <dialog closedby> (e.g. Safari)
    useEffect(() => {
        const dialog = dialogRef.current;
        if (!dialog || !lightDismiss || busy)
            return;
        if ('closedBy' in HTMLDialogElement.prototype)
            return;
        let pressedOutside = false;
        const handlePointerDown = (e) => {
            pressedOutside = isPointerOutsideDialog(e, dialog);
        };
        const handlePointerUp = (e) => {
            if (!busyRef.current && pressedOutside && isPointerOutsideDialog(e, dialog)) {
                dialog.close();
            }
            pressedOutside = false;
        };
        dialog.addEventListener('pointerdown', handlePointerDown);
        dialog.addEventListener('pointerup', handlePointerUp);
        return () => {
            dialog.removeEventListener('pointerdown', handlePointerDown);
            dialog.removeEventListener('pointerup', handlePointerUp);
        };
    }, [lightDismiss, busy]);
    const sizeClass = size === 'md' ? '' : `modal-dialog--${size}`;
    const closedByAttr = {
        closedby: busy ? 'none' : lightDismiss ? 'any' : 'closerequest',
    };
    return (<dialog ref={dialogRef} className={`modal-dialog ${sizeClass} ${className}`.trim()} aria-labelledby={titleId} aria-describedby={description ? descId : undefined} {...closedByAttr}>
      {open && (<>
          <div className="modal-header">
            <div>
              <h1 id={titleId} className="modal-title">
                {title}
              </h1>
              {description && (<p id={descId} className="modal-description">
                  {description}
                </p>)}
            </div>
            <button type="button" className="btn btn-sm btn-ghost btn-icon modal-close-btn" onClick={() => !busy && dialogRef.current?.close()} disabled={busy} aria-label="Close dialog">
              <X size={20} aria-hidden="true"/>
            </button>
          </div>

          <div className="modal-body">{children}</div>

          {footer && <div className="modal-footer">{footer}</div>}
        </>)}
    </dialog>);
}
