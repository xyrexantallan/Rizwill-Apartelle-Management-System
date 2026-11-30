import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { Printer } from 'lucide-react';
import { apiGet } from '../api/client';
import { AlertBanner, AppShell, EmptyState, KeyTag, LoadingState, PesoAmount, RubberStamp, StatusChip, } from '../components';
import { formatPhDate, formatPhDateTime, formatPhPhoneDisplay, } from '../utils/format';
import { extractApiErrorMessage, formatBillingMonth, formatMeterReadingLine, formatPaymentMethod, formatRoleLabel, hasUtilityBreakdown, safeRoomStatus, } from './billingHelpers';
export function ReceiptPage() {
    const { id } = useParams();
    const [receipt, setReceipt] = useState(null);
    const [loading, setLoading] = useState(Boolean(id));
    const [error, setError] = useState(id ? null : 'Invalid payment receipt ID.');
    const [refreshTick, setRefreshTick] = useState(0);
    const handleRetry = useCallback(() => {
        if (!id)
            return;
        setLoading(true);
        setError(null);
        setRefreshTick((t) => t + 1);
    }, [id]);
    useEffect(() => {
        if (!id)
            return;
        let cancelled = false;
        apiGet(`/payments/${id}/receipt`)
            .then((data) => {
            if (!cancelled) {
                setReceipt(data);
                setError(null);
            }
        })
            .catch((err) => {
            if (!cancelled) {
                setError(extractApiErrorMessage(err, 'Unable to load official receipt.'));
            }
        })
            .finally(() => {
            if (!cancelled) {
                setLoading(false);
            }
        });
        return () => {
            cancelled = true;
        };
    }, [id, refreshTick]);
    const previouslyPaid = receipt
        ? Math.max(0, Math.round((Number(receipt.billPaidAmount ?? 0) - Number(receipt.amount ?? 0)) * 100) /
            100)
        : 0;
    const stampVariant = receipt
        ? receipt.onVoidedBill
            ? 'VOIDED'
            : receipt.billStatus === 'PAID'
                ? 'PAID'
                : null
        : null;
    return (<AppShell title="Official receipt" subtitle={receipt ? `Receipt no. ${receipt.receiptNumber}` : 'Proof of a payment received'} headerActions={receipt ? (<div className="button-row no-print">
            <button type="button" className="btn btn-sm btn-primary" onClick={() => window.print()}>
              <Printer size={15} aria-hidden="true"/>
              <span>Print receipt</span>
            </button>
          </div>) : undefined}>
      {error && (<AlertBanner variant="error" title="Could not load receipt" message={error} primaryAction={id ? { label: 'Try again', onClick: handleRetry } : undefined}/>)}

      {loading ? (<LoadingState label="Loading official receipt"/>) : !receipt ? (<EmptyState title="Receipt not found" description="This payment receipt could not be found or may have been removed." action={<Link to="/payments" className="btn btn-secondary">
              Back to payments
            </Link>}/>) : (<article aria-label={`Official receipt ${receipt.receiptNumber}`} style={{
                maxWidth: '720px',
                width: '100%',
                marginInline: 'auto',
                border: '1px solid var(--color-ruled-line)',
                borderRadius: 'var(--radius-sheet)',
                backgroundColor: 'var(--color-paper)',
                padding: 'var(--space-5)',
                display: 'flex',
                flexDirection: 'column',
                gap: 'var(--space-4)',
            }}>
          {/* Official Receipt Letterhead */}
          <div style={{
                display: 'flex',
                flexWrap: 'wrap',
                alignItems: 'flex-start',
                justifyContent: 'space-between',
                gap: 'var(--space-3)',
                paddingBlockEnd: 'var(--space-3)',
                borderBlockEnd: '2px solid var(--color-ruled-line)',
            }}>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 'var(--space-1)' }}>
              <h2 style={{ fontSize: 'var(--text-xl)', fontWeight: 700 }}>
                Rizwill Apartelle
              </h2>
              <p className="text-muted">Official payment receipt</p>
              <div className="tabular-nums text-sm" style={{
                display: 'flex',
                flexWrap: 'wrap',
                gap: 'var(--space-3)',
                marginBlockStart: 'var(--space-1)',
            }}>
                <span>
                  <span className="text-muted">Receipt no.: </span>
                  <strong>{receipt.receiptNumber}</strong>
                </span>
                <span>
                  <span className="text-muted">Date received: </span>
                  <strong>{formatPhDate(receipt.paymentDate)}</strong>
                </span>
              </div>
            </div>

            {stampVariant && (<RubberStamp variant={stampVariant} sublabel={stampVariant === 'VOIDED'
                    ? 'Bill voided'
                    : formatPhDate(receipt.paymentDate)} size="md" animate/>)}
          </div>

          {receipt.onVoidedBill && (<AlertBanner variant="error" title="Payment on voided bill" message="The bill associated with this payment has been voided. This receipt is preserved for the payment audit ledger.">
              <div style={{
                    display: 'flex',
                    flexDirection: 'column',
                    gap: 'var(--space-1)',
                    marginBlockStart: 'var(--space-1)',
                    fontSize: 'var(--text-xs)',
                }}>
                {receipt.billVoidReason && (<div>
                    <strong>Void reason: </strong>
                    <span>{receipt.billVoidReason}</span>
                  </div>)}
                {receipt.billVoidPaymentHandlingNote && (<div>
                    <strong>Payment handling note: </strong>
                    <span>{receipt.billVoidPaymentHandlingNote}</span>
                  </div>)}
              </div>
            </AlertBanner>)}

          {/* Resident & Bill Reference Metadata */}
          <div className="audit-meta-grid" style={{ marginBlockEnd: 0 }}>
            <div className="audit-meta-item">
              <span className="audit-meta-label">Received from</span>
              <span className="audit-meta-value">
                <strong>{receipt.tenantName}</strong>
              </span>
              {receipt.tenantContactNumber && (<span className="text-sm text-muted tabular-nums">
                  {formatPhPhoneDisplay(receipt.tenantContactNumber)}
                </span>)}
            </div>

            <div className="audit-meta-item">
              <span className="audit-meta-label">Room</span>
              <span className="audit-meta-value">
                {receipt.roomNumber ? (<KeyTag roomNumber={receipt.roomNumber} status={safeRoomStatus(receipt.roomStatus)} size="sm"/>) : ('—')}
              </span>
            </div>

            <div className="audit-meta-item">
              <span className="audit-meta-label">Billing month</span>
              <span className="audit-meta-value">
                <strong>{formatBillingMonth(receipt.billingMonth)}</strong>
              </span>
              {receipt.billDueDate && (<span className="text-sm text-muted tabular-nums">
                  Due {formatPhDate(receipt.billDueDate)}
                </span>)}
            </div>

            <div className="audit-meta-item">
              <span className="audit-meta-label">Bill status</span>
              <span className="audit-meta-value">
                {receipt.billStatus ? (<StatusChip status={receipt.billStatus}/>) : ('—')}
              </span>
            </div>
          </div>

          {/* Bill Breakdown & Payment Calculation */}
          <div>
            <h3 style={{ marginBlockEnd: 'var(--space-2)' }}>Payment breakdown</h3>
            <div className="data-table-wrapper">
              <table className="data-table">
                <caption className="visually-hidden">
                  Bill charges and payment summary for receipt {receipt.receiptNumber}
                </caption>
                <thead>
                  <tr>
                    <th scope="col">Particulars</th>
                    <th scope="col" className="col-num">
                      Amount
                    </th>
                  </tr>
                </thead>
                <tbody>
                  <tr>
                    <td>Rent</td>
                    <td className="col-num">
                      <PesoAmount amount={receipt.rentAmount}/>
                    </td>
                  </tr>
                  {hasUtilityBreakdown(receipt) ? (<>
                      <tr>
                        <td>
                          <div>Electricity</div>
                          {formatMeterReadingLine(receipt.electricityPrevReading, receipt.electricityCurrReading, receipt.electricityRate, receipt.electricityConsumption, 'kWh') && (<div className="text-sm text-muted tabular-nums">
                              {formatMeterReadingLine(receipt.electricityPrevReading, receipt.electricityCurrReading, receipt.electricityRate, receipt.electricityConsumption, 'kWh')}
                            </div>)}
                        </td>
                        <td className="col-num">
                          <PesoAmount amount={receipt.electricityAmount ?? 0}/>
                        </td>
                      </tr>
                      <tr>
                        <td>
                          <div>Water</div>
                          {formatMeterReadingLine(receipt.waterPrevReading, receipt.waterCurrReading, receipt.waterRate, receipt.waterConsumption, 'm³') && (<div className="text-sm text-muted tabular-nums">
                              {formatMeterReadingLine(receipt.waterPrevReading, receipt.waterCurrReading, receipt.waterRate, receipt.waterConsumption, 'm³')}
                            </div>)}
                        </td>
                        <td className="col-num">
                          <PesoAmount amount={receipt.waterAmount ?? 0}/>
                        </td>
                      </tr>
                    </>) : (<tr>
                      <td>Utilities</td>
                      <td className="col-num">
                        <PesoAmount amount={receipt.utilitiesAmount}/>
                      </td>
                    </tr>)}
                  <tr>
                    <td>
                      Other charges
                      {receipt.otherChargesDescription ? (<span className="text-muted text-sm">
                          {' '}
                          — {receipt.otherChargesDescription}
                        </span>) : null}
                    </td>
                    <td className="col-num">
                      <PesoAmount amount={receipt.otherChargesAmount}/>
                    </td>
                  </tr>
                  <tr>
                    <td>
                      <strong>Bill total</strong>
                    </td>
                    <td className="col-num">
                      <strong>
                        <PesoAmount amount={receipt.billTotalAmount}/>
                      </strong>
                    </td>
                  </tr>
                  <tr>
                    <td>Other payments on this bill</td>
                    <td className="col-num">
                      <PesoAmount amount={previouslyPaid}/>
                    </td>
                  </tr>
                  <tr style={{
                backgroundColor: 'var(--surface-mint-subtle)',
            }}>
                    <td style={{ backgroundColor: 'var(--surface-mint-subtle)' }}>
                      <strong>This payment</strong>
                    </td>
                    <td className="col-num" style={{
                backgroundColor: 'var(--surface-mint-subtle)',
                color: 'var(--color-stamp-green)',
            }}>
                      <strong>
                        <PesoAmount amount={receipt.amount}/>
                      </strong>
                    </td>
                  </tr>
                  <tr>
                    <td>
                      <strong>Remaining balance</strong>
                    </td>
                    <td className="col-num">
                      <strong>
                        <PesoAmount amount={receipt.billBalanceAmount}/>
                      </strong>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>

          {/* Payment Method & Verification Footer */}
          <div className="audit-meta-grid" style={{ marginBlockEnd: 0 }}>
            <div className="audit-meta-item">
              <span className="audit-meta-label">Payment method</span>
              <span className="audit-meta-value">
                <strong>{formatPaymentMethod(receipt.method)}</strong>
              </span>
            </div>

            <div className="audit-meta-item">
              <span className="audit-meta-label">Reference number</span>
              <span className="audit-meta-value tabular-nums">
                {receipt.referenceNumber || '—'}
              </span>
            </div>

            <div className="audit-meta-item">
              <span className="audit-meta-label">Recorded by</span>
              <span className="audit-meta-value">
                {receipt.recordedByName ?? '—'}
                {receipt.recordedByRole ? ` (${formatRoleLabel(receipt.recordedByRole)})` : ''}
              </span>
            </div>

            <div className="audit-meta-item">
              <span className="audit-meta-label">Recorded timestamp</span>
              <span className="audit-meta-value tabular-nums text-sm">
                {formatPhDateTime(receipt.recordedAt)}
              </span>
            </div>
          </div>

          {receipt.notes && (<div style={{
                    padding: 'var(--space-3)',
                    border: '1px solid var(--color-ruled-line)',
                    borderRadius: 'var(--radius-sheet)',
                    fontSize: 'var(--text-sm)',
                }}>
              <span className="text-muted" style={{ fontWeight: 600 }}>
                Notes:{' '}
              </span>
              <span>{receipt.notes}</span>
            </div>)}
        </article>)}
    </AppShell>);
}
export default ReceiptPage;
