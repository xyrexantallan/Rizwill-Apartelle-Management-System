import { useCallback, useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { CreditCard, Eye, Plus, RotateCcw, Search } from 'lucide-react';
import '../../../styles/pages-money.css';
import { apiDelete, apiGet, buildQueryString } from '../../../shared/api/client';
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
import { BillDetailModal } from '../components/BillDetailModal';
import { BillFormModal } from '../components/BillFormModal';
import { RecordPaymentModal } from '../components/RecordPaymentModal';
import { VoidBillModal } from '../components/VoidBillModal';
import { useAuth } from '../../../shared/context/useAuth';
import { formatPeso, formatPhDate } from '../../../shared/utils/format';
import {
    extractApiErrorMessage,
    formatBillingMonth,
    safeRoomStatus,
} from '../utils/billingHelpers';

const PAGE_SIZE = 15;

export function BillingPage() {
    const { isLandlord } = useAuth();
    const navigate = useNavigate();

    const [billsPage, setBillsPage] = useState(null);
    const [tenants, setTenants] = useState([]);
    const [loading, setLoading] = useState(true);
    const [loadError, setLoadError] = useState(null);
    const [banner, setBanner] = useState(null);

    const [pulsedBillId, setPulsedBillId] = useState(null);
    const pulseTimerRef = useRef(null);

    const [searchInput, setSearchInput] = useState('');
    const [searchQuery, setSearchQuery] = useState('');
    const [tenantFilter, setTenantFilter] = useState('');
    const [statusFilter, setStatusFilter] = useState('');
    const [monthFilter, setMonthFilter] = useState('');
    const [page, setPage] = useState(0);
    const [refreshTick, setRefreshTick] = useState(0);

    const [billModalMode, setBillModalMode] = useState(null);
    const [editingBill, setEditingBill] = useState(null);
    const [detailBillId, setDetailBillId] = useState(null);
    const [detailData, setDetailData] = useState(null);
    const [detailLoading, setDetailLoading] = useState(false);
    const [detailError, setDetailError] = useState(null);
    const detailReqRef = useRef(0);
    const [voidTarget, setVoidTarget] = useState(null);
    const [deleteTarget, setDeleteTarget] = useState(null);
    const [deleting, setDeleting] = useState(false);
    const [quickPayTarget, setQuickPayTarget] = useState(null);
    const [quickPaySession, setQuickPaySession] = useState(0);

    const triggerStampPulse = useCallback((billId) => {
        if (pulseTimerRef.current !== null) {
            window.clearTimeout(pulseTimerRef.current);
        }
        setPulsedBillId(null);
        window.requestAnimationFrame(() => {
            setPulsedBillId(billId);
            pulseTimerRef.current = window.setTimeout(() => {
                setPulsedBillId(null);
            }, 900);
        });
    }, []);

    useEffect(() => {
        return () => {
            if (pulseTimerRef.current !== null) {
                window.clearTimeout(pulseTimerRef.current);
            }
        };
    }, []);

    useEffect(() => {
        let cancelled = false;
        apiGet('/tenants/options')
            .then((res) => {
                if (!cancelled) setTenants(Array.isArray(res) ? res : []);
            })
            .catch(() => {
            });
        return () => {
            cancelled = true;
        };
    }, []);

    useEffect(() => {
        let cancelled = false;
        const qs = buildQueryString({
            tenantId: tenantFilter || undefined,
            status: statusFilter || undefined,
            billingMonth: monthFilter || undefined,
            search: searchQuery.trim() || undefined,
            page,
            size: PAGE_SIZE,
        });
        apiGet(`/bills${qs}`)
            .then((res) => {
                if (!cancelled) {
                    setBillsPage(res);
                    setLoadError(null);
                }
            })
            .catch((err) => {
                if (!cancelled) {
                    setLoadError(extractApiErrorMessage(err, 'Unable to load bills.'));
                }
            })
            .finally(() => {
                if (!cancelled) setLoading(false);
            });
        return () => {
            cancelled = true;
        };
    }, [tenantFilter, statusFilter, monthFilter, searchQuery, page, refreshTick]);

    const loadBillDetail = useCallback(async (id) => {
        const reqId = ++detailReqRef.current;
        setDetailLoading(true);
        setDetailError(null);
        try {
            const detail = await apiGet(`/bills/${id}`);
            if (detailReqRef.current !== reqId) return;
            setDetailData(detail);
        } catch (err) {
            if (detailReqRef.current !== reqId) return;
            setDetailError(extractApiErrorMessage(err, 'Unable to load bill details.'));
        } finally {
            if (detailReqRef.current === reqId) setDetailLoading(false);
        }
    }, []);

    const openBillDetail = (id) => {
        setDetailBillId(id);
        setDetailData(null);
        void loadBillDetail(id);
    };

    const closeBillDetail = () => {
        detailReqRef.current += 1;
        setDetailBillId(null);
        setDetailData(null);
        setDetailError(null);
        setDetailLoading(false);
    };

    const handleSearchSubmit = (e) => {
        e.preventDefault();
        setPage(0);
        setSearchQuery(searchInput);
    };

    const hasActiveFilters = Boolean(
        searchQuery || searchInput || tenantFilter || statusFilter || monthFilter
    );

    const clearFilters = () => {
        setSearchInput('');
        setSearchQuery('');
        setTenantFilter('');
        setStatusFilter('');
        setMonthFilter('');
        setPage(0);
    };

    const handleBillSaved = (savedBill, mode) => {
        setBillModalMode(null);
        setEditingBill(null);
        if (mode === 'create') {
            setBanner({
                variant: 'success',
                title: 'Bill created',
                message: `Bill for ${savedBill.tenantName} (${formatBillingMonth(savedBill.billingMonth)}) — ${formatPeso(savedBill.totalAmount)}.`,
            });
            setPage(0);
        } else {
            setBanner({
                variant: 'success',
                title: 'Bill updated',
                message: `Updated ${savedBill.tenantName}'s ${formatBillingMonth(savedBill.billingMonth)} bill (${formatPeso(savedBill.totalAmount)}).`,
            });
            triggerStampPulse(savedBill.id);
            if (detailBillId === savedBill.id) {
                void loadBillDetail(savedBill.id);
            }
        }
        setRefreshTick((t) => t + 1);
    };

    const handleBillVoided = (voided) => {
        setVoidTarget(null);
        setBanner({
            variant: 'success',
            title: 'Bill voided',
            message: `${voided.tenantName}'s ${formatBillingMonth(voided.billingMonth)} bill has been voided.`,
        });
        triggerStampPulse(voided.id);
        setRefreshTick((t) => t + 1);
        if (detailBillId === voided.id) {
            void loadBillDetail(voided.id);
        }
    };

    const handleConfirmDelete = async () => {
        if (!deleteTarget) return;
        setDeleting(true);
        try {
            await apiDelete(`/bills/${deleteTarget.id}`);
            const deletedId = deleteTarget.id;
            const label = `${deleteTarget.tenantName} (${formatBillingMonth(deleteTarget.billingMonth)})`;
            setDeleteTarget(null);
            if (detailBillId === deletedId) closeBillDetail();
            setBanner({
                variant: 'success',
                title: 'Bill deleted',
                message: `Removed unpaid bill for ${label}.`,
            });
            setRefreshTick((t) => t + 1);
        } catch (err) {
            setDeleteTarget(null);
            setBanner({
                variant: 'error',
                title: 'Cannot delete bill',
                message: extractApiErrorMessage(err, 'Could not delete bill.'),
            });
        } finally {
            setDeleting(false);
        }
    };

    const handleQuickPaySuccess = (created, targetBill) => {
        const targetId = targetBill?.id ?? quickPayTarget?.id;
        setQuickPayTarget(null);
        setBanner({
            variant: 'success',
            title: 'Payment recorded',
            message: `Receipt ${created.receiptNumber} · ${formatPeso(created.amount)} received from ${created.tenantName}.`,
            receiptId: created.id,
        });
        if (targetId) {
            triggerStampPulse(targetId);
            if (detailBillId === targetId) void loadBillDetail(targetId);
        }
        setRefreshTick((t) => t + 1);
    };

    const bills = billsPage?.content ?? [];

    return (
        <AppShell
            title="Billing"
            subtitle="Monthly rent and utility bills for every tenant"
            headerActions={
                <button
                    type="button"
                    className="btn btn-sm btn-primary money-touch-target"
                    onClick={() => {
                        setEditingBill(null);
                        setBillModalMode('create');
                    }}
                >
                    <Plus size={15} aria-hidden="true" />
                    <span>Create bill</span>
                </button>
            }
        >
            {banner && (
                <AlertBanner
                    variant={banner.variant}
                    title={banner.title}
                    message={banner.message}
                    primaryAction={
                        banner.receiptId
                            ? {
                                  label: 'View receipt',
                                  onClick: () => navigate(`/payments/${banner.receiptId}/receipt`),
                              }
                            : undefined
                    }
                    onDismiss={() => setBanner(null)}
                />
            )}

            {loadError && (
                <AlertBanner
                    variant="error"
                    title="Could not load bills"
                    message={loadError}
                    primaryAction={{
                        label: 'Try again',
                        onClick: () => setRefreshTick((t) => t + 1),
                    }}
                />
            )}

            <search>
                <form className="filter-bar" onSubmit={handleSearchSubmit}>
                    <div className="filter-field filter-field--search">
                        <label htmlFor="billing-search">Search</label>
                        <div className="filter-search-group">
                            <input
                                id="billing-search"
                                type="search"
                                className="form-input"
                                placeholder="Tenant, room, or month"
                                value={searchInput}
                                onChange={(e) => setSearchInput(e.target.value)}
                            />
                            <button type="submit" className="btn btn-secondary" aria-label="Search bills">
                                <Search size={16} aria-hidden="true" />
                            </button>
                        </div>
                    </div>

                    <div className="filter-field">
                        <label htmlFor="billing-filter-tenant">Tenant</label>
                        <select
                            id="billing-filter-tenant"
                            className="form-select"
                            value={tenantFilter}
                            onChange={(e) => {
                                setTenantFilter(e.target.value);
                                setPage(0);
                            }}
                        >
                            <option value="">All tenants</option>
                            {tenants.map((t) => (
                                <option key={t.id} value={t.id}>
                                    {t.fullName}
                                    {t.roomNumber ? ` (Room ${t.roomNumber})` : ''}
                                </option>
                            ))}
                        </select>
                    </div>

                    <div className="filter-field">
                        <label htmlFor="billing-filter-status">Status</label>
                        <select
                            id="billing-filter-status"
                            className="form-select"
                            value={statusFilter}
                            onChange={(e) => {
                                setStatusFilter(e.target.value);
                                setPage(0);
                            }}
                        >
                            <option value="">All statuses</option>
                            <option value="UNPAID">Unpaid</option>
                            <option value="PARTIAL">Partial</option>
                            <option value="PAID">Paid</option>
                            <option value="VOIDED">Voided</option>
                        </select>
                    </div>

                    <div className="filter-field">
                        <label htmlFor="billing-filter-month">Billing month</label>
                        <input
                            id="billing-filter-month"
                            type="month"
                            className="form-input"
                            value={monthFilter}
                            onChange={(e) => {
                                setMonthFilter(e.target.value);
                                setPage(0);
                            }}
                        />
                    </div>

                    {hasActiveFilters && (
                        <div className="button-row">
                            <button type="button" className="btn btn-secondary" onClick={clearFilters}>
                                <RotateCcw size={15} aria-hidden="true" />
                                <span>Clear</span>
                            </button>
                        </div>
                    )}
                </form>
            </search>

            {billsPage && (
                <div className="ledger-toolbar-row">
                    <p className="ledger-summary-line">
                        <strong>{billsPage.totalElements}</strong>{' '}
                        {billsPage.totalElements === 1 ? 'bill' : 'bills'} found
                        {monthFilter ? ` for ${formatBillingMonth(monthFilter)}` : ''}
                    </p>
                </div>
            )}

            {loading && !billsPage ? (
                <LoadingState label="Loading billing ledger" />
            ) : bills.length === 0 ? (
                loadError ? null : (
                    <EmptyState
                        title={hasActiveFilters ? 'No matching bills' : 'No bills yet'}
                        description={
                            hasActiveFilters
                                ? 'Try a different name or clear the filters.'
                                : 'Bills you create for tenants will be listed here.'
                        }
                        action={
                            hasActiveFilters ? (
                                <button type="button" className="btn btn-secondary" onClick={clearFilters}>
                                    Clear filters
                                </button>
                            ) : undefined
                        }
                    />
                )
            ) : (
                <>
                    <ResponsiveTable caption="Monthly tenant bills">
                        <thead>
                            <tr>
                                <th scope="col">Tenant</th>
                                <th scope="col">Room</th>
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
                                <th scope="col" className="col-actions">
                                    Actions
                                </th>
                            </tr>
                        </thead>
                        <tbody>
                            {bills.map((bill) => {
                                const canRecordPayment =
                                    bill.status === 'UNPAID' || bill.status === 'PARTIAL';
                                return (
                                    <tr key={bill.id}>
                                        <td data-label="Tenant">
                                            <strong>{bill.tenantName}</strong>
                                        </td>
                                        <td data-label="Room">
                                            {bill.roomNumber ? (
                                                <KeyTag
                                                    roomNumber={bill.roomNumber}
                                                    status={safeRoomStatus(bill.roomStatus)}
                                                    size="sm"
                                                />
                                            ) : (
                                                <span className="text-muted">—</span>
                                            )}
                                        </td>
                                        <td data-label="Billing month">
                                            <strong>{formatBillingMonth(bill.billingMonth, true)}</strong>
                                        </td>
                                        <td data-label="Due date" className="col-date">
                                            <div>{formatPhDate(bill.dueDate)}</div>
                                            {bill.overdue && (
                                                <div
                                                    className="text-sm tabular-nums"
                                                    style={{
                                                        color: 'var(--color-stamp-red)',
                                                        fontWeight: 600,
                                                    }}
                                                >
                                                    {bill.daysOverdue}d overdue
                                                </div>
                                            )}
                                        </td>
                                        <td data-label="Total" className="col-num">
                                            <PesoAmount amount={bill.totalAmount} />
                                        </td>
                                        <td data-label="Paid" className="col-num">
                                            <PesoAmount amount={bill.paidAmount} />
                                        </td>
                                        <td data-label="Balance" className="col-num">
                                            <PesoAmount amount={bill.balanceAmount} />
                                        </td>
                                        <td data-label="Status">
                                            <div
                                                style={{
                                                    display: 'inline-flex',
                                                    flexWrap: 'wrap',
                                                    gap: '4px',
                                                    alignItems: 'center',
                                                }}
                                            >
                                                <StatusChip
                                                    status={bill.status}
                                                    stampPulse={pulsedBillId === bill.id}
                                                />
                                                {bill.overdue && <StatusChip status="OVERDUE" />}
                                            </div>
                                        </td>
                                        <td data-label="Actions" className="col-actions">
                                            <div className="row-actions">
                                                {canRecordPayment && (
                                                    <button
                                                        type="button"
                                                        className="btn btn-sm btn-primary"
                                                        onClick={() => {
                                                            setQuickPayTarget(bill);
                                                            setQuickPaySession((k) => k + 1);
                                                        }}
                                                    >
                                                        <CreditCard size={14} aria-hidden="true" />
                                                        <span>Record payment</span>
                                                    </button>
                                                )}
                                                <button
                                                    type="button"
                                                    className="btn btn-sm btn-secondary"
                                                    onClick={() => openBillDetail(bill.id)}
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

                    {billsPage && (
                        <Pagination
                            page={billsPage.page}
                            totalPages={billsPage.totalPages}
                            totalElements={billsPage.totalElements}
                            size={billsPage.size}
                            onPageChange={(nextPage) => setPage(nextPage)}
                        />
                    )}
                </>
            )}

            <BillFormModal
                mode={billModalMode}
                editingBill={editingBill}
                tenants={tenants}
                onClose={() => {
                    setBillModalMode(null);
                    setEditingBill(null);
                }}
                onSaved={handleBillSaved}
            />

            <BillDetailModal
                billId={detailBillId}
                data={detailData}
                loading={detailLoading}
                error={detailError}
                isLandlord={isLandlord}
                onRetry={loadBillDetail}
                onClose={closeBillDetail}
                onEdit={(target) => {
                    closeBillDetail();
                    setEditingBill(target);
                    setBillModalMode('edit');
                }}
                onVoid={(target) => {
                    closeBillDetail();
                    setVoidTarget(target);
                }}
                onDelete={(target) => setDeleteTarget(target)}
            />

            <VoidBillModal
                bill={voidTarget}
                onClose={() => setVoidTarget(null)}
                onVoided={handleBillVoided}
            />

            <ConfirmDialog
                open={deleteTarget !== null}
                onClose={() => setDeleteTarget(null)}
                onConfirm={handleConfirmDelete}
                title="Delete bill"
                message={
                    deleteTarget
                        ? `Permanently delete the unpaid ${formatBillingMonth(deleteTarget.billingMonth)} bill for ${deleteTarget.tenantName} (${formatPeso(deleteTarget.totalAmount)})? This action cannot be undone.`
                        : ''
                }
                confirmLabel="Delete bill"
                variant="danger"
                loading={deleting}
            />

            <RecordPaymentModal
                open={quickPayTarget !== null}
                bill={quickPayTarget}
                sessionKey={quickPaySession}
                onClose={() => setQuickPayTarget(null)}
                onSuccess={handleQuickPaySuccess}
            />
        </AppShell>
    );
}

export default BillingPage;
