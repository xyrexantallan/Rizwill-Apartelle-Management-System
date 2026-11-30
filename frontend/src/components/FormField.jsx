import { AlertCircle } from 'lucide-react';
/**
 * Accessible form field wrapper following modern-web-guidance (forms,
 * validate-input-after-interaction, accessible-error-announcement):
 * - Visible <label htmlFor={id}> always present
 * - Format hint rendered ABOVE the control so autocomplete popovers and
 *   mobile keyboards do not obscure it
 * - Error message rendered BELOW the control ONLY when present (so hidden
 *   errors are never read via aria-describedby) with an icon + text
 * - Passes explicit aria-invalid ("true" | "false") and aria-describedby when
 *   using the render-prop form, preventing premature "invalid entry" readouts
 *   in Firefox/Safari for empty required fields.
 */
export function FormField({ id, label, required = false, hint, error, className = '', children, }) {
    const hintId = hint ? `${id}-hint` : undefined;
    const errorId = error ? `${id}-error` : undefined;
    const describedBy = [hintId, errorId].filter(Boolean).join(' ') || undefined;
    const renderProps = {
        id,
        'aria-invalid': error ? 'true' : 'false',
        'aria-describedby': describedBy,
    };
    return (<div className={`form-field ${className}`.trim()}>
      <div className="form-field-head">
        <label className="form-label" htmlFor={id}>
          <span>{label}</span>
          {required && (<span className="form-required-mark" aria-hidden="true">
              *
            </span>)}
        </label>

        {hint && (<span id={hintId} className="form-hint">
            {hint}
          </span>)}
      </div>

      <div className="form-field-control">
        {typeof children === 'function' ? children(renderProps) : children}
      </div>

      {error && (<div id={errorId} className="form-error">
          <AlertCircle size={15} strokeWidth={2} aria-hidden="true"/>
          <span>{error}</span>
        </div>)}
    </div>);
}
