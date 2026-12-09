import { useCallback, useEffect, useRef, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { Pencil, Plus, Receipt, RotateCcw, Search, Trash2 } from 'lucide-react';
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
import { CollectionHandoverStrip } from '../components/CollectionHandoverStrip';
import { EditPaymentModal } from '../components/EditPaymentModal';
import { RecordPaymentModal } from '../components/RecordPaymentModal';
import { useAuth } from '../../../shared/context/useAuth';
import '../../../styles/pages-money.css';
import { formatPeso, formatPhDate, getTodayPhIso } from '../../../shared/utils/format';
import {
    extractApiErrorMessage,
    formatBillingMonth,
    formatPaymentMethod,
    getPhMonthDateRange,
    safeRoomStatus,
} from '../utils/billingHelpers';

const PAGE_SIZE = 15;

export function PaymentsPage() {
    const { isLandlord } = useAuth();
    const navigate = useNavigate();
    const [searchParams, setSearchParams] = useSearchParams();

    const [paymentsPage, setPaymentsPage] = useState(null);
    const [tenants, setTenants] = useState([]);
    const [loading, setLoading] = useState(true);
    const [loadError, setLoadError] = useState(null);
    const [banner, setBanner] = useState(null);

    const [handoverPeriod, setHandoverPeriod] = useState('TODAY');
    const [handoverData, setHandoverData] = useState(null);
    const [handoverLoading, setHandoverLoading] = useState(true);
    const [handoverError, setHandoverError] = useState(null);

    const [pulsedPaymentId, setPulsedPaymentId] = useState(null);
    const pulseTimerRef = useRef(null);

    const [searchInput, setSearchInput] = useState('');
    const [searchQuery, setSearchQuery] = useState('');
    const [tenantFilter, setTenantFilter] = useState('');
    const [refInput, setRefInput] = useState('');
    const [refFilter, setRefFilter] = useState('');
    const [methodFilter, setMethodFilter] = useState('');
    const [page, setPage] = useState(0);
    const [refreshTick, setRefreshTick] = useState(0);

    const [recordOpen, setRecordOpen] = useState(false);
    const [recordPreselectId, setRecordPreselectId] = useState(null);
    const [recordSession, setRecordSession] = useState(0);
    const [editTarget, setEditTarget] = useState(null);
    const [deleteTarget, setDeleteTarget] = useState(null);
    const [deleting, setDeleting] = useState(false);

    const triggerStampPulse = useCallback((paymentId) => {
        if (pulseTimerRef.current !== null) {
            window.clearTimeout(pulseTimerRef.current);
        }
        setPulsedPaymentId(null);
        window.requestAnimationFrame(() => {
            setPulsedPaymentId(paymentId);
            pulseTimerRef.current = window.setTimeout(() => {
                setPulsedPaymentId(null);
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
        let range = {};
        if (handoverPeriod === 'TODAY') {
            const today = getTodayPhIso();
            range = { dateFrom: today, dateTo: today };
        } else if (handoverPeriod === 'MONTH') {
            range = getPhMonthDateRange();
        }
        const qs = buildQueryString(range);
        apiGet(`/payments/collection-summary${qs}`)
            .then((res) => {
                if (!cancelled) {
                    setHandoverData(res);
                    setHandoverError(null);
                }
            })
            .catch((err) => {
                if (!cancelled) {
                    setHandoverError(
                        extractApiErrorMessage(err, 'Unable to load collection summary.')
                    );
                }
            })
            .finally(() => {
                if (!cancelled) setHandoverLoading(false);
            });
        return () => {
            cancelled = true;
        };
    }, [handoverPeriod, refreshTick]);

    const openRecordModal = useCallback((preselectBillId) => {
        setRecordPreselectId(preselectBillId ?? null);
        setRecordSession((k) => k + 1);
        setRecordOpen(true);
    }, []);

    const newParam = searchParams.get('new');
    const billIdParam = searchParams.get('billId');
    useEffect(() => {
        if (newParam !== '1' && !billIdParam) return;
        let cancelled = false;
        const requestedBillId = billIdParam;
        void Promise.resolve().then(() => {
            if (cancelled) return;
            openRecordModal(requestedBillId);
            setSearchParams(
                (prev) => {
                    const next = new URLSearchParams(prev);
                    next.delete('new');
                    next.delete('billId');
                    return next;
                },
                { replace: true }
            );
        });
        return () => {
            cancelled = true;
        };
    }, [newParam, billIdParam, openRecordModal, setSearchParams]);

    useEffect(() => {
        let cancelled = false;
        const qs = buildQueryString({
            tenantId: tenantFilter || undefined,
            referenceNumber: refFilter.trim() || undefined,
            method: methodFilter || undefined,
            search: searchQuery.trim() || undefined,
            page,
            size: PAGE_SIZE,
        });
        apiGet(`/payments${qs}`)
            .then((res) => {
                if (!cancelled) {
                    setPaymentsPage(res);
                    setLoadError(null);
                }
            })
            .catch((err) => {
                if (!cancelled) {
                    setLoadError(extractApiErrorMessage(err, 'Unable to load payments.'));
                }
            })
            .finally(() => {
                if (!cancelled) setLoading(false);
            });
        return () => {
            cancelled = true;
        };
    }, [tenantFilter, refFilter, methodFilter, searchQuery, page, refreshTick]);

    const handleFilterSubmit = (e) => {
        e.preventDefault();
        setPage(0);
        setSearchQuery(searchInput);
        setRefFilter(refInput);
    };

    const hasActiveFilters = Boolean(
        searchInput || searchQuery || tenantFilter || refInput || refFilter || methodFilter
    );

    const clearFilters = () => {
        setSearchInput('');
        setSearchQuery('');
        setTenantFilter('');
        setRefInput('');
        setRefFilter('');
        setMethodFilter('');
        setPage(0);
    };

    const handleRecordSuccess = (created) => {
        setRecordOpen(false);
        setBanner({
            variant: 'success',
            title: 'Payment recorded',
            message: `Receipt ${created.receiptNumber} · ${formatPeso(created.amount)} received from ${created.tenantName}.`,
            receiptId: created.id,
            updatedStatus: created.billStatus,
        });
        triggerStampPulse(created.id);
        setPage(0);
        setRefreshTick((t) => t + 1);
    };

    const handleEditSaved = (updated) => {
        setEditTarget(null);
        setBanner({
            variant: 'success',
            title: 'Payment updated',
            message: `Updated receipt ${updated.receiptNumber} (${formatPeso(updated.amount)}).`,
            receiptId: updated.id,
            updatedStatus: updated.billStatus,
        });
        triggerStampPulse(updated.id);
        setRefreshTick((t) => t + 1);
    };

    const handleConfirmDelete = async () => {
        if (!deleteTarget) return;
        setDeleting(true);
        try {
            await apiDelete(`/payments/${deleteTarget.id}`);
            const receiptNo = deleteTarget.receiptNumber;
            setDeleteTarget(null);
            setBanner({
                variant: 'success',
                title: 'Payment deleted',
                message: `Deleted payment ${receiptNo} and recalculated the bill balance.`,
            });
            setRefreshTick((t) => t + 1);
        } catch (err) {
            setDeleteTarget(null);
            setBanner({
                variant: 'error',
                title: 'Cannot delete payment',
                message: extractApiErrorMessage(err, 'Could not delete payment.'),
            });
        } finally {
            setDeleting(false);
        }
    };

    const payments = paymentsPage?.content ?? [];

    return (
        <AppShell
            title="Payments"
            subtitle="Money received from tenants, newest first"
            headerActions={
                <button
                    type="button"
                    className="btn btn-primary money-touch-target"
                    onClick={() => openRecordModal()}
                >
                    <Plus size={16} aria-hidden="true" />
                    <span>Record payment</span>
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
                >
                    {banner.updatedStatus && (
                        <div style={{ marginBlockStart: 'var(--space-1)' }}>
                            <span className="text-sm text-muted">Updated bill status: </span>
                            <StatusChip status={banner.updatedStatus} stampPulse />
                        </div>
                    )}
                </AlertBanner>
            )}

            {loadError && (
                <AlertBanner
                    variant="error"
                    title="Could not load payments"
                    message={loadError}
                    primaryAction={{
                        label: 'Try again',
                        onClick: () => setRefreshTick((t) => t + 1),
                    }}
                />
            )}

            <CollectionHandoverStrip
                period={handoverPeriod}
                onPeriodChange={setHandoverPeriod}
                data={handoverData}
                loading={handoverLoading}
                error={handoverError}
            />

            <search>
                <form className="filter-bar" onSubmit={handleFilterSubmit}>
                    <div className="filter-field filter-field--search">
                        <label htmlFor="payments-search">Search</label>
                        <div className="filter-search-group">
                            <input
                                id="payments-search"
                                type="search"
                                className="form-input"
                                placeholder="Receipt no., tenant, or room"
                                value={searchInput}
                                onChange={(e) => setSearchInput(e.target.value)}
                            />
                            <button
                                type="submit"
                                className="btn btn-secondary"
                                aria-label="Search payments"
                            >
                                <Search size={16} aria-hidden="true" />
                            </button>
                        </div>
                    </div>

                    <div className="filter-field">
                        <label htmlFor="payments-filter-tenant">Tenant</label>
                        <select
                            id="payments-filter-tenant"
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
                                </option>
                            ))}
                        </select>
                    </div>

                    <div className="filter-field">
                        <label htmlFor="payments-filter-ref">Reference number</label>
                        <input
                            id="payments-filter-ref"
                            type="text"
                            className="form-input tabular-nums"
                            placeholder="GCash / Bank ref"
                            value={refInput}
                            onChange={(e) => setRefInput(e.target.value)}
                        />
                    </div>

                    <div className="filter-field">
                        <label htmlFor="payments-filter-method">Method</label>
                        <select
                            id="payments-filter-method"
                            className="form-select"
                            value={methodFilter}
                            onChange={(e) => {
                                setMethodFilter(e.target.value);
                                setPage(0);
                            }}
                        >
                            <option value="">All methods</option>
                            <option value="CASH">Cash</option>
                            <option value="GCASH">GCash</option>
                            <option value="BANK_TRANSFER">Bank transfer</option>
                        </select>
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

            {paymentsPage && (
                <div className="ledger-toolbar-row">
                    <p className="ledger-summary-line">
                        <strong>{paymentsPage.totalElements}</strong>{' '}
                        {paymentsPage.totalElements === 1 ? 'payment' : 'payments'} recorded
                    </p>
                </div>
            )}

            {loading && !paymentsPage ? (
                <LoadingState label="Loading payment ledger" />
            ) : payments.length === 0 ? (
                loadError ? null : (
                    <EmptyState
                        title={hasActiveFilters ? 'No matching payments' : 'No payments yet'}
                        description={
                            hasActiveFilters
                                ? 'Try a different name or clear the filters.'
                                : 'Payments you record will show up here with their receipts.'
                        }
                        action={
                            hasActiveFilters ? (
                                <button
                                    type="button"
                                    className="btn btn-secondary"
                                    onClick={clearFilters}
                                >
                                    Clear filters
                                </button>
                            ) : undefined
                        }
                    />
                )
            ) : (
                <>
                    <ResponsiveTable caption="Recorded tenant payments">
                        <thead>
                            <tr>
                                <th scope="col" className="col-date">
                                    Date
                                </th>
                                <th scope="col">Tenant</th>
                                <th scope="col">Room</th>
                                <th scope="col" className="col-num">
                                    Amount
                                </th>
                                <th scope="col">Method and reference</th>
                                <th scope="col">Bill</th>
                                <th scope="col">Receipt no.</th>
                                <th scope="col">Recorded by</th>
                                <th scope="col" className="col-actions">
                                    Actions
                                </th>
                            </tr>
                        </thead>
                        <tbody>
                            {payments.map((payment) => (
                                <tr key={payment.id}>
                                    <td data-label="Date" className="col-date">
                                        {formatPhDate(payment.paymentDate)}
                                    </td>
                                    <td data-label="Tenant">
                                        <strong>{payment.tenantName}</strong>
                                    </td>
                                    <td data-label="Room">
                                        {payment.roomNumber ? (
                                            <KeyTag
                                                roomNumber={payment.roomNumber}
                                                status={safeRoomStatus(payment.roomStatus)}
                                                size="sm"
                                            />
                                        ) : (
                                            <span className="text-muted">—</span>
                                        )}
                                    </td>
                                    <td data-label="Amount" className="col-num">
                                        <PesoAmount amount={payment.amount} />
                                    </td>
                                    <td data-label="Method and reference">
                                        <div>{formatPaymentMethod(payment.method)}</div>
                                        {payment.referenceNumber && (
                                            <div className="text-sm text-muted tabular-nums">
                                                {payment.referenceNumber}
                                            </div>
                                        )}
                                    </td>
                                    <td data-label="Bill">
                                        <div>{formatBillingMonth(payment.billingMonth, true)}</div>
                                        {payment.onVoidedBill ? (
                                            <StatusChip status="VOIDED" label="On voided bill" />
                                        ) : payment.billStatus ? (
                                            <StatusChip
                                                status={payment.billStatus}
                                                stampPulse={pulsedPaymentId === payment.id}
                                            />
                                        ) : null}
                                    </td>
                                    <td data-label="Receipt no." className="tabular-nums">
                                        {payment.receiptNumber}
                                    </td>
                                    <td data-label="Recorded by">{payment.recordedByName ?? '—'}</td>
                                    <td data-label="Actions" className="col-actions">
                                        <div className="row-actions">
                                            <Link
                                                to={`/payments/${payment.id}/receipt`}
                                                className="btn btn-sm btn-secondary"
                                            >
                                                <Receipt size={14} aria-hidden="true" />
                                                <span>View receipt</span>
                                            </Link>
                                            {isLandlord && (
                                                <>
                                                    {!payment.onVoidedBill && (
                                                        <button
                                                            type="button"
                                                            className="btn btn-sm btn-secondary"
                                                            onClick={() => setEditTarget(payment)}
                                                            aria-label={`Edit payment ${payment.receiptNumber}`}
                                                        >
                                                            <Pencil size={14} aria-hidden="true" />
                                                            <span>Edit</span>
                                                        </button>
                                                    )}
                                                    <button
                                                        type="button"
                                                        className="btn btn-sm btn-danger-outline"
                                                        onClick={() => setDeleteTarget(payment)}
                                                        aria-label={`Delete payment ${payment.receiptNumber}`}
                                                    >
                                                        <Trash2 size={14} aria-hidden="true" />
                                                        <span>Delete</span>
                                                    </button>
                                                </>
                                            )}
                                        </div>
                                    </td>
                                </tr>
                            ))}
                        </tbody>
                    </ResponsiveTable>

                    {paymentsPage && (
                        <Pagination
                            page={paymentsPage.page}
                            totalPages={paymentsPage.totalPages}
                            totalElements={paymentsPage.totalElements}
                            size={paymentsPage.size}
                            onPageChange={(nextPage) => setPage(nextPage)}
                        />
                    )}
                </>
            )}

            <RecordPaymentModal
                open={recordOpen}
                preselectBillId={recordPreselectId}
                sessionKey={recordSession}
                onClose={() => setRecordOpen(false)}
                onSuccess={handleRecordSuccess}
            />

            <EditPaymentModal
                payment={editTarget}
                onClose={() => setEditTarget(null)}
                onSaved={handleEditSaved}
            />

            <ConfirmDialog
                open={deleteTarget !== null}
                onClose={() => setDeleteTarget(null)}
                onConfirm={handleConfirmDelete}
                title="Delete payment"
                message={
                    deleteTarget
                        ? `Delete payment ${deleteTarget.receiptNumber} (${formatPeso(deleteTarget.amount)} from ${deleteTarget.tenantName})? The associated bill balance and status will be recalculated.`
                        : ''
                }
                confirmLabel="Delete payment"
                variant="danger"
                loading={deleting}
            />
        </AppShell>
    );
}

export default PaymentsPage;
