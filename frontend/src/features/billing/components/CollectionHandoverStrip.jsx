import { useState } from 'react';
import { ChevronDown, ChevronUp } from 'lucide-react';
import { PesoAmount, ResponsiveTable } from '../../../shared/components';
import { formatPeso } from '../../../shared/utils/format';
import { formatRoleLabel } from '../utils/billingHelpers';

const PERIOD_OPTIONS = [
    { key: 'TODAY', label: 'Today' },
    { key: 'MONTH', label: 'This month' },
    { key: 'ALL', label: 'All dates' },
];

export function CollectionHandoverStrip({ period, onPeriodChange, data, loading, error }) {
    const [staffExpanded, setStaffExpanded] = useState(false);
    const byRecorder = data?.byRecorder ?? [];

    return (
        <section className="handover-strip" aria-label="Collection handover">
            <div className="handover-top">
                <div className="handover-title-group">
                    <h2 className="handover-heading">Collection handover</h2>
                    {data && !loading && (
                        <span className="text-xs text-muted tabular-nums">
                            {data.paymentCount} {data.paymentCount === 1 ? 'payment' : 'payments'}
                        </span>
                    )}
                </div>

                <div className="button-row" style={{ gap: 'var(--space-2)' }}>
                    <div className="view-toggle" role="group" aria-label="Handover period">
                        {PERIOD_OPTIONS.map((opt) => (
                            <button
                                key={opt.key}
                                type="button"
                                className="view-toggle-btn"
                                aria-pressed={period === opt.key}
                                onClick={() => onPeriodChange(opt.key)}
                            >
                                {opt.label}
                            </button>
                        ))}
                    </div>

                    <button
                        type="button"
                        className="btn btn-sm btn-secondary money-touch-target"
                        aria-expanded={staffExpanded}
                        onClick={() => setStaffExpanded((v) => !v)}
                        disabled={loading || !data}
                    >
                        <span>By staff</span>
                        {staffExpanded ? (
                            <ChevronUp size={15} aria-hidden="true" />
                        ) : (
                            <ChevronDown size={15} aria-hidden="true" />
                        )}
                    </button>
                </div>
            </div>

            {error ? (
                <p className="text-sm" style={{ color: 'var(--color-stamp-red)', margin: 0 }}>
                    {error}
                </p>
            ) : loading && !data ? (
                <p className="text-sm text-muted" style={{ margin: 0 }}>
                    Loading collection summary…
                </p>
            ) : data ? (
                <>
                    <div className="handover-figures">
                        <div className="handover-figure">
                            <span className="handover-figure-label">Cash</span>
                            <strong>
                                <PesoAmount amount={data.cashTotal} />
                            </strong>
                        </div>
                        <div className="handover-figure">
                            <span className="handover-figure-label">GCash</span>
                            <strong>
                                <PesoAmount amount={data.gcashTotal} />
                            </strong>
                        </div>
                        <div className="handover-figure">
                            <span className="handover-figure-label">Bank transfer</span>
                            <strong>
                                <PesoAmount amount={data.bankTransferTotal} />
                            </strong>
                        </div>
                        <div className="handover-figure handover-figure-total">
                            <span className="handover-figure-label">Total</span>
                            <PesoAmount amount={data.activeTotal} />
                        </div>
                    </div>

                    {data.voidedBillPaymentCount > 0 && (
                        <p className="text-xs text-muted tabular-nums" style={{ margin: 0 }}>
                            Excludes {data.voidedBillPaymentCount}{' '}
                            {data.voidedBillPaymentCount === 1 ? 'payment' : 'payments'} (
                            {formatPeso(data.voidedBillPaymentsTotal)}) on voided bills.
                        </p>
                    )}

                    {staffExpanded && (
                        <div className="handover-staff-wrap">
                            {byRecorder.length === 0 ? (
                                <p className="text-sm text-muted" style={{ margin: 0 }}>
                                    No collections recorded for this period.
                                </p>
                            ) : (
                                <ResponsiveTable caption="Collection handover by staff member">
                                    <thead>
                                        <tr>
                                            <th scope="col">Staff</th>
                                            <th scope="col" className="col-num">
                                                Cash
                                            </th>
                                            <th scope="col" className="col-num">
                                                GCash
                                            </th>
                                            <th scope="col" className="col-num">
                                                Bank transfer
                                            </th>
                                            <th scope="col" className="col-num">
                                                Total
                                            </th>
                                            <th scope="col" className="col-num">
                                                Payments
                                            </th>
                                        </tr>
                                    </thead>
                                    <tbody>
                                        {byRecorder.map((rec) => (
                                            <tr key={rec.userId ?? rec.fullName}>
                                                <td data-label="Staff">
                                                    <strong>{rec.fullName}</strong>
                                                    {rec.role && (
                                                        <span className="text-xs text-muted">
                                                            {' '}
                                                            · {formatRoleLabel(rec.role)}
                                                        </span>
                                                    )}
                                                </td>
                                                <td data-label="Cash" className="col-num">
                                                    <PesoAmount amount={rec.cashTotal} />
                                                </td>
                                                <td data-label="GCash" className="col-num">
                                                    <PesoAmount amount={rec.gcashTotal} />
                                                </td>
                                                <td data-label="Bank transfer" className="col-num">
                                                    <PesoAmount amount={rec.bankTransferTotal} />
                                                </td>
                                                <td data-label="Total" className="col-num">
                                                    <strong>
                                                        <PesoAmount amount={rec.activeTotal} />
                                                    </strong>
                                                </td>
                                                <td
                                                    data-label="Payments"
                                                    className="col-num tabular-nums"
                                                >
                                                    {rec.paymentCount}
                                                </td>
                                            </tr>
                                        ))}
                                    </tbody>
                                </ResponsiveTable>
                            )}
                        </div>
                    )}
                </>
            ) : null}
        </section>
    );
}
