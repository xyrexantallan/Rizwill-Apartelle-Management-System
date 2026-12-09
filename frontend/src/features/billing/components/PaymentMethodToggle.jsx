import { formatPaymentMethod } from '../utils/billingHelpers';

const PAYMENT_METHODS = ['CASH', 'GCASH', 'BANK_TRANSFER'];

export function PaymentMethodToggle({ value, onChange, disabled = false }) {
    return (
        <fieldset className="form-field form-fieldset">
            <legend className="form-label">
                Payment method{' '}
                <span className="form-required-mark" aria-hidden="true">
                    *
                </span>
            </legend>
            <div className="payment-method-grid">
                {PAYMENT_METHODS.map((m) => {
                    const selected = value === m;
                    return (
                        <button
                            key={m}
                            type="button"
                            className={`btn ${selected ? 'btn-primary' : 'btn-secondary'}`}
                            aria-pressed={selected}
                            onClick={() => onChange(m)}
                            disabled={disabled}
                        >
                            {formatPaymentMethod(m)}
                        </button>
                    );
                })}
            </div>
        </fieldset>
    );
}
