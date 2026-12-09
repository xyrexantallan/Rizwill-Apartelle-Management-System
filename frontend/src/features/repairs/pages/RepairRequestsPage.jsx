import { useEffect, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { CheckCircle2, Eye, Plus, RotateCcw, Search, Wrench } from 'lucide-react';
import { ApiError, apiDelete, apiGet, buildQueryString } from '../../../shared/api/client';
import {
    AlertBanner,
    AppShell,
    ConfirmDialog,
    EmptyState,
    KeyTag,
    LoadingState,
    Pagination,
    PesoAmount,
    ResponsiveTable,
    StatusChip,
} from '../../../shared/components';
import { RepairDetailModal } from '../components/RepairDetailModal';
import { RepairFormModal } from '../components/RepairFormModal';
import { CompleteRepairModal, DispatchRepairModal } from '../components/RepairWorkflowModals';
import { useAuth } from '../../../shared/context/useAuth';
import '../../../styles/pages-money.css';
import { formatPeso, formatPhDate, getTodayPhIso } from '../../../shared/utils/format';
import {
    REPAIR_CATEGORY_LABELS,
    REPAIR_PRIORITIES,
    REPAIR_PRIORITY_LABELS,
    REPAIR_STATUSES,
    REPAIR_STATUS_LABELS,
    ROOM_STATUS_LABELS,
    formatMonthLabel,
    getCurrentPhMonth,
    getRoomStatusSafe,
    pluralize,
} from '../utils/repairHelpers';

const PAGE_SIZE = 15;

export function RepairRequestsPage() {
    const { isLandlord, user } = useAuth();
    const [searchParams, setSearchParams] = useSearchParams();
    const [repairsPage, setRepairsPage] = useState(null);
    const [summary, setSummary] = useState(null);
    const [rooms, setRooms] = useState([]);
    const [loading, setLoading] = useState(true);
    const [loadError, setLoadError] = useState(null);
    const [banner, setBanner] = useState(null);

    const initialStatus = searchParams.get('status') ?? '';
    const initialRoomId = searchParams.get('roomId') ?? '';
    const [summaryMonth, setSummaryMonth] = useState(() => getCurrentPhMonth());
    const [searchInput, setSearchInput] = useState('');
    const [searchQuery, setSearchQuery] = useState('');
    const [statusFilter, setStatusFilter] = useState(
        REPAIR_STATUSES.includes(initialStatus) ? initialStatus : ''
    );
    const [roomFilter, setRoomFilter] = useState(initialRoomId);
    const [priorityFilter, setPriorityFilter] = useState('');
    const [dateFromFilter, setDateFromFilter] = useState('');
    const [dateToFilter, setDateToFilter] = useState('');
    const [page, setPage] = useState(0);
    const [refreshTick, setRefreshTick] = useState(0);

    const [formMode, setFormMode] = useState(null);
    const [activeRepair, setActiveRepair] = useState(null);
    const [detailRepair, setDetailRepair] = useState(null);
    const [detailLoading, setDetailLoading] = useState(false);
    const [detailError, setDetailError] = useState(null);
    const detailReqRef = useRef(0);
    const [dispatchTarget, setDispatchTarget] = useState(null);
    const [completeTarget, setCompleteTarget] = useState(null);
    const [deleteTarget, setDeleteTarget] = useState(null);
    const [deleting, setDeleting] = useState(false);
    const deletingRef = useRef(false);

    const todayIso = getTodayPhIso();

    const newParam = searchParams.get('new');
    useEffect(() => {
        if (newParam !== '1') return;
        let cancelled = false;
        void Promise.resolve().then(() => {
            if (cancelled) return;
            setFormMode('create');
            setActiveRepair(null);
            setSearchParams(
                (prev) => {
                    const next = new URLSearchParams(prev);
                    next.delete('new');
                    return next;
                },
                { replace: true }
            );
        });
        return () => {
            cancelled = true;
        };
    }, [newParam, setSearchParams]);

    useEffect(() => {
        let cancelled = false;
        apiGet('/rooms/all')
            .then((list) => {
                if (!cancelled) setRooms(list);
            })
            .catch(() => {});
        return () => {
            cancelled = true;
        };
    }, [refreshTick]);

    useEffect(() => {
        let cancelled = false;
        const qs = buildQueryString({
            status: statusFilter || undefined,
            roomId: roomFilter || undefined,
            priority: priorityFilter || undefined,
            dateFrom: dateFromFilter || undefined,
            dateTo: dateToFilter || undefined,
            search: searchQuery || undefined,
            page,
            size: PAGE_SIZE,
        });
        const summaryQs = buildQueryString({ month: summaryMonth || undefined });
        Promise.all([apiGet(`/repairs${qs}`), apiGet(`/repairs/summary${summaryQs}`)])
            .then(([paged, summaryData]) => {
                if (cancelled) return;
                setRepairsPage(paged);
                setSummary(summaryData);
                setLoadError(null);
            })
            .catch((err) => {
                if (cancelled) return;
                setLoadError(
                    err instanceof ApiError ? err.message : 'Unable to load repair requests right now.'
                );
            })
            .finally(() => {
                if (!cancelled) setLoading(false);
            });
        return () => {
            cancelled = true;
        };
    }, [
        statusFilter,
        roomFilter,
        priorityFilter,
        dateFromFilter,
        dateToFilter,
        searchQuery,
        page,
        summaryMonth,
        refreshTick,
    ]);

    const reloadAll = () => {
        setLoading(true);
        setRefreshTick((t) => t + 1);
    };

    const hasFilters = Boolean(
        searchQuery || statusFilter || roomFilter || priorityFilter || dateFromFilter || dateToFilter
    );

    const handleFilterSubmit = (event) => {
        event.preventDefault();
        setPage(0);
        setSearchQuery(searchInput.trim());
    };

    const handleClearFilters = () => {
        setSearchInput('');
        setSearchQuery('');
        setStatusFilter('');
        setRoomFilter('');
        setPriorityFilter('');
        setDateFromFilter('');
        setDateToFilter('');
        setPage(0);
    };

    const openDetailModal = (repair) => {
        const reqId = ++detailReqRef.current;
        setDetailRepair(repair);
        setDetailLoading(true);
        setDetailError(null);
        apiGet(`/repairs/${repair.id}`)
            .then((fresh) => {
                if (detailReqRef.current === reqId) setDetailRepair(fresh);
            })
            .catch((err) => {
                if (detailReqRef.current === reqId) {
                    setDetailError(
                        err instanceof ApiError
                            ? err.message
                            : 'Unable to load full repair details right now.'
                    );
                }
            })
            .finally(() => {
                if (detailReqRef.current === reqId) setDetailLoading(false);
            });
    };

    const closeDetailModal = () => {
        detailReqRef.current += 1;
        setDetailRepair(null);
        setDetailLoading(false);
        setDetailError(null);
    };

    const handleFormSaved = (saved, mode) => {
        setFormMode(null);
        setActiveRepair(null);
        if (mode === 'edit') {
            const suffix =
                saved.status === 'APPROVED'
                    ? ' (approved automatically under the current limit).'
                    : '.';
            setBanner({ variant: 'success', message: `Repair request updated${suffix}` });
        } else {
            const suffix =
                saved.status === 'APPROVED'
                    ? ' — approved automatically.'
                    : ' — waiting for Landlord approval.';
            setBanner({ variant: 'success', message: `Repair request submitted${suffix}` });
        }
        if (detailRepair && saved.id === detailRepair.id) {
            setDetailRepair(saved);
        }
        reloadAll();
    };

    const handleDispatched = (updated) => {
        setDispatchTarget(null);
        if (detailRepair && detailRepair.id === updated.id) {
            setDetailRepair(updated);
        }
        setBanner({ variant: 'success', message: `Repairer dispatched (${updated.repairerName}).` });
        reloadAll();
    };

    const handleCompleted = (updated) => {
        setCompleteTarget(null);
        if (detailRepair && detailRepair.id === updated.id) {
            setDetailRepair(updated);
        }
        setBanner({ variant: 'success', message: `Repair marked done for Room ${updated.roomNumber}.` });
        reloadAll();
    };

    const handleConfirmDelete = async () => {
        if (!deleteTarget || deletingRef.current) return;
        deletingRef.current = true;
        setDeleting(true);
        try {
            const deletedRoom = deleteTarget.roomNumber;
            const deletedId = deleteTarget.id;
            await apiDelete(`/repairs/${deletedId}`);
            setDeleteTarget(null);
            if (detailRepair && detailRepair.id === deletedId) closeDetailModal();
            setBanner({ variant: 'success', message: `Repair request deleted for Room ${deletedRoom}.` });
            reloadAll();
        } catch (err) {
            setDeleteTarget(null);
            setBanner({
                variant: 'error',
                message: err instanceof ApiError ? err.message : 'Unable to delete repair request.',
            });
        } finally {
            deletingRef.current = false;
            setDeleting(false);
        }
    };

    const autoApproveLimit = summary?.autoApproveLimit ?? 500;
    const caretakerOverrunPercent = summary?.caretakerOverrunPercent ?? 20;
    const canModifyRepair = (repair) => Boolean(repair && (isLandlord || repair.reportedById === user?.id));
    const items = repairsPage?.content ?? [];

    return (
        <AppShell
            title="Repair requests"
            subtitle="Report room problems and follow each one until it is fixed"
            headerActions={
                <button
                    type="button"
                    className="btn btn-sm btn-primary"
                    onClick={() => {
                        setActiveRepair(null);
                        setFormMode('create');
                    }}
                >
                    <Plus size={15} aria-hidden="true" />
                    <span>New request</span>
                </button>
            }
        >
            {banner && (
                <AlertBanner
                    variant={banner.variant}
                    message={banner.message}
                    onDismiss={() => setBanner(null)}
                />
            )}

            {loadError && (
                <AlertBanner
                    variant="error"
                    title="Could not load repair requests"
                    message={loadError}
                    primaryAction={{ label: 'Retry', onClick: reloadAll }}
                />
            )}

            <section aria-label="Repair ledger summary">
                <div className="ledger-toolbar-row">
                    <div style={{ display: 'flex', flexDirection: 'column', gap: '4px' }}>
                        {summary ? (
                            <>
                                <p className="ledger-summary-line">
                                    <strong>{pluralize(summary.pendingApprovalsCount, 'pending approval')}</strong>
                                    {' · '}
                                    <strong>{pluralize(summary.openRequestsCount, 'open request')}</strong>
                                    {' · '}
                                    <strong>
                                        <PesoAmount amount={summary.monthlyRepairCost} />
                                    </strong>{' '}
                                    spent in {formatMonthLabel(summary.month)}
                                </p>
                                <div className="text-sm text-muted">
                                    Requests up to <PesoAmount amount={summary.autoApproveLimit} /> are
                                    approved automatically.
                                </div>
                            </>
                        ) : (
                            <p className="ledger-summary-line">Loading repair ledger summary…</p>
                        )}
                    </div>

                    <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                        <label
                            htmlFor="repairs-spend-month"
                            className="text-sm text-muted"
                            style={{ fontWeight: 600 }}
                        >
                            Spend month
                        </label>
                        <input
                            id="repairs-spend-month"
                            type="month"
                            className="form-input money-month-input"
                            value={summaryMonth}
                            onChange={(e) => {
                                if (e.target.value) setSummaryMonth(e.target.value);
                            }}
                        />
                    </div>
                </div>
            </section>

            <search>
                <form
                    className="filter-bar"
                    onSubmit={handleFilterSubmit}
                    aria-label="Filter repair requests"
                >
                    <div className="filter-field filter-field--search">
                        <label htmlFor="repairs-search">Search</label>
                        <div className="filter-search-group">
                            <input
                                id="repairs-search"
                                type="search"
                                className="form-input"
                                value={searchInput}
                                onChange={(e) => setSearchInput(e.target.value)}
                                placeholder="Room, issue, repairer, or reporter"
                            />
                            <button
                                type="submit"
                                className="btn btn-secondary"
                                aria-label="Search repair requests"
                            >
                                <Search size={16} aria-hidden="true" />
                            </button>
                        </div>
                    </div>

                    <div className="filter-field">
                        <label htmlFor="repairs-status">Status</label>
                        <select
                            id="repairs-status"
                            className="form-select"
                            value={statusFilter}
                            onChange={(e) => {
                                setStatusFilter(e.target.value);
                                setPage(0);
                            }}
                        >
                            <option value="">All statuses</option>
                            {REPAIR_STATUSES.map((st) => (
                                <option key={st} value={st}>
                                    {REPAIR_STATUS_LABELS[st]}
                                </option>
                            ))}
                        </select>
                    </div>

                    <div className="filter-field">
                        <label htmlFor="repairs-room">Room</label>
                        <select
                            id="repairs-room"
                            className="form-select"
                            value={roomFilter}
                            onChange={(e) => {
                                setRoomFilter(e.target.value);
                                setPage(0);
                            }}
                        >
                            <option value="">All rooms</option>
                            {rooms.map((rm) => (
                                <option key={rm.id} value={String(rm.id)}>
                                    Room {rm.roomNumber} ({ROOM_STATUS_LABELS[rm.status]})
                                </option>
                            ))}
                        </select>
                    </div>

                    <div className="filter-field">
                        <label htmlFor="repairs-priority">Priority</label>
                        <select
                            id="repairs-priority"
                            className="form-select"
                            value={priorityFilter}
                            onChange={(e) => {
                                setPriorityFilter(e.target.value);
                                setPage(0);
                            }}
                        >
                            <option value="">All priorities</option>
                            {REPAIR_PRIORITIES.map((p) => (
                                <option key={p} value={p}>
                                    {REPAIR_PRIORITY_LABELS[p]}
                                </option>
                            ))}
                        </select>
                    </div>

                    <div className="filter-field">
                        <label htmlFor="repairs-from">Reported from</label>
                        <input
                            id="repairs-from"
                            type="date"
                            className="form-input"
                            value={dateFromFilter}
                            max={dateToFilter || todayIso}
                            onChange={(e) => {
                                setDateFromFilter(e.target.value);
                                setPage(0);
                            }}
                        />
                    </div>

                    <div className="filter-field">
                        <label htmlFor="repairs-to">Reported to</label>
                        <input
                            id="repairs-to"
                            type="date"
                            className="form-input"
                            value={dateToFilter}
                            min={dateFromFilter || undefined}
                            max={todayIso}
                            onChange={(e) => {
                                setDateToFilter(e.target.value);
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
                                <RotateCcw size={16} aria-hidden="true" />
                                <span>Clear</span>
                            </button>
                        </div>
                    )}
                </form>
            </search>

            {loading && !repairsPage ? (
                <LoadingState label="Loading repair requests" />
            ) : items.length === 0 ? (
                loadError ? null : (
                    <EmptyState
                        title={hasFilters ? 'No matching repair requests' : 'No repair requests yet'}
                        description={
                            hasFilters
                                ? 'Try a different search or clear the filters.'
                                : 'Nothing is broken, or nothing has been reported. New requests will appear here.'
                        }
                        icon={<Wrench size={32} strokeWidth={1.6} />}
                        action={
                            hasFilters ? (
                                <button
                                    type="button"
                                    className="btn btn-secondary"
                                    onClick={handleClearFilters}
                                >
                                    Clear filters
                                </button>
                            ) : undefined
                        }
                    />
                )
            ) : (
                <>
                    <ResponsiveTable caption="Repair requests ledger">
                        <thead>
                            <tr>
                                <th scope="col">Room</th>
                                <th scope="col">Category and issue</th>
                                <th scope="col">Priority</th>
                                <th scope="col">Reported</th>
                                <th scope="col" className="col-num">
                                    Estimated / actual
                                </th>
                                <th scope="col">Status</th>
                                <th scope="col" className="col-actions">
                                    Actions
                                </th>
                            </tr>
                        </thead>
                        <tbody>
                            {items.map((repair) => (
                                <tr key={repair.id}>
                                    <th scope="row" data-label="Room">
                                        <KeyTag
                                            roomNumber={repair.roomNumber}
                                            status={getRoomStatusSafe(repair.roomStatus)}
                                            size="sm"
                                        />
                                    </th>
                                    <td data-label="Category and issue" className="repair-issue-cell">
                                        <div style={{ display: 'flex', flexDirection: 'column', gap: '2px' }}>
                                            <span style={{ fontWeight: 600 }}>
                                                {repair.categoryLabel ||
                                                    REPAIR_CATEGORY_LABELS[repair.category]}
                                            </span>
                                            <span
                                                className="text-sm text-muted"
                                                style={{
                                                    overflow: 'hidden',
                                                    textOverflow: 'ellipsis',
                                                    display: '-webkit-box',
                                                    WebkitLineClamp: 2,
                                                    WebkitBoxOrient: 'vertical',
                                                }}
                                            >
                                                {repair.description}
                                            </span>
                                            {repair.repairerName && (
                                                <span className="text-sm text-muted">
                                                    Repairer: {repair.repairerName}
                                                </span>
                                            )}
                                        </div>
                                    </td>
                                    <td data-label="Priority">
                                        <StatusChip status={repair.priority} />
                                    </td>
                                    <td data-label="Reported" className="col-date">
                                        <div>{formatPhDate(repair.reportedDate)}</div>
                                        {repair.reportedByName && (
                                            <div className="text-sm text-muted">
                                                {repair.reportedByName}
                                            </div>
                                        )}
                                    </td>
                                    <td data-label="Estimated / actual" className="col-num">
                                        <div>
                                            <PesoAmount amount={repair.estimatedCost} />
                                        </div>
                                        {repair.actualCost != null && (
                                            <div className="text-sm text-muted">
                                                Actual: <PesoAmount amount={repair.actualCost} />
                                            </div>
                                        )}
                                    </td>
                                    <td data-label="Status">
                                        <StatusChip status={repair.status} />
                                    </td>
                                    <td data-label="Actions" className="col-actions">
                                        <div className="row-actions">
                                            {repair.status === 'APPROVED' && (
                                                <button
                                                    type="button"
                                                    className="btn btn-sm btn-primary"
                                                    onClick={() => setDispatchTarget(repair)}
                                                >
                                                    <Wrench size={14} aria-hidden="true" />
                                                    <span>Dispatch</span>
                                                </button>
                                            )}
                                            {repair.status === 'IN_PROGRESS' && (
                                                <button
                                                    type="button"
                                                    className="btn btn-sm btn-primary"
                                                    onClick={() => setCompleteTarget(repair)}
                                                >
                                                    <CheckCircle2 size={14} aria-hidden="true" />
                                                    <span>Mark done</span>
                                                </button>
                                            )}
                                            <button
                                                type="button"
                                                className="btn btn-sm btn-secondary"
                                                onClick={() => openDetailModal(repair)}
                                            >
                                                <Eye size={14} aria-hidden="true" />
                                                <span>Details</span>
                                            </button>
                                        </div>
                                    </td>
                                </tr>
                            ))}
                        </tbody>
                    </ResponsiveTable>

                    {repairsPage && (
                        <Pagination
                            page={repairsPage.page}
                            totalPages={repairsPage.totalPages}
                            totalElements={repairsPage.totalElements}
                            size={repairsPage.size}
                            onPageChange={(nextPage) => setPage(nextPage)}
                        />
                    )}
                </>
            )}

            <RepairFormModal
                mode={formMode}
                repair={activeRepair}
                rooms={rooms}
                autoApproveLimit={autoApproveLimit}
                onClose={() => {
                    setFormMode(null);
                    setActiveRepair(null);
                }}
                onSaved={handleFormSaved}
            />

            <RepairDetailModal
                repair={detailRepair}
                loading={detailLoading}
                error={detailError}
                canModify={canModifyRepair(detailRepair)}
                isLandlord={isLandlord}
                onClose={closeDetailModal}
                onEdit={(target) => {
                    closeDetailModal();
                    setActiveRepair(target);
                    setFormMode('edit');
                }}
                onDelete={(target) => setDeleteTarget(target)}
            />

            <DispatchRepairModal
                repair={dispatchTarget}
                onClose={() => setDispatchTarget(null)}
                onDispatched={handleDispatched}
            />

            <CompleteRepairModal
                repair={completeTarget}
                isLandlord={isLandlord}
                caretakerOverrunPercent={caretakerOverrunPercent}
                onClose={() => setCompleteTarget(null)}
                onCompleted={handleCompleted}
            />

            <ConfirmDialog
                open={deleteTarget !== null}
                onClose={() => setDeleteTarget(null)}
                onConfirm={handleConfirmDelete}
                title="Delete repair request"
                message={
                    deleteTarget
                        ? `Permanently delete this pending ${deleteTarget.categoryLabel} request for Room ${deleteTarget.roomNumber} (${formatPeso(deleteTarget.estimatedCost)})? This action cannot be undone.`
                        : ''
                }
                confirmLabel="Delete request"
                cancelLabel="Keep request"
                variant="danger"
                loading={deleting}
            />
        </AppShell>
    );
}
