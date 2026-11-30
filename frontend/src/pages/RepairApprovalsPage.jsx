import { useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { Check, CheckCircle2, ChevronDown, ChevronUp, Clock, RefreshCw, Settings, XCircle, } from 'lucide-react';
import { apiGet, apiPost, ApiError } from '../api/client';
import '../styles/pages-money.css';
import { AlertBanner, AppShell, ConfirmDialog, EmptyState, KeyTag, LoadingState, PesoAmount, StatusChip, } from '../components';
import { formatPeso, formatPhDate, formatPhDateTime } from '../utils/format';
import { getHistoryEventLabel, getRoomStatusSafe, pluralize, REPAIR_CATEGORY_LABELS, } from './repairHelpers';
export function RepairApprovalsPage() {
    const [queue, setQueue] = useState([]);
    const [summary, setSummary] = useState(null);
    const [loading, setLoading] = useState(true);
    const [loadError, setLoadError] = useState(null);
    const [banner, setBanner] = useState(null);
    const [refreshTick, setRefreshTick] = useState(0);
    // Per-row actions & expanders
    const [approvingId, setApprovingId] = useState(null);
    const approvingRef = useRef(false);
    const [rejectTarget, setRejectTarget] = useState(null);
    const [rejecting, setRejecting] = useState(false);
    const rejectingRef = useRef(false);
    const [expandedHistoryIds, setExpandedHistoryIds] = useState({});
    useEffect(() => {
        let cancelled = false;
        Promise.all([
            apiGet('/repairs/pending-approvals'),
            apiGet('/repairs/summary'),
        ])
            .then(([pendingList, summaryData]) => {
            if (cancelled)
                return;
            setQueue(pendingList);
            setSummary(summaryData);
            setLoadError(null);
        })
            .catch((err) => {
            if (cancelled)
                return;
            setLoadError(err instanceof ApiError
                ? err.message
                : 'Unable to load pending repair approvals right now.');
        })
            .finally(() => {
            if (!cancelled)
                setLoading(false);
        });
        return () => {
            cancelled = true;
        };
    }, [refreshTick]);
    const reloadQueue = () => {
        setLoading(true);
        setRefreshTick((t) => t + 1);
    };
    const toggleHistory = (id) => {
        setExpandedHistoryIds((prev) => ({ ...prev, [id]: !prev[id] }));
    };
    const handleApprove = async (repair) => {
        if (approvingRef.current || rejectingRef.current)
            return;
        approvingRef.current = true;
        setApprovingId(repair.id);
        setBanner(null);
        try {
            await apiPost(`/repairs/${repair.id}/approve`);
            setBanner({
                variant: 'success',
                message: `Repair request approved for Room ${repair.roomNumber} (${formatPeso(repair.estimatedCost)}).`,
            });
            reloadQueue();
        }
        catch (err) {
            setBanner({
                variant: 'error',
                message: err instanceof ApiError ? err.message : 'Unable to approve repair request.',
            });
        }
        finally {
            approvingRef.current = false;
            setApprovingId(null);
        }
    };
    const handleConfirmReject = async (reason) => {
        if (!rejectTarget || !reason || rejectingRef.current || approvingRef.current)
            return;
        rejectingRef.current = true;
        setRejecting(true);
        try {
            const roomNum = rejectTarget.roomNumber;
            await apiPost(`/repairs/${rejectTarget.id}/reject`, { reason });
            setRejectTarget(null);
            setBanner({
                variant: 'success',
                message: `Repair request rejected for Room ${roomNum}.`,
            });
            reloadQueue();
        }
        catch (err) {
            setRejectTarget(null);
            setBanner({
                variant: 'error',
                message: err instanceof ApiError ? err.message : 'Unable to reject repair request.',
            });
        }
        finally {
            rejectingRef.current = false;
            setRejecting(false);
        }
    };
    const autoApproveLimit = summary?.autoApproveLimit ?? 500;
    const urgentCount = queue.filter((item) => item.priority === 'URGENT').length;
    return (<AppShell title="Repair approvals" subtitle="Decide on costly repairs, urgent ones first">
      {banner && (<AlertBanner variant={banner.variant} message={banner.message} onDismiss={() => setBanner(null)}/>)}

      {loadError && (<AlertBanner variant="error" title="Could not load approval queue" message={loadError} primaryAction={{ label: 'Retry', onClick: reloadQueue }}/>)}

      {/* Plain-text ledger summary line */}
      <div className="ledger-toolbar-row">
        <p className="ledger-summary-line">
          <strong>{pluralize(queue.length, 'request')} waiting for approval</strong>
          {urgentCount > 0 && (<>
              {' · '}
              <strong style={{ color: 'var(--color-stamp-red)' }}>{urgentCount} urgent</strong>
            </>)}
          {' · '}
          Auto-approved up to:{' '}
          <strong>
            <PesoAmount amount={autoApproveLimit}/>
          </strong>
        </p>
        <Link to="/settings" className="btn btn-sm btn-ghost money-touch-target">
          <Settings size={14} aria-hidden="true"/>
          <span>System settings</span>
        </Link>
      </div>

      {/* Main Queue */}
      {loading && queue.length === 0 ? (<LoadingState label="Loading pending approvals"/>) : queue.length === 0 ? (loadError ? null : (<EmptyState title="Nothing to approve" description={`Repairs estimated above ${formatPeso(autoApproveLimit)} will wait here for your decision.`} icon={<CheckCircle2 size={32} strokeWidth={1.6}/>}/>)) : (<div style={{ display: 'flex', flexDirection: 'column', gap: 'var(--space-3)' }}>
          {queue.map((repair) => {
                const isUrgent = repair.priority === 'URGENT';
                const isHigh = repair.priority === 'HIGH';
                const isExpanded = Boolean(expandedHistoryIds[repair.id]);
                const isBusy = approvingId === repair.id;
                const accentBorderColor = isUrgent
                    ? 'var(--color-stamp-red)'
                    : isHigh
                        ? 'var(--color-brass)'
                        : undefined;
                return (<article key={repair.id} className="ledger-panel" style={{
                        borderInlineStart: accentBorderColor
                            ? `4px solid ${accentBorderColor}`
                            : undefined,
                    }}>
                {/* Row top: KeyTag + metadata left, Estimated cost right */}
                <div style={{
                        display: 'flex',
                        flexWrap: 'wrap',
                        alignItems: 'flex-start',
                        justifyContent: 'space-between',
                        gap: 'var(--space-3)',
                    }}>
                  <div style={{
                        display: 'flex',
                        flexWrap: 'wrap',
                        alignItems: 'center',
                        gap: 'var(--space-2)',
                        minWidth: 0,
                    }}>
                    <KeyTag roomNumber={repair.roomNumber} status={getRoomStatusSafe(repair.roomStatus)} size="sm"/>
                    <span style={{ fontWeight: 600 }}>
                      {repair.categoryLabel || REPAIR_CATEGORY_LABELS[repair.category]}
                    </span>
                    <StatusChip status={repair.priority}/>
                    {repair.resubmissionCount > 0 && (<span className="status-chip status-chip--brass">
                        <RefreshCw size={13} aria-hidden="true"/>
                        Resubmitted {repair.resubmissionCount} {repair.resubmissionCount === 1 ? "time" : "times"}
                      </span>)}
                  </div>

                  <div style={{ textAlign: 'end', flexShrink: 0 }}>
                    <div className="audit-meta-label">Estimated cost</div>
                    <div style={{ fontSize: 'var(--text-md)' }}>
                      <PesoAmount amount={repair.estimatedCost}/>
                    </div>
                  </div>
                </div>

                {/* Issue description */}
                <p className="prose" style={{ color: 'var(--color-ink)' }}>
                  {repair.description}
                </p>

                {/* Reported metadata + Actions */}
                <div style={{
                        display: 'flex',
                        flexWrap: 'wrap',
                        alignItems: 'center',
                        justifyContent: 'space-between',
                        gap: 'var(--space-2)',
                        paddingBlockStart: 'var(--space-2)',
                        borderBlockStart: '1px solid var(--color-ruled-line)',
                    }}>
                  <div className="text-sm text-muted tabular-nums" style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: '12px' }}>
                    <span>
                      Reported {formatPhDate(repair.reportedDate)}
                      {repair.reportedByName ? ` by ${repair.reportedByName}` : ''}
                    </span>

                    {repair.history.length > 0 && (<button type="button" className="btn btn-sm btn-ghost money-touch-target" onClick={() => toggleHistory(repair.id)} aria-expanded={isExpanded} style={{ padding: '4px 8px' }}>
                        {isExpanded ? (<ChevronUp size={15} aria-hidden="true"/>) : (<ChevronDown size={15} aria-hidden="true"/>)}
                        <span>
                          {repair.resubmissionCount > 0
                            ? `Prior history (${repair.history.length})`
                            : `History (${repair.history.length})`}
                        </span>
                      </button>)}
                  </div>

                  <div className="button-row">
                    <button type="button" className="btn btn-danger-outline" onClick={() => setRejectTarget(repair)} disabled={isBusy || rejecting}>
                      <XCircle size={16} aria-hidden="true"/>
                      <span>Reject</span>
                    </button>
                    <button type="button" className="btn btn-primary" onClick={() => void handleApprove(repair)} disabled={isBusy || rejecting}>
                      <Check size={16} aria-hidden="true"/>
                      <span>{isBusy ? 'Approving…' : 'Approve'}</span>
                    </button>
                  </div>
                </div>

                {/* Expandable resubmission / rejection history */}
                {isExpanded && repair.history.length > 0 && (<div style={{ paddingBlockStart: 'var(--space-2)' }}>
                    <ol className="occupant-list">
                      {repair.history.map((entry, idx) => {
                            const isRejection = entry.event === 'REJECTED';
                            return (<li key={`${repair.id}-${entry.event}-${entry.timestamp}-${idx}`} className="occupant-list-item" style={{
                                    alignItems: 'flex-start',
                                    borderInlineStart: isRejection
                                        ? '3px solid var(--color-stamp-red)'
                                        : undefined,
                                    backgroundColor: isRejection ? 'var(--surface-red-tint)' : undefined,
                                }}>
                            <div style={{
                                    display: 'flex',
                                    flexDirection: 'column',
                                    gap: '2px',
                                    minWidth: 0,
                                }}>
                              <div style={{
                                    display: 'flex',
                                    flexWrap: 'wrap',
                                    alignItems: 'center',
                                    gap: '8px',
                                }}>
                                <span style={{ fontWeight: 600 }}>
                                  {getHistoryEventLabel(entry.event)}
                                </span>
                                {entry.actorName && (<span className="text-sm text-muted">by {entry.actorName}</span>)}
                              </div>
                              {entry.note && (<p className="text-sm" style={{ color: 'var(--color-ink)' }}>
                                  {entry.note}
                                </p>)}
                              {entry.estimatedCost != null && (<span className="text-sm text-muted tabular-nums">
                                  Estimate: <PesoAmount amount={entry.estimatedCost}/>
                                </span>)}
                            </div>
                            <span className="text-sm text-muted tabular-nums" style={{
                                    display: 'inline-flex',
                                    alignItems: 'center',
                                    gap: '4px',
                                    flexShrink: 0,
                                }}>
                              <Clock size={13} aria-hidden="true"/>
                              <span>{formatPhDateTime(entry.timestamp)}</span>
                            </span>
                          </li>);
                        })}
                    </ol>
                  </div>)}
              </article>);
            })}
        </div>)}

      {/* Reject Confirmation Dialog (reason required) */}
      <ConfirmDialog open={rejectTarget !== null} onClose={() => setRejectTarget(null)} onConfirm={handleConfirmReject} title="Reject repair request" message={rejectTarget
            ? `Reject the ${rejectTarget.categoryLabel} request for Room ${rejectTarget.roomNumber} (${formatPeso(rejectTarget.estimatedCost)})? The Caretaker can revise and resubmit it later.`
            : ''} confirmLabel="Reject" cancelLabel="Keep pending" variant="danger" requireReason minReasonLength={5} reasonLabel="Rejection reason" reasonPlaceholder="Explain why this request is rejected or what needs revision" loading={rejecting}/>
    </AppShell>);
}
