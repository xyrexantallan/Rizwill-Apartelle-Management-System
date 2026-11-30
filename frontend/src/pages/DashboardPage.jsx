import { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { ChevronRight, Plus, UserPlus } from 'lucide-react';
import { apiGet, ApiError } from '../api/client';
import { AlertBanner, AppShell, KeyTag, LoadingState, PesoAmount, StatusChip, } from '../components';
import { useAuth } from '../context/useAuth';
import { formatElapsedMinutes, formatPhTime, formatPhYearMonth } from '../utils/format';
export function DashboardPage() {
    const { isLandlord } = useAuth();
    const navigate = useNavigate();
    const [data, setData] = useState(null);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState(null);
    const [reloadCount, setReloadCount] = useState(0);
    useEffect(() => {
        let cancelled = false;
        apiGet('/dashboard')
            .then((res) => {
            if (cancelled)
                return;
            setData(res);
            setError(null);
        })
            .catch((err) => {
            if (cancelled)
                return;
            setError(err instanceof ApiError ? err.message : 'Unable to load dashboard right now.');
        })
            .finally(() => {
            if (!cancelled)
                setLoading(false);
        });
        return () => {
            cancelled = true;
        };
    }, [reloadCount]);
    const handleRetry = () => {
        setLoading(true);
        setError(null);
        setReloadCount((c) => c + 1);
    };
    const expectedIncome = data?.monthlyIncome?.expectedIncome ?? 0;
    const collectedIncome = data?.monthlyIncome?.collectedIncome ?? 0;
    const remainingIncome = Math.max(0, expectedIncome - collectedIncome);
    const collectedPercent = expectedIncome > 0
        ? Math.min(100, Math.round((collectedIncome / expectedIncome) * 100))
        : collectedIncome > 0
            ? 100
            : 0;
    return (<AppShell title="Today at Rizwill" subtitle="Room occupancy, monthly collections, and items needing attention" headerActions={<>
          <button type="button" className="btn btn-sm btn-secondary" onClick={() => navigate('/visitors?new=1')}>
            <UserPlus size={15} aria-hidden="true"/>
            <span>Record visitor</span>
          </button>
          <button type="button" className="btn btn-sm btn-primary" onClick={() => navigate('/payments?new=1')}>
            <Plus size={15} aria-hidden="true"/>
            <span>Record payment</span>
          </button>
        </>}>
      {error && (<AlertBanner variant="error" title="Could not load dashboard" message={error} primaryAction={{
                label: 'Try again',
                onClick: handleRetry,
            }}/>)}

      {loading ? (<LoadingState label="Loading today's ledger"/>) : data ? (<div className="dashboard-grid">
          {/* LEFT COLUMN: The Building + Monthly Income */}
          <div className="dashboard-column dashboard-column--overview">
            <section className="dashboard-section" aria-labelledby="building-heading">
              <div className="dashboard-section-head">
                <h2 id="building-heading">The building</h2>
                <Link to="/rooms" className="dashboard-section-link">
                  Manage rooms
                </Link>
              </div>

              <p className="ledger-summary-line">
                <strong>
                  {data.occupiedRoomCount} of {data.totalRoomCount}
                </strong>{' '}
                {data.totalRoomCount === 1 ? 'room' : 'rooms'} occupied ·{' '}
                <strong>{data.availableRoomCount}</strong> available ·{' '}
                <strong>{data.unavailableRoomCount}</strong> unavailable
              </p>

              {data.rooms.length === 0 ? (<p className="dashboard-empty-line">
                  No rooms registered yet. <Link to="/rooms">Add rooms</Link> to populate the key
                  rack.
                </p>) : (<div className="dashboard-key-rack-tray">
                  <div className="dashboard-key-rack">
                    {data.rooms.map((room) => (<KeyTag key={room.id} roomNumber={room.roomNumber} status={room.status} size="md" holeBg="mint" subtitle={`${room.activeTenantCount}/${room.capacity}`} onClick={() => navigate('/rooms')} ariaLabel={`Room ${room.roomNumber}, ${room.status.toLowerCase()}, ${room.activeTenantCount} of ${room.capacity} occupied`}/>))}
                  </div>

                  <div className="dashboard-rack-legend" aria-label="Room status key">
                    <span className="dashboard-legend-item">
                      <span className="dashboard-legend-swatch dashboard-legend-swatch--occupied" aria-hidden="true"/>
                      <span>Occupied</span>
                    </span>
                    <span className="dashboard-legend-item">
                      <span className="dashboard-legend-swatch dashboard-legend-swatch--available" aria-hidden="true"/>
                      <span>Available</span>
                    </span>
                    <span className="dashboard-legend-item">
                      <span className="dashboard-legend-swatch dashboard-legend-swatch--unavailable" aria-hidden="true"/>
                      <span>Unavailable</span>
                    </span>
                  </div>
                </div>)}
            </section>

            <section className="dashboard-section" aria-labelledby="income-heading">
              <div className="dashboard-section-head">
                <h2 id="income-heading">
                  Income — {formatPhYearMonth(data.monthlyIncome.month || data.currentMonth)}
                </h2>
                <Link to="/billing" className="dashboard-section-link">
                  View billing
                </Link>
              </div>

              <div className="income-panel">
                <div className="income-bar-wrap">
                  <div className="income-bar-figures">
                    <span className="income-bar-collected">
                      Collected <PesoAmount amount={collectedIncome}/>{' '}
                      <span className="text-muted text-sm">({collectedPercent}%)</span>
                    </span>
                    <span className="text-muted">
                      Expected <PesoAmount amount={expectedIncome}/>
                    </span>
                  </div>

                  <div className="income-bar-track" role="progressbar" aria-valuenow={collectedPercent} aria-valuemin={0} aria-valuemax={100} aria-label="Collected rent and utilities versus expected income this month">
                    <div className="income-bar-fill" style={{ width: `${collectedPercent}%` }}/>
                  </div>

                  <div className="income-bar-footnote tabular-nums">
                    {expectedIncome === 0 && collectedIncome === 0
                ? 'No bills issued for this month yet.'
                : remainingIncome > 0
                    ? (<>
                          Remaining to collect: <PesoAmount amount={remainingIncome}/>
                        </>)
                    : 'Fully collected for this month.'}
                  </div>
                </div>
              </div>
            </section>
          </div>

          {/* RIGHT COLUMN: Prioritized Action List */}
          <div className="dashboard-column dashboard-column--actions">
            {/* 1. Overdue bills */}
            <section className="dashboard-section" aria-labelledby="overdue-heading">
              <div className="dashboard-section-head">
                <span className="dashboard-section-heading-group">
                  <h2 id="overdue-heading">Overdue bills</h2>
                  {data.overdueBillCount > 0 && (<span className="dashboard-section-count dashboard-section-count--danger">
                      {data.overdueBillCount}
                    </span>)}
                </span>
                <Link to="/billing/overdue" className="dashboard-section-link">
                  {data.overdueBillCount > 0
                ? `View all (${data.overdueBillCount})`
                : 'Overdue list'}
                </Link>
              </div>

              {data.overdueBills.length === 0 ? (<p className="dashboard-empty-line">
                  No overdue bills. Everything due so far is paid.
                </p>) : (<>
                  <p className="ledger-summary-line">
                    <PesoAmount amount={data.totalOverdueAmount}/> unpaid across{' '}
                    <strong>{data.overdueBillCount}</strong> overdue{' '}
                    {data.overdueBillCount === 1 ? 'bill' : 'bills'}
                  </p>
                  <ul className="action-list">
                    {data.overdueBills.slice(0, 6).map((bill) => (<li key={bill.billId} className="action-list-item">
                        <Link to={`/payments?new=1&billId=${bill.billId}`} className="action-list-row">
                          <div className="action-list-left">
                            <KeyTag roomNumber={bill.roomNumber} status={bill.roomStatus} size="sm"/>
                            <div className="action-list-text">
                              <span className="action-list-primary">{bill.tenantName}</span>
                              <span className="action-list-secondary tabular-nums">
                                {formatPhYearMonth(bill.billingMonth)}
                              </span>
                            </div>
                          </div>
                          <div className="action-list-right">
                            <span className="overdue-days-text">
                              {bill.daysOverdue}d overdue
                            </span>
                            <PesoAmount amount={bill.balanceAmount}/>
                            <ChevronRight size={16} className="action-list-chevron" aria-hidden="true"/>
                          </div>
                        </Link>
                      </li>))}
                  </ul>
                </>)}
            </section>

            {/* 2. Repairs waiting for approval */}
            <section className="dashboard-section" aria-labelledby="repairs-heading">
              <div className="dashboard-section-head">
                <span className="dashboard-section-heading-group">
                  <h2 id="repairs-heading">Repairs waiting for approval</h2>
                  {data.pendingApprovalsCount > 0 && (<span className="dashboard-section-count">
                      {data.pendingApprovalsCount}
                    </span>)}
                </span>
                <Link to={isLandlord ? '/repairs/approvals' : '/repairs'} className="dashboard-section-link">
                  {isLandlord
                ? data.pendingApprovalsCount > 0
                    ? `Review queue (${data.pendingApprovalsCount})`
                    : 'Approval queue'
                : 'View repairs'}
                </Link>
              </div>

              {data.pendingRepairApprovals.length === 0 ? (<p className="dashboard-empty-line">No repairs waiting for approval.</p>) : !isLandlord ? (<ul className="action-list">
                  <li className="action-list-item">
                    <Link to="/repairs" className="action-list-row">
                      <span className="action-list-primary">
                        {data.pendingApprovalsCount}{' '}
                        {data.pendingApprovalsCount === 1 ? 'request' : 'requests'} pending Landlord
                        approval
                      </span>
                      <div className="action-list-right">
                        {data.urgentPendingApprovalsCount > 0 && (<StatusChip status="URGENT" label={`${data.urgentPendingApprovalsCount} urgent`}/>)}
                        <ChevronRight size={16} className="action-list-chevron" aria-hidden="true"/>
                      </div>
                    </Link>
                  </li>
                </ul>) : (<ul className="action-list">
                  {data.pendingRepairApprovals.slice(0, 5).map((repair) => (<li key={repair.id} className="action-list-item">
                      <Link to="/repairs/approvals" className={`action-list-row ${repair.priority === 'URGENT' ? 'action-list-row--urgent' : ''}`.trim()}>
                        <div className="action-list-left">
                          <KeyTag roomNumber={repair.roomNumber} status={repair.roomStatus} size="sm"/>
                          <div className="action-list-text">
                            <span className="action-list-primary">
                              {repair.categoryLabel} — {repair.description}
                            </span>
                            <span className="action-list-secondary">
                              Reported by {repair.reportedByName}
                            </span>
                          </div>
                        </div>
                        <div className="action-list-right">
                          <StatusChip status={repair.priority}/>
                          <PesoAmount amount={repair.estimatedCost}/>
                          <ChevronRight size={16} className="action-list-chevron" aria-hidden="true"/>
                        </div>
                      </Link>
                    </li>))}
                </ul>)}
            </section>

            {/* 3. Visitors still inside */}
            <section className="dashboard-section" aria-labelledby="visitors-inside-heading">
              <div className="dashboard-section-head">
                <span className="dashboard-section-heading-group">
                  <h2 id="visitors-inside-heading">Visitors still inside</h2>
                  {data.visitorsCurrentlyInside.length > 0 && (<span className="dashboard-section-count">
                      {data.visitorsCurrentlyInside.length}
                    </span>)}
                </span>
                <Link to="/visitors" className="dashboard-section-link">
                  Open visitor log
                </Link>
              </div>

              {data.visitorsCurrentlyInside.length === 0 ? (<p className="dashboard-empty-line">No visitors currently inside.</p>) : (<ul className="action-list">
                  {data.visitorsCurrentlyInside.map((visitor) => (<li key={visitor.id} className="action-list-item">
                      <Link to="/visitors" className="action-list-row">
                        <div className="action-list-left">
                          {visitor.roomNumber && (<KeyTag roomNumber={visitor.roomNumber} status={visitor.roomStatus ?? 'OCCUPIED'} size="sm"/>)}
                          <div className="action-list-text">
                            <span className="action-list-primary">{visitor.visitorName}</span>
                            <span className="action-list-secondary tabular-nums">
                              Visiting {visitor.tenantName}
                              {visitor.maskedContactNumber ? ` · ${visitor.maskedContactNumber}` : ''}
                            </span>
                          </div>
                        </div>
                        <div className="action-list-right">
                          {visitor.flaggedPreviousDay && (<StatusChip status="WARNING" label="Previous day"/>)}
                          <span className="text-sm text-muted tabular-nums">
                            {formatElapsedMinutes(visitor.elapsedMinutes)}
                          </span>
                          <ChevronRight size={16} className="action-list-chevron" aria-hidden="true"/>
                        </div>
                      </Link>
                    </li>))}
                </ul>)}
            </section>

            {/* 4. Denied entries today */}
            <section className="dashboard-section" aria-labelledby="denied-today-heading">
              <div className="dashboard-section-head">
                <span className="dashboard-section-heading-group">
                  <h2 id="denied-today-heading">Denied entries today</h2>
                  {data.deniedVisitorsToday.length > 0 && (<span className="dashboard-section-count dashboard-section-count--danger">
                      {data.deniedVisitorsToday.length}
                    </span>)}
                </span>
                <Link to="/visitors?denied=1" className="dashboard-section-link">
                  View denied log
                </Link>
              </div>

              {data.deniedVisitorsToday.length === 0 ? (<p className="dashboard-empty-line">No denied visitor entries today.</p>) : (<ul className="action-list">
                  {data.deniedVisitorsToday.map((denied) => (<li key={denied.id} className="action-list-item">
                      <Link to="/visitors?denied=1" className="action-list-row action-list-row--denied">
                        <div className="action-list-left">
                          {denied.roomNumber && (<KeyTag roomNumber={denied.roomNumber} status="OCCUPIED" size="sm"/>)}
                          <div className="action-list-text">
                            <span className="action-list-primary">{denied.visitorName}</span>
                            <span className="action-list-secondary">
                              {denied.matchedBlocklistName
                        ? `Blocklist match: ${denied.matchedBlocklistName}`
                        : (denied.denialReason ?? 'Entry denied')}
                            </span>
                          </div>
                        </div>
                        <div className="action-list-right">
                          <span className="text-sm text-muted tabular-nums">
                            {formatPhTime(denied.timeIn)}
                          </span>
                          <StatusChip status="DENIED"/>
                          <ChevronRight size={16} className="action-list-chevron" aria-hidden="true"/>
                        </div>
                      </Link>
                    </li>))}
                </ul>)}
            </section>
          </div>
        </div>) : null}
    </AppShell>);
}
