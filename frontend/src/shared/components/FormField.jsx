import { AlertCircle } from 'lucide-react';

export function FormField({ id, label, required = false, hint, error, className = '', children }) {
    const hintId = hint ? `${id}-hint` : undefined;
    const errorId = error ? `${id}-error` : undefined;

    return (
        <div className={`form-field ${className}`.trim()}>
            <div className="form-field-head">
                <label className="form-label" htmlFor={id}>
                    <span>{label}</span>
                    {required && (
                        <span className="form-required-mark" aria-hidden="true">
                            *
                        </span>
                    )}
                </label>

                {hint && (
                    <span id={hintId} className="form-hint">
                        {hint}
                    </span>
                )}
            </div>

            <div className="form-field-control">{children}</div>

            {error && (
                <div id={errorId} className="form-error">
                    <AlertCircle size={15} strokeWidth={2} aria-hidden="true" />
                    <span>{error}</span>
                </div>
            )}
        </div>
    );
}
