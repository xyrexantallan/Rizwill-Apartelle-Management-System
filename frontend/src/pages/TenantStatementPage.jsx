import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { Phone, Printer } from 'lucide-react';
import '../styles/pages-money.css';
import { apiGet } from '../api/client';
import { AlertBanner, AppShell, EmptyState, KeyTag, LoadingState, PesoAmount, ResponsiveTable, RubberStamp, StatusChip, } from '../components';
import { formatPhDate, formatPhDateTime, formatPhPhoneDisplay, normalizePhPhone, } from '../utils/format';
import { extractApiErrorMessage, formatBillingMonth, formatMeterReadingLine, formatPaymentMethod, hasUtilityBreakdown, safeRoomStatus, } from './billingHelpers';
export function TenantStatementPage() {
    const { id } = useParams();
    const [statement, setStatement] = useState(null);
    const [loading, setLoading] = useState(Boolean(id));
    const [error, setError] = useState(id ? null : 'Invalid tenant ID.');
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
        apiGet(`/tenants/${id}/statement`)
            .then((data) => {
            if (!cancelled) {
                setStatement(data);
                setError(null);
            }
        })
            .catch((err) => {
            if (!cancelled) {
                setError(extractApiErrorMessage(err, 'Unable to load tenant statement of account.'));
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
    const isFullySettled = statement !== null &&
        statement.activeBills.length > 0 &&
        Number(statement.outstandingBalance) <= 0;
    return (<AppShell title="Statement of account" subtitle={statement
            ? `Rizwill Apartelle · ${statement.tenantName}`
            : 'Every bill and payment for this tenant'} headerActions={statement ? (<div className="button-row no-print">
            <button type="button" className="btn btn-sm btn-primary" onClick={() => window.print()}>
              <Printer size={15} aria-hidden="true"/>
              <span>Print statement</span>
            </button>
          </div>) : undefined}>
      {error && (<AlertBanner variant="error" title="Could not load statement" message={error} primaryAction={id ? { label: 'Try again', onClick: handleRetry } : undefined}/>)}

      {loading ? (<LoadingState label="Loading statement of account"/>) : !statement ? (<EmptyState title="Statement unavailable" description="We could not find a statement of account for this tenant." action={<Link to="/tenants" className="btn btn-secondary">
              Back to tenants
            </Link>}/>) : (<div style={{ display: 'flex', flexDirection: 'column', gap: 'var(--space-4)' }}>
          {/* Statement Letterhead & Tenant Profile */}
          <section className="sheet-section">
            <div style={{
                display: 'flex',
                flexWrap: 'wrap',
                alignItems: 'flex-start',
                justifyContent: 'space-between',
                gap: 'var(--space-3)',
            }}>
              <div style={{ display: 'flex', flexDirection: 'column', gap: 'var(--space-1)' }}>
                <h2 style={{ fontSize: 'var(--text-lg)' }}>
                  Rizwill Apartelle — Official statement of account
                </h2>
                <p className="text-sm text-muted tabular-nums">
                  Generated {formatPhDateTime(statement.generatedAt)}
                </p>
              </div>
              {isFullySettled && (<RubberStamp variant="PAID" sublabel="Account settled" size="sm"/>)}
            </div>

            <div className="audit-meta-grid" style={{ marginBlockEnd: 0 }}>
              <div className="audit-meta-item">
                <span className="audit-meta-label">Tenant</span>
                <span className="audit-meta-value">
                  <strong>{statement.tenantName}</strong>
                </span>
                <div style={{ marginBlockStart: '4px' }}>
                  <StatusChip status={statement.tenantStatus}/>
                </div>
              </div>

              <div className="audit-meta-item">
                <span className="audit-meta-label">Contact number</span>
                <span className="audit-meta-value tabular-nums">
                  {statement.contactNumber ? (<a href={`tel:${normalizePhPhone(statement.contactNumber)}`} className="money-tel-link">
                      <Phone size={14} className="no-print" aria-hidden="true"/>
                      <span>{formatPhPhoneDisplay(statement.contactNumber)}</span>
                    </a>) : ('—')}
                </span>
              </div>

              <div className="audit-meta-item">
                <span className="audit-meta-label">Room</span>
                <span className="audit-meta-value">
                  {statement.roomNumber ? (<span style={{
                    display: 'inline-flex',
                    flexWrap: 'wrap',
                    alignItems: 'center',
                    gap: 'var(--space-2)',
                }}>
                      <KeyTag roomNumber={statement.roomNumber} status={safeRoomStatus(statement.roomStatus)} size="sm"/>
                      {statement.roomMonthlyRate != null && (<span className="text-sm text-muted">
                          <PesoAmount amount={statement.roomMonthlyRate}/> / month
                        </span>)}
                    </span>) : (<span className="text-muted">No room assigned</span>)}
                </span>
              </div>

              <div className="audit-meta-item">
                <span className="audit-meta-label">Tenancy dates</span>
                <span className="audit-meta-value text-sm tabular-nums">
                  Move-in: {formatPhDate(statement.moveInDate)}
                </span>
                <span className="text-sm text-muted tabular-nums">
                  Move-out: {statement.moveOutDate ? formatPhDate(statement.moveOutDate) : '—'}
                </span>
              </div>
            </div>
          </section>

          {/* Account Summary Ledger (flat ruled table, no stat cards) */}
          <section className="sheet-section">
            <div className="sheet-section-header">
              <h3>Account summary</h3>
              <span className="text-sm text-muted">
                Voided bills are excluded from totals
              </span>
            </div>

            <div className="data-table-wrapper">
              <table className="data-table">
                <caption className="visually-hidden">
                  Account balance summary for {statement.tenantName}
                </caption>
                <tbody>
                  <tr>
                    <th scope="row">Total billed (active bills)</th>
                    <td className="col-num">
                      <PesoAmount amount={statement.totalBilled}/>
                    </td>
                  </tr>
                  <tr>
                    <th scope="row">Total paid (active bills)</th>
                    <td className="col-num">
                      <PesoAmount amount={statement.totalPaid}/>
                    </td>
                  </tr>
                  <tr>
                    <th scope="row">
                      <strong>
                        Outstanding balance ({statement.unpaidBillCount} unpaid{' '}
                        {statement.unpaidBillCount === 1 ? 'bill' : 'bills'})
                      </strong>
                    </th>
                    <td className="col-num" style={{
                color: Number(statement.outstandingBalance) > 0
                    ? 'var(--color-stamp-red)'
                    : 'var(--color-stamp-green)',
            }}>
                      <strong>
                        <PesoAmount amount={statement.outstandingBalance}/>
                      </strong>
                    </td>
                  </tr>
                  {Number(statement.totalPaidOnVoidedBills) > 0 && (<tr>
                      <th scope="row" className="text-muted">
                        Payments recorded on voided bills (kept for audit, excluded above)
                      </th>
                      <td className="col-num text-muted">
                        <PesoAmount amount={statement.totalPaidOnVoidedBills}/>
                      </td>
                    </tr>)}
                </tbody>
              </table>
            </div>
          </section>

          {/* Bills Ledger */}
          <section className="sheet-section">
            <div className="sheet-section-header">
              <h3>Bills ledger</h3>
              <span className="text-sm text-muted tabular-nums">
                {statement.activeBills.length} active · {statement.voidedBills.length} voided
              </span>
            </div>

            {statement.bills.length === 0 ? (<EmptyState title="No bills recorded" description="No bills have been created for this tenant yet."/>) : (<ResponsiveTable caption={`Bills for ${statement.tenantName}`}>
                <thead>
                  <tr>
                    <th scope="col">Billing month</th>
                    <th scope="col">Due date</th>
                    <th scope="col" className="col-num">
                      Total
                    </th>
                    <th scope="col" className="col-num">
                      Paid
                    </th>
                    <th scope="col" className="col-num">
                      Balance
                    </th>
                    <th scope="col">Status</th>
                  </tr>
                </thead>
                <tbody>
                  {statement.bills.map((bill) => (<tr key={bill.id}>
                      <td data-label="Billing month">
                        <div>
                          <strong>{formatBillingMonth(bill.billingMonth)}</strong>
                        </div>
                        <div className="text-sm text-muted tabular-nums">
                          Rent <PesoAmount amount={bill.rentAmount}/>
                          {hasUtilityBreakdown(bill) ? (<>
                              {Number(bill.electricityAmount ?? 0) > 0 && (<>
                                  {' '}
                                  · Electricity <PesoAmount amount={bill.electricityAmount}/>
                                </>)}
                              {Number(bill.waterAmount ?? 0) > 0 && (<>
                                  {' '}
                                  · Water <PesoAmount amount={bill.waterAmount}/>
                                </>)}
                            </>) : Number(bill.utilitiesAmount) > 0 ? (<>
                              {' '}
                              · Utilities <PesoAmount amount={bill.utilitiesAmount}/>
                            </>) : null}
                          {Number(bill.otherChargesAmount) > 0 ? (<>
                              {' '}
                              · Other <PesoAmount amount={bill.otherChargesAmount}/>
                            </>) : null}
                        </div>
                        {formatMeterReadingLine(bill.electricityPrevReading, bill.electricityCurrReading, bill.electricityRate, bill.electricityConsumption, 'kWh') && (<div className="text-sm text-muted tabular-nums">
                            Elec meter: {formatMeterReadingLine(bill.electricityPrevReading, bill.electricityCurrReading, bill.electricityRate, bill.electricityConsumption, 'kWh')}
                          </div>)}
                        {formatMeterReadingLine(bill.waterPrevReading, bill.waterCurrReading, bill.waterRate, bill.waterConsumption, 'm³') && (<div className="text-sm text-muted tabular-nums">
                            Water meter: {formatMeterReadingLine(bill.waterPrevReading, bill.waterCurrReading, bill.waterRate, bill.waterConsumption, 'm³')}
                          </div>)}
                        {bill.status === 'VOIDED' && bill.voidReason && (<div className="text-sm" style={{
                            color: 'var(--color-stamp-red)',
                            marginBlockStart: '2px',
                        }}>
                            Voided: {bill.voidReason}
                            {bill.voidPaymentHandlingNote
                            ? ` (${bill.voidPaymentHandlingNote})`
                            : ''}
                          </div>)}
                      </td>
                      <td data-label="Due date" className="col-date">
                        <div>{formatPhDate(bill.dueDate)}</div>
                        {bill.overdue && (<div className="text-sm tabular-nums" style={{ color: 'var(--color-stamp-red)', fontWeight: 600 }}>
                            {bill.daysOverdue}d overdue
                          </div>)}
                      </td>
                      <td data-label="Total" className="col-num">
                        <PesoAmount amount={bill.totalAmount}/>
                      </td>
                      <td data-label="Paid" className="col-num">
                        <PesoAmount amount={bill.paidAmount}/>
                      </td>
                      <td data-label="Balance" className="col-num">
                        <PesoAmount amount={bill.balanceAmount}/>
                      </td>
                      <td data-label="Status">
                        <StatusChip status={bill.status}/>
                      </td>
                    </tr>))}
                </tbody>
              </ResponsiveTable>)}
          </section>

          {/* Payments Ledger */}
          <section className="sheet-section">
            <div className="sheet-section-header">
              <h3>Payments ledger</h3>
              <span className="text-sm text-muted tabular-nums">
                {statement.payments.length}{' '}
                {statement.payments.length === 1 ? 'payment' : 'payments'}
              </span>
            </div>

            {statement.payments.length === 0 ? (<EmptyState title="No payments recorded" description="No payments have been recorded for this tenant yet."/>) : (<ResponsiveTable caption={`Payments for ${statement.tenantName}`}>
                <thead>
                  <tr>
                    <th scope="col">Receipt no.</th>
                    <th scope="col">Date</th>
                    <th scope="col">Billing month</th>
                    <th scope="col">Method &amp; reference</th>
                    <th scope="col">Recorded by</th>
                    <th scope="col" className="col-num">
                      Amount
                    </th>
                    <th scope="col">Note</th>
                  </tr>
                </thead>
                <tbody>
                  {statement.payments.map((payment) => (<tr key={payment.id}>
                      <td data-label="Receipt no." className="tabular-nums">
                        <strong>{payment.receiptNumber}</strong>
                      </td>
                      <td data-label="Date" className="col-date">
                        {formatPhDate(payment.paymentDate)}
                      </td>
                      <td data-label="Billing month">
                        {formatBillingMonth(payment.billingMonth, true)}
                      </td>
                      <td data-label="Method & reference">
                        <div>{formatPaymentMethod(payment.method)}</div>
                        {payment.referenceNumber && (<div className="text-sm text-muted tabular-nums">
                            Ref: {payment.referenceNumber}
                          </div>)}
                      </td>
                      <td data-label="Recorded by">{payment.recordedByName ?? '—'}</td>
                      <td data-label="Amount" className="col-num">
                        <PesoAmount amount={payment.amount}/>
                      </td>
                      <td data-label="Note">
                        {payment.onVoidedBill ? (<StatusChip status="VOIDED" label="On voided bill"/>) : payment.billStatus ? (<StatusChip status={payment.billStatus}/>) : ('—')}
                      </td>
                    </tr>))}
                </tbody>
              </ResponsiveTable>)}
          </section>
        </div>)}
    </AppShell>);
}
export default TenantStatementPage;
