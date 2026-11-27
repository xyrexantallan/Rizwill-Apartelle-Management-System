import { useCallback, useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { Check, CheckCircle2, Copy, CreditCard, Download, FileText, Phone } from 'lucide-react';
import '../styles/pages-money.css';
import { apiDownloadCsv, apiGet } from '../api/client';
import { AlertBanner, AppShell, EmptyState, KeyTag, LoadingState, PesoAmount, ResponsiveTable, StatusChip, } from '../components';
import { formatPhDate, formatPhPhoneDisplay, normalizePhPhone } from '../utils/format';
import { buildOverdueReminderText, extractApiErrorMessage, formatBillingMonth, safeRoomStatus, } from './billingHelpers';
async function copyTextToClipboard(text) {
    if (navigator.clipboard && typeof navigator.clipboard.writeText === 'function') {
        await navigator.clipboard.writeText(text);
        return;
    }
    const ta = document.createElement('textarea');
    ta.value = text;
    ta.setAttribute('readonly', '');
    ta.style.position = 'fixed';
    ta.style.opacity = '0';
    document.body.appendChild(ta);
    ta.select();
    document.execCommand('copy');
    ta.remove();
}
export function OverdueBillsPage() {
    const [data, setData] = useState(null);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState(null);
    const [exporting, setExporting] = useState(false);
    const [exportError, setExportError] = useState(null);
    const [copiedTenantId, setCopiedTenantId] = useState(null);
    const [refreshTick, setRefreshTick] = useState(0);
    const copyTimerRef = useRef(null);
    const handleRefresh = useCallback(() => {
        setLoading(true);
        setError(null);
        setRefreshTick((t) => t + 1);
    }, []);
    useEffect(() => {
        return () => {
            if (copyTimerRef.current !== null) {
                window.clearTimeout(copyTimerRef.current);
            }
        };
    }, []);
    useEffect(() => {
        let cancelled = false;
        apiGet('/bills/overdue')
            .then((response) => {
            if (!cancelled) {
                setData(response);
                setError(null);
            }
        })
            .catch((err) => {
            if (!cancelled) {
                setError(extractApiErrorMessage(err, 'Unable to load overdue bills.'));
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
    }, [refreshTick]);
    const handleExportCsv = async () => {
        if (exporting)
            return;
        setExporting(true);
        setExportError(null);
        try {
            await apiDownloadCsv('/bills/overdue/export.csv', 'rizwill-overdue-bills.csv');
        }
        catch (err) {
            setExportError(extractApiErrorMessage(err, 'Unable to export overdue bills CSV.'));
        }
        finally {
            setExporting(false);
        }
    };
    const handleCopyReminder = async (group) => {
        try {
            await copyTextToClipboard(buildOverdueReminderText(group));
            setCopiedTenantId(group.tenantId);
            if (copyTimerRef.current !== null) {
                window.clearTimeout(copyTimerRef.current);
            }
            copyTimerRef.current = window.setTimeout(() => {
                setCopiedTenantId(null);
            }, 2500);
        }
        catch {
            setExportError('Could not copy reminder text to clipboard.');
        }
    };
    const sortedTenants = data
        ? [...data.tenants].sort((a, b) => b.oldestDaysOverdue - a.oldestDaysOverdue)
        : [];
    return (<AppShell title="Overdue bills" subtitle="Who owes rent past its due date, longest overdue first" headerActions={<button type="button" className="btn btn-sm btn-secondary" onClick={() => void handleExportCsv()} disabled={exporting || loading}>
          <Download size={15} aria-hidden="true"/>
          <span>{exporting ? 'Exporting…' : 'Export CSV'}</span>
        </button>}>
      {error && (<AlertBanner variant="error" title="Could not load overdue bills" message={error} primaryAction={{ label: 'Try again', onClick: handleRefresh }}/>)}

      {exportError && (<AlertBanner variant="error" title="Export failed" message={exportError} onDismiss={() => setExportError(null)}/>)}

      {loading && !data ? (<LoadingState label="Loading overdue bills"/>) : !data || data.overdueBillCount === 0 || sortedTenants.length === 0 ? (<EmptyState icon={<CheckCircle2 size={34} strokeWidth={1.6}/>} title="Nobody is overdue" description="Every bill that is due has been paid. Nice work."/>) : (<>
          <div className="ledger-toolbar-row">
            <p className="ledger-summary-line">
              <strong>
                <PesoAmount amount={data.totalUnpaidAmount}/>
              </strong>{' '}
              total unpaid across{' '}
              <strong>
                {data.overdueBillCount} overdue{' '}
                {data.overdueBillCount === 1 ? 'bill' : 'bills'}
              </strong>{' '}
              ({data.overdueTenantCount}{' '}
              {data.overdueTenantCount === 1 ? 'tenant' : 'tenants'})
              {data.asOfDate ? ` · as of ${formatPhDate(data.asOfDate)}` : ''}
            </p>
          </div>

          <div style={{
                display: 'flex',
                flexDirection: 'column',
                gap: 'var(--space-4)',
            }}>
            {sortedTenants.map((group) => {
                const dialNumber = group.contactNumber
                    ? normalizePhPhone(group.contactNumber)
                    : '';
                const isCopied = copiedTenantId === group.tenantId;
                return (<section key={group.tenantId} className="ledger-panel" aria-label={`Overdue bills for ${group.tenantName}`}>
                  <div className="ledger-panel-header" style={{
                        flexDirection: 'row',
                        flexWrap: 'wrap',
                        alignItems: 'center',
                        justifyContent: 'space-between',
                        gap: 'var(--space-3)',
                    }}>
                    <div style={{
                        display: 'flex',
                        flexWrap: 'wrap',
                        alignItems: 'center',
                        gap: 'var(--space-2)',
                    }}>
                      <h2 style={{ fontSize: 'var(--text-md)' }}>{group.tenantName}</h2>
                      {group.roomNumber && (<KeyTag roomNumber={group.roomNumber} status={safeRoomStatus(group.roomStatus)} size="sm"/>)}
                      <span className="tabular-nums text-sm" style={{
                        color: 'var(--color-stamp-red)',
                        fontWeight: 600,
                    }}>
                        Oldest: {group.oldestDaysOverdue}{' '}
                        {group.oldestDaysOverdue === 1 ? 'day' : 'days'} overdue
                      </span>
                    </div>

                    <div style={{
                        display: 'flex',
                        flexWrap: 'wrap',
                        alignItems: 'center',
                        gap: 'var(--space-2)',
                    }}>
                      {group.contactNumber && (<a href={`tel:${dialNumber}`} className="btn btn-sm btn-secondary money-touch-target tabular-nums" aria-label={`Call ${group.tenantName} at ${formatPhPhoneDisplay(group.contactNumber)}`}>
                          <Phone size={15} aria-hidden="true"/>
                          <span>{formatPhPhoneDisplay(group.contactNumber)}</span>
                        </a>)}
                      <button type="button" className="btn btn-sm btn-secondary money-touch-target" onClick={() => void handleCopyReminder(group)} aria-live="polite">
                        {isCopied ? (<>
                            <Check size={15} aria-hidden="true"/>
                            <span>Reminder copied</span>
                          </>) : (<>
                            <Copy size={15} aria-hidden="true"/>
                            <span>Copy reminder</span>
                          </>)}
                      </button>
                      <Link to={`/tenants/${group.tenantId}/statement`} className="btn btn-sm btn-secondary money-touch-target">
                        <FileText size={15} aria-hidden="true"/>
                        <span>View statement</span>
                      </Link>
                      <div className="tabular-nums" style={{
                        paddingInlineStart: 'var(--space-2)',
                        fontSize: 'var(--text-base)',
                    }}>
                        <span className="text-muted text-sm">Unpaid: </span>
                        <strong style={{ color: 'var(--color-stamp-red)' }}>
                          <PesoAmount amount={group.totalUnpaidAmount}/>
                        </strong>
                      </div>
                    </div>
                  </div>

                  <ResponsiveTable caption={`Overdue bills for ${group.tenantName}`}>
                    <thead>
                      <tr>
                        <th scope="col">Billing month</th>
                        <th scope="col" className="col-date">Due date</th>
                        <th scope="col" className="col-num">Days overdue</th>
                        <th scope="col">Status</th>
                        <th scope="col" className="col-num">
                          Remaining balance
                        </th>
                        <th scope="col" className="col-actions">
                          Actions
                        </th>
                      </tr>
                    </thead>
                    <tbody>
                      {group.bills.map((bill) => (<tr key={bill.id}>
                          <td data-label="Billing month">
                            <strong>{formatBillingMonth(bill.billingMonth)}</strong>
                          </td>
                          <td data-label="Due date" className="col-date">
                            {formatPhDate(bill.dueDate)}
                          </td>
                          <td data-label="Days overdue" className="col-num">
                            <span style={{
                            color: 'var(--color-stamp-red)',
                            fontWeight: 600,
                        }}>
                              {bill.daysOverdue}{' '}
                              {bill.daysOverdue === 1 ? 'day' : 'days'} overdue
                            </span>
                          </td>
                          <td data-label="Status">
                            <StatusChip status={bill.status}/>
                          </td>
                          <td data-label="Remaining balance" className="col-num">
                            <PesoAmount amount={bill.balanceAmount}/>
                          </td>
                          <td data-label="Actions" className="col-actions">
                            <div className="row-actions">
                              <Link to={`/payments?new=1&billId=${bill.id}`} className="btn btn-sm btn-primary">
                                <CreditCard size={14} aria-hidden="true"/>
                                <span>Record payment</span>
                              </Link>
                            </div>
                          </td>
                        </tr>))}
                    </tbody>
                  </ResponsiveTable>
                </section>);
            })}
          </div>
        </>)}
    </AppShell>);
}
export default OverdueBillsPage;
