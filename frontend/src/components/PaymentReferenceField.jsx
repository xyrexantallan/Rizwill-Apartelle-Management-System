import { useEffect, useMemo, useRef, useState } from 'react';
import { CheckCircle2, Loader2 } from 'lucide-react';
import { apiGet, buildQueryString } from '../api/client';
import { FormField } from './FormField';
import { validatePaymentReference } from '../pages/billingHelpers';

/**
 * Payment reference number input with client-side PH GCash/Bank Transfer format
 * checks plus debounced live server duplicate verification via GET /api/payments/check-reference.
 * Follows modern-web-guidance (validate-input-after-interaction): defers format errors
 * until blur or submit, while immediately flagging duplicate references found in the ledger.
 */
export function PaymentReferenceField({
    id,
    method,
    value,
    onChange,
    onBlur,
    excludePaymentId = null,
    disabled = false,
    error,
    touched = false,
    submitted = false,
    onVerificationChange,
}) {
    const [serverCheck, setServerCheck] = useState(null);
    const reqIdRef = useRef(0);
    const compactValue = (value ?? '').replace(/\s+/g, '');

    const clientResult = useMemo(
        () => validatePaymentReference(method, compactValue),
        [method, compactValue]
    );

    const requestKey = useMemo(() => {
        if (method === 'CASH' || !clientResult.valid || !compactValue) {
            return '';
        }
        return `${method}|${excludePaymentId ?? ''}|${compactValue}`;
    }, [method, clientResult.valid, compactValue, excludePaymentId]);

    useEffect(() => {
        if (!requestKey) {
            return undefined;
        }

        const currentReqId = ++reqIdRef.current;
        const timer = window.setTimeout(() => {
            setServerCheck({ key: requestKey, status: 'checking', duplicate: false, message: '' });
            const qs = buildQueryString({
                method,
                referenceNumber: compactValue,
                excludePaymentId: excludePaymentId ?? undefined,
            });
            apiGet(`/payments/check-reference${qs}`)
                .then((res) => {
                    if (reqIdRef.current !== currentReqId) return;
                    if (res.duplicate) {
                        setServerCheck({
                            key: requestKey,
                            status: 'duplicate',
                            duplicate: true,
                            message: res.message || 'Reference number has already been used.',
                        });
                    } else if (!res.valid) {
                        setServerCheck({
                            key: requestKey,
                            status: 'invalid',
                            duplicate: false,
                            message: res.message || 'Invalid reference number.',
                        });
                    } else {
                        setServerCheck({
                            key: requestKey,
                            status: 'valid',
                            duplicate: false,
                            message: 'Verified — format valid and unused',
                        });
                    }
                })
                .catch(() => {
                    if (reqIdRef.current !== currentReqId) return;
                    setServerCheck({ key: requestKey, status: 'idle', duplicate: false, message: '' });
                });
        }, 350);

        return () => {
            window.clearTimeout(timer);
        };
    }, [requestKey, method, compactValue, excludePaymentId]);

    const activeServer =
        requestKey && serverCheck && serverCheck.key === requestKey ? serverCheck : null;

    const verificationState = useMemo(() => {
        if (!requestKey) {
            return { checking: false, duplicate: false, valid: clientResult.valid, message: '' };
        }
        if (!activeServer) {
            // Debounce window in progress
            return { checking: true, duplicate: false, valid: false, message: '' };
        }
        return {
            checking: activeServer.status === 'checking',
            duplicate: activeServer.duplicate,
            valid: activeServer.status === 'valid',
            message: activeServer.message,
        };
    }, [requestKey, activeServer, clientResult.valid]);

    useEffect(() => {
        if (onVerificationChange) {
            onVerificationChange(verificationState);
        }
    }, [verificationState, onVerificationChange]);

    const serverError =
        activeServer && (activeServer.status === 'duplicate' || activeServer.status === 'invalid')
            ? activeServer.message
            : undefined;

    // Show server duplicate/invalid immediately; defer client format errors until interaction/submit
    const displayError = error || serverError || (submitted || touched ? clientResult.error : undefined);

    const hintText =
        method === 'GCASH'
            ? '9–35 chars (no spaces). GCash Ref. No. or InstaPay/PESONet Trace No.'
            : '9–35 chars (no spaces). Bank Ref. No. or InstaPay/PESONet Trace No.';

    const placeholderText =
        method === 'GCASH'
            ? 'e.g. 6028871884223'
            : 'e.g. BPI2026441098';

    return (
        <FormField
            id={id}
            label="Reference number"
            required
            hint={hintText}
            error={displayError}
        >
            {(fieldProps) => (
                <>
                    <input
                        {...fieldProps}
                        type="text"
                        inputMode="text"
                        autoCorrect="off"
                        autoCapitalize="characters"
                        spellCheck={false}
                        className="form-input tabular-nums"
                        placeholder={placeholderText}
                        value={compactValue}
                        onChange={(e) => onChange(e.target.value.replace(/\s+/g, ''))}
                        onBlur={onBlur}
                        maxLength={120}
                        disabled={disabled}
                        required
                    />
                    {!displayError && requestKey && activeServer?.status === 'checking' && (
                        <div className="ref-check-status ref-check-status--checking">
                            <Loader2 size={14} aria-hidden="true" />
                            <span>Checking reference number…</span>
                        </div>
                    )}
                    {!displayError && requestKey && activeServer?.status === 'valid' && (
                        <div className="ref-check-status ref-check-status--valid">
                            <CheckCircle2 size={14} aria-hidden="true" />
                            <span>{activeServer.message}</span>
                        </div>
                    )}
                </>
            )}
        </FormField>
    );
}
