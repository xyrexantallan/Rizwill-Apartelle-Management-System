import { useEffect, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { Clock, Eye, LogOut, RotateCcw, Search, ShieldAlert, UserPlus } from 'lucide-react';
import { ApiError, apiDelete, apiGet, apiPost, buildQueryString } from '../../../shared/api/client';
import {
    AlertBanner,
    AppShell,
    ConfirmDialog,
    EmptyState,
    KeyTag,
    LoadingState,
    Pagination,
    ResponsiveTable,
    StatusChip,
} from '../../../shared/components';
import { VisitorCheckInModal } from '../components/VisitorCheckInModal';
import { VisitorDetailModal } from '../components/VisitorDetailModal';
import { useAuth } from '../../../shared/context/useAuth';
import '../../../styles/pages-ops.css';
import { formatElapsedMinutes, formatPhDateTime, formatPhTime } from '../../../shared/utils/format';

const PAGE_SIZE = 15;

export function VisitorLogPage() {
    const { isLandlord } = useAuth();
    const [searchParams, setSearchParams] = useSearchParams();
    const [visitorsPage, setVisitorsPage] = useState(null);
    const [summary, setSummary] = useState(null);
    const [activeTenants, setActiveTenants] = useState([]);
    const [loading, setLoading] = useState(true);
    const [loadError, setLoadError] = useState(null);
    const [banner, setBanner] = useState(null);

    const [searchInput, setSearchInput] = useState('');
    const [searchQuery, setSearchQuery] = useState('');
    const [dateFrom, setDateFrom] = useState('');
    const [dateTo, setDateTo] = useState('');
    const [tenantFilter, setTenantFilter] = useState('');
    const [currentlyInside, setCurrentlyInside] = useState(false);
    const [deniedOnly, setDeniedOnly] = useState(() => searchParams.get('denied') === '1');
    const [page, setPage] = useState(0);
    const [refreshTick, setRefreshTick] = useState(0);

    const [recordOpen, setRecordOpen] = useState(() => searchParams.get('new') === '1');
    const [recordSession, setRecordSession] = useState(0);
    const [detailVisitor, setDetailVisitor] = useState(null);
    const [detailLoading, setDetailLoading] = useState(false);
    const [detailError, setDetailError] = useState(null);
    const detailReqRef = useRef(0);
    const [timingOutId, setTimingOutId] = useState(null);
    const timingOutRef = useRef(false);
    const [deleteTarget, setDeleteTarget] = useState(null);
    const [deleting, setDeleting] = useState(false);
    const deletingRef = useRef(false);

    const newParam = searchParams.get('new');
    const deniedParam = searchParams.get('denied');
    useEffect(() => {
        const wantNew = newParam === '1';
        const wantDenied = deniedParam === '1';
        if (!wantNew && !wantDenied) return;
        let cancelled = false;
        void Promise.resolve().then(() => {
            if (cancelled) return;
            if (wantNew) {
                setRecordSession((k) => k + 1);
                setRecordOpen(true);
            }
            if (wantDenied) {
                setDeniedOnly(true);
                setCurrentlyInside(false);
                setPage(0);
            }
            setSearchParams(
                (prev) => {
                    const next = new URLSearchParams(prev);
                    next.delete('new');
                    next.delete('denied');
                    return next;
                },
                { replace: true }
            );
        });
        return () => {
            cancelled = true;
        };
    }, [newParam, deniedParam, setSearchParams]);

    useEffect(() => {
        let cancelled = false;
        const qs = buildQueryString({
            name: searchQuery || undefined,
            dateFrom: dateFrom || undefined,
            dateTo: dateTo || undefined,
            tenantId: tenantFilter || undefined,
            currentlyInside: currentlyInside ? true : undefined,
            denied: deniedOnly ? true : undefined,
            page,
            size: PAGE_SIZE,
        });
        Promise.all([
            apiGet(`/visitors${qs}`),
            apiGet('/visitors/summary'),
            apiGet('/tenants/active'),
        ])
            .then(([paged, sum, tenants]) => {
                if (cancelled) return;
                setVisitorsPage(paged);
                setSummary(sum);
                setActiveTenants(tenants);
                setLoadError(null);
            })
            .catch((err) => {
                if (!cancelled) {
                    setLoadError(
                        err instanceof ApiError
                            ? err.message
                            : 'Unable to load visitor log right now.'
                    );
                }
            })
            .finally(() => {
                if (!cancelled) setLoading(false);
            });
        return () => {
            cancelled = true;
        };
    }, [searchQuery, dateFrom, dateTo, tenantFilter, currentlyInside, deniedOnly, page, refreshTick]);

    const reloadVisitors = () => {
        setLoading(true);
        setRefreshTick((t) => t + 1);
    };

    const openRecordModal = () => {
        setRecordSession((k) => k + 1);
        setRecordOpen(true);
    };

    const handleTimeOut = async (visitorId, visitorName) => {
        if (timingOutRef.current) return;
        timingOutRef.current = true;
        setTimingOutId(visitorId);
        try {
            const updated = await apiPost(`/visitors/${visitorId}/time-out`, {});
            setBanner({ variant: 'success', message: `Time out recorded for ${visitorName}.` });
            if (detailVisitor?.id === visitorId) setDetailVisitor(updated);
            reloadVisitors();
        } catch (err) {
            setBanner({
                variant: 'error',
                message:
                    err instanceof ApiError ? err.message : 'Unable to record time out right now.',
            });
        } finally {
            timingOutRef.current = false;
            setTimingOutId(null);
        }
    };

    const openDetailModal = (visitorId) => {
        const reqId = ++detailReqRef.current;
        setDetailLoading(true);
        setDetailError(null);
        apiGet(`/visitors/${visitorId}`)
            .then((detail) => {
                if (detailReqRef.current === reqId) setDetailVisitor(detail);
            })
            .catch((err) => {
                if (detailReqRef.current === reqId) {
                    setDetailError(
                        err instanceof ApiError
                            ? err.message
                            : 'Unable to load visitor details right now.'
                    );
                }
            })
            .finally(() => {
                if (detailReqRef.current === reqId) setDetailLoading(false);
            });
    };

    const closeDetailModal = () => {
        detailReqRef.current += 1;
        setDetailVisitor(null);
        setDetailLoading(false);
        setDetailError(null);
    };

    const handleConfirmDelete = async () => {
        if (!deleteTarget || deletingRef.current) return;
        deletingRef.current = true;
        setDeleting(true);
        try {
            await apiDelete(`/visitors/${deleteTarget.id}`);
            const name = deleteTarget.visitorName;
            setDeleteTarget(null);
            detailReqRef.current += 1;
            setDetailVisitor(null);
            setBanner({ variant: 'success', message: `Visitor record deleted (${name}).` });
            reloadVisitors();
        } catch (err) {
            setDeleteTarget(null);
            setBanner({
                variant: 'error',
                message:
                    err instanceof ApiError ? err.message : 'Unable to delete visitor record.',
            });
        } finally {
            deletingRef.current = false;
            setDeleting(false);
        }
    };

    const handleFilterSubmit = (event) => {
        event.preventDefault();
        setPage(0);
        setSearchQuery(searchInput.trim());
    };

    const hasFilters = Boolean(
        searchQuery || dateFrom || dateTo || tenantFilter || currentlyInside || deniedOnly
    );

    const handleClearFilters = () => {
        setSearchInput('');
        setSearchQuery('');
        setDateFrom('');
        setDateTo('');
        setTenantFilter('');
        setCurrentlyInside(false);
        setDeniedOnly(false);
        setPage(0);
    };

    const visitors = visitorsPage?.content ?? [];

    return (
        <AppShell
            title="Visitor log"
            subtitle="Who came today, who is still inside, and who was turned away"
            headerActions={
                <button type="button" className="btn btn-sm btn-primary" onClick={openRecordModal}>
                    <UserPlus size={15} aria-hidden="true" />
                    <span>Record visitor</span>
                </button>
            }
        >
            {banner && (
                <AlertBanner
                    variant={banner.variant}
                    title={banner.variant === 'error' ? 'Action denied' : undefined}
                    message={banner.message}
                    onDismiss={() => setBanner(null)}
                />
            )}

            {summary && (
                <div className="ledger-toolbar-row">
                    <p className="ledger-summary-line">
                        <strong>{summary.visitorsToday}</strong>{' '}
                        {summary.visitorsToday === 1 ? 'visitor' : 'visitors'} today ·{' '}
                        <strong>{summary.currentlyInside}</strong> currently inside ·{' '}
                        <strong>{summary.deniedToday}</strong> denied today
                    </p>
                    {summary.previousDayOpenCount > 0 && (
                        <StatusChip
                            status="WARNING"
                            label={`${summary.previousDayOpenCount} open ${summary.previousDayOpenCount === 1 ? 'visit' : 'visits'} from a previous day`}
                        />
                    )}
                </div>
            )}

            <div className="filter-chips-row" role="group" aria-label="Quick visitor filters">
                <button
                    type="button"
                    className="filter-chip"
                    aria-pressed={currentlyInside}
                    onClick={() => {
                        setCurrentlyInside((v) => !v);
                        setDeniedOnly(false);
                        setPage(0);
                    }}
                >
                    <Clock size={14} aria-hidden="true" />
                    <span>Currently inside</span>
                </button>

                <button
                    type="button"
                    className="filter-chip filter-chip--red"
                    aria-pressed={deniedOnly}
                    onClick={() => {
                        setDeniedOnly((v) => !v);
                        setCurrentlyInside(false);
                        setPage(0);
                    }}
                >
                    <ShieldAlert size={14} aria-hidden="true" />
                    <span>Denied</span>
                </button>
            </div>

            <search>
                <form className="filter-bar" onSubmit={handleFilterSubmit}>
                    <div className="filter-field filter-field--search">
                        <label htmlFor="visitors-search">Search visitor name</label>
                        <div className="filter-search-group">
                            <input
                                id="visitors-search"
                                type="search"
                                className="form-input"
                                value={searchInput}
                                onChange={(e) => setSearchInput(e.target.value)}
                                placeholder="Visitor name or purpose"
                            />
                            <button
                                type="submit"
                                className="btn btn-secondary"
                                aria-label="Search visitors"
                            >
                                <Search size={16} aria-hidden="true" />
                            </button>
                        </div>
                    </div>

                    <div className="filter-field">
                        <label htmlFor="visitors-tenant-filter">Tenant visited</label>
                        <select
                            id="visitors-tenant-filter"
                            className="form-select"
                            value={tenantFilter}
                            onChange={(e) => {
                                setTenantFilter(e.target.value);
                                setPage(0);
                            }}
                        >
                            <option value="">All tenants</option>
                            {activeTenants.map((t) => (
                                <option key={t.id} value={String(t.id)}>
                                    {t.fullName}
                                    {t.roomNumber ? ` (Room ${t.roomNumber})` : ''}
                                </option>
                            ))}
                        </select>
                    </div>

                    <div className="filter-field">
                        <label htmlFor="visitors-date-from">Date from</label>
                        <input
                            id="visitors-date-from"
                            type="date"
                            className="form-input tabular-nums"
                            value={dateFrom}
                            max={dateTo || undefined}
                            onChange={(e) => {
                                setDateFrom(e.target.value);
                                setPage(0);
                            }}
                        />
                    </div>

                    <div className="filter-field">
                        <label htmlFor="visitors-date-to">Date to</label>
                        <input
                            id="visitors-date-to"
                            type="date"
                            className="form-input tabular-nums"
                            value={dateTo}
                            min={dateFrom || undefined}
                            onChange={(e) => {
                                setDateTo(e.target.value);
                                setPage(0);
                            }}
                        />
                    </div>

                    {hasFilters && (
                        <div className="button-row">
                            <button
                                type="button"
                                className="btn btn-secondary"
                                onClick={handleClearFilters}
                            >
                                <RotateCcw size={15} aria-hidden="true" />
                                <span>Clear</span>
                            </button>
                        </div>
                    )}
                </form>
            </search>

            {loadError && (
                <AlertBanner variant="error" title="Could not load visitor log" message={loadError} />
            )}

            {loading ? (
                <LoadingState label="Loading visitor log" />
            ) : visitors.length === 0 ? (
                <EmptyState
                    title="No visitor entries found"
                    description={
                        hasFilters
                            ? 'No visitor records match your active search or filters.'
                            : 'Record every guest check-in here for instant blocklist screening and occupancy tracking.'
                    }
                    action={
                        hasFilters ? (
                            <button
                                type="button"
                                className="btn btn-secondary"
                                onClick={handleClearFilters}
                            >
                                Clear filters
                            </button>
                        ) : (
                            <button
                                type="button"
                                className="btn btn-primary"
                                onClick={openRecordModal}
                            >
                                Record visitor
                            </button>
                        )
                    }
                />
            ) : (
                <>
                    <ResponsiveTable caption="Rizwill Apartelle visitor log">
                        <thead>
                            <tr>
                                <th scope="col">Room</th>
                                <th scope="col">Visitor</th>
                                <th scope="col">Phone (masked)</th>
                                <th scope="col">Visiting</th>
                                <th scope="col">Time in / out</th>
                                <th scope="col">Status</th>
                                <th scope="col" className="col-actions">
                                    Actions
                                </th>
                            </tr>
                        </thead>
                        <tbody>
                            {visitors.map((v) => {
                                const isInside = v.status === 'ALLOWED' && !v.timeOut;
                                return (
                                    <tr key={v.id}>
                                        <td data-label="Room">
                                            {v.roomNumber ? (
                                                <KeyTag
                                                    roomNumber={v.roomNumber}
                                                    status={
                                                        v.status === 'DENIED'
                                                            ? 'UNAVAILABLE'
                                                            : 'OCCUPIED'
                                                    }
                                                    size="sm"
                                                />
                                            ) : (
                                                <span className="text-sm text-muted">—</span>
                                            )}
                                        </td>
                                        <th scope="row" data-label="Visitor">
                                            <div>
                                                <strong>{v.visitorName}</strong>
                                                <div className="text-sm text-muted">{v.purpose}</div>
                                            </div>
                                        </th>
                                        <td data-label="Phone" className="col-phone">
                                            {v.contactNumber || '—'}
                                        </td>
                                        <td data-label="Visiting">
                                            <div>{v.tenantName}</div>
                                        </td>
                                        <td data-label="Time in / out" className="col-date">
                                            <div>{formatPhDateTime(v.timeIn)}</div>
                                            {v.status === 'ALLOWED' &&
                                                (v.timeOut ? (
                                                    <div className="text-sm text-muted">
                                                        Out {formatPhTime(v.timeOut)}
                                                    </div>
                                                ) : (
                                                    <div
                                                        className="text-sm"
                                                        style={{ fontWeight: 600 }}
                                                    >
                                                        {formatElapsedMinutes(v.elapsedMinutes)}
                                                    </div>
                                                ))}
                                        </td>
                                        <td data-label="Status">
                                            <div style={{ display: 'flex', flexWrap: 'wrap', gap: '4px' }}>
                                                <StatusChip status={v.status} />
                                                {v.flaggedPreviousDay && (
                                                    <StatusChip
                                                        status="WARNING"
                                                        label="Open from previous day"
                                                    />
                                                )}
                                            </div>
                                        </td>
                                        <td data-label="Actions" className="col-actions">
                                            <div className="row-actions">
                                                {isInside && (
                                                    <button
                                                        type="button"
                                                        className="btn btn-sm btn-primary"
                                                        disabled={timingOutId === v.id}
                                                        onClick={() =>
                                                            void handleTimeOut(v.id, v.visitorName)
                                                        }
                                                    >
                                                        <LogOut size={14} aria-hidden="true" />
                                                        <span>
                                                            {timingOutId === v.id
                                                                ? 'Timing out…'
                                                                : 'Time out'}
                                                        </span>
                                                    </button>
                                                )}
                                                <button
                                                    type="button"
                                                    className="btn btn-sm btn-secondary"
                                                    onClick={() => openDetailModal(v.id)}
                                                    aria-label={`View details for ${v.visitorName}`}
                                                >
                                                    <Eye size={14} aria-hidden="true" />
                                                    <span>Details</span>
                                                </button>
                                            </div>
                                        </td>
                                    </tr>
                                );
                            })}
                        </tbody>
                    </ResponsiveTable>

                    {visitorsPage && (
                        <Pagination
                            page={visitorsPage.page}
                            totalPages={visitorsPage.totalPages}
                            totalElements={visitorsPage.totalElements}
                            size={visitorsPage.size}
                            onPageChange={setPage}
                        />
                    )}
                </>
            )}

            <VisitorCheckInModal
                open={recordOpen}
                sessionKey={recordSession}
                activeTenants={activeTenants}
                onClose={() => setRecordOpen(false)}
                onAllowed={(visitorName) => {
                    setRecordOpen(false);
                    setBanner({ variant: 'success', message: `Visitor recorded (${visitorName}).` });
                    setPage(0);
                    reloadVisitors();
                }}
                onDenied={() => reloadVisitors()}
            />

            <VisitorDetailModal
                visitor={detailVisitor}
                loading={detailLoading}
                error={detailError}
                activeTenants={activeTenants}
                isLandlord={isLandlord}
                onClose={closeDetailModal}
                onUpdated={(updated) => {
                    setDetailVisitor(updated);
                    setBanner({ variant: 'success', message: 'Visitor log updated.' });
                    reloadVisitors();
                }}
                onDelete={(target) => setDeleteTarget(target)}
            />

            <ConfirmDialog
                open={Boolean(deleteTarget)}
                onClose={() => setDeleteTarget(null)}
                onConfirm={handleConfirmDelete}
                title="Delete visitor record"
                message={
                    deleteTarget
                        ? `Delete the visitor log entry for ${deleteTarget.visitorName}? This action cannot be undone.`
                        : ''
                }
                confirmLabel="Delete record"
                variant="danger"
                loading={deleting}
            />
        </AppShell>
    );
}
