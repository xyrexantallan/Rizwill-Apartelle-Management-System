import { AlertCircle } from 'lucide-react';
import { FormField, PesoAmount } from '../../components';

export function UtilityMeterSection({
    title,
    unit,
    baseId,
    amountLabel,
    amount,
    useMeter,
    prevReading,
    currReading,
    rate,
    meterCalc,
    amountError,
    meterError,
    disabled,
    onToggleMeter,
    onChangeAmount,
    onChangePrev,
    onChangeCurr,
    onChangeRate,
}) {
    return (
        <div className="utility-group-box">
            <div className="utility-group-head">
                <span className="utility-group-title">{title}</span>
                <label className="meter-toggle-label">
                    <input
                        type="checkbox"
                        checked={useMeter}
                        onChange={(e) => onToggleMeter(e.target.checked)}
                        disabled={disabled}
                    />
                    <span>Use meter readings</span>
                </label>
            </div>

            {!useMeter ? (
                <FormField id={`${baseId}-amount`} label={amountLabel} error={amountError}>
                    {(fieldProps) => (
                        <input
                            {...fieldProps}
                            type="number"
                            inputMode="decimal"
                            step="0.01"
                            min="0"
                            className="form-input tabular-nums"
                            value={amount}
                            onChange={(e) => onChangeAmount(e.target.value)}
                            disabled={disabled}
                        />
                    )}
                </FormField>
            ) : (
                <>
                    <div className="meter-grid">
                        <FormField id={`${baseId}-prev`} label={`Previous (${unit})`}>
                            {(fieldProps) => (
                                <input
                                    {...fieldProps}
                                    type="number"
                                    inputMode="decimal"
                                    step="0.01"
                                    min="0"
                                    className="form-input tabular-nums"
                                    placeholder="0.00"
                                    value={prevReading}
                                    onChange={(e) => onChangePrev(e.target.value)}
                                    disabled={disabled}
                                />
                            )}
                        </FormField>

                        <FormField id={`${baseId}-curr`} label={`Current (${unit})`}>
                            {(fieldProps) => (
                                <input
                                    {...fieldProps}
                                    type="number"
                                    inputMode="decimal"
                                    step="0.01"
                                    min="0"
                                    className="form-input tabular-nums"
                                    placeholder="0.00"
                                    value={currReading}
                                    onChange={(e) => onChangeCurr(e.target.value)}
                                    disabled={disabled}
                                />
                            )}
                        </FormField>

                        <FormField id={`${baseId}-rate`} label={`Rate (₱/${unit})`}>
                            {(fieldProps) => (
                                <input
                                    {...fieldProps}
                                    type="number"
                                    inputMode="decimal"
                                    step="0.0001"
                                    min="0"
                                    className="form-input tabular-nums"
                                    placeholder="0.00"
                                    value={rate}
                                    onChange={(e) => onChangeRate(e.target.value)}
                                    disabled={disabled}
                                />
                            )}
                        </FormField>
                    </div>

                    {meterCalc?.filled && meterCalc.valid && (
                        <div className="meter-summary-line">
                            Consumption:{' '}
                            <strong>
                                {meterCalc.consumption.toFixed(2)} {unit}
                            </strong>{' '}
                            · Computed charge:{' '}
                            <strong>
                                <PesoAmount amount={meterCalc.amount} />
                            </strong>
                        </div>
                    )}

                    {meterError && (
                        <div className="form-error">
                            <AlertCircle size={15} aria-hidden="true" />
                            <span>{meterError}</span>
                        </div>
                    )}
                </>
            )}
        </div>
    );
}
