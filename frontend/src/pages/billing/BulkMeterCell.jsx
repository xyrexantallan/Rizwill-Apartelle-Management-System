import { PesoAmount } from '../../components';

export function BulkMeterCell({
    eligible,
    mode,
    unit,
    tenantName,
    labelPrefix,
    fixedValue,
    prevValue,
    currValue,
    cellCalc,
    disabled,
    onChangeFixed,
    onChangePrev,
    onChangeCurr,
}) {
    if (!eligible) {
        return <span className="text-muted">—</span>;
    }

    if (mode === 'fixed') {
        return (
            <input
                type="number"
                inputMode="decimal"
                step="0.01"
                min="0"
                className="bulk-bill-input"
                aria-label={`${labelPrefix} for ${tenantName}`}
                value={fixedValue}
                onChange={(e) => onChangeFixed(e.target.value)}
                disabled={disabled}
            />
        );
    }

    const lowerLabel = labelPrefix.toLowerCase();

    return (
        <div className="bulk-meter-cell">
            <div className="bulk-meter-inputs">
                <div className="bulk-meter-pair">
                    <span className="bulk-meter-pair-label">Prev</span>
                    <input
                        type="number"
                        inputMode="decimal"
                        step="0.01"
                        min="0"
                        className="bulk-bill-input bulk-meter-input"
                        placeholder="0.00"
                        aria-label={`Previous ${lowerLabel} reading for ${tenantName}`}
                        value={prevValue}
                        onChange={(e) => onChangePrev(e.target.value)}
                        disabled={disabled}
                    />
                </div>
                <div className="bulk-meter-pair">
                    <span className="bulk-meter-pair-label">Curr</span>
                    <input
                        type="number"
                        inputMode="decimal"
                        step="0.01"
                        min="0"
                        className="bulk-bill-input bulk-meter-input"
                        placeholder="Curr"
                        aria-label={`Current ${lowerLabel} reading for ${tenantName}`}
                        value={currValue}
                        onChange={(e) => onChangeCurr(e.target.value)}
                        disabled={disabled}
                    />
                </div>
            </div>
            {!cellCalc.valid ? (
                <span className="bulk-meter-calc bulk-meter-calc--error">{cellCalc.error}</span>
            ) : cellCalc.hasMeter ? (
                <span className="bulk-meter-calc">
                    {cellCalc.consumption.toFixed(2)} {unit} ·{' '}
                    <strong>
                        <PesoAmount amount={cellCalc.amount} />
                    </strong>
                </span>
            ) : (
                <span className="bulk-meter-calc">₱0.00</span>
            )}
        </div>
    );
}
