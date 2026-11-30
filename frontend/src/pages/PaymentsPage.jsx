import { useCallback, useEffect, useId, useMemo, useRef, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import {
    ChevronDown,
    ChevronUp,
    Download,
    Pencil,
    Plus,
    Receipt,
    RotateCcw,
    Search,
    Trash2,
} from 'lucide-react';
import {
    apiDelete,
    apiDownloadCsv,
    apiGet,
    apiPut,
    buildQueryString,
} from '../api/client';
import {
    AlertBanner,
    AppShell,
    ConfirmDialog,
    EmptyState,
    FormField,
    KeyTag,
    LoadingState,
    ModalDialog,
    Pagination,
    PaymentMethodToggle,
    PaymentReferenceField,
    PesoAmount,
    RecordPaymentModal,
    ResponsiveTable,
    StatusChip,
} from '../components';
import { useAuth } from '../context/useAuth';
import '../styles/pages-money.css';
import { formatPeso, formatPhDate, getTodayPhIso } from '../utils/format';
import {
    extractApiErrorMessage,
    extractFieldErrors,
    formatBillingMonth,
    formatPaymentMethod,
    formatRoleLabel,
    getPhMonthDateRange,
    parseRequiredMoney,
    safeRoomStatus,
    toMoneyInput,
    validatePaymentReference,
} from './billingHelpers';

const PAGE_SIZE = 15;

function validateEditForm(form, maxAllowedAmount) {
    const errors = {};
    const amount = parseRequiredMoney(form.amount);
    if (amount === null || amount <= 0) {
        errors.amount = 'Enter a payment amount greater than ₱0.00.';
    } else if (maxAllowedAmount !== null && amount > maxAllowedAmount + 0.0001) {
        errors.amount = `Amount cannot exceed ${formatPeso(maxAllowedAmount)} for this bill.`;
    }
    const refCheck = validatePaymentReference(form.method, form.referenceNumber);
    if (!refCheck.valid) {
        errors.referenceNumber = refCheck.error;
    }
    const todayPh = getTodayPhIso();
    if (!form.paymentDate) {
        errors.paymentDate = 'Payment date is required.';
    } else if (form.paymentDate > todayPh) {
        errors.paymentDate = 'Payment date cannot be in the future.';
    }
    if (!form.reason.trim()) {
        errors.reason = 'A reason is required to edit a payment.';
    } else if (form.reason.trim().length > 1000) {
        errors.reason = 'Reason must not exceed 1000 characters.';
    }
    return errors;
}

export function PaymentsPage() {
    const { isLandlord } = useAuth();
    const navigate = useNavigate();
    const [searchParams, setSearchParams] = useSearchParams();

    // List state
    const [paymentsPage, setPaymentsPage] = useState(null);
    const [tenants, setTenants] = useState([]);
    const [loading, setLoading] = useState(true);
    const [loadError, setLoadError] = useState(null);
    const [banner, setBanner] = useState(null);
    const [exportingCsv, setExportingCsv] = useState(false);

    // Collection handover strip state
    const [handoverPeriod, setHandoverPeriod] = useState('TODAY');
    const [handoverData, setHandoverData] = useState(null);
    const [handoverLoading, setHandoverLoading] = useState(true);
    const [handoverError, setHandoverError] = useState(null);
    const [staffExpanded, setStaffExpanded] = useState(false);

    // Stamp pulse on newly updated payment row
    const [pulsedPaymentId, setPulsedPaymentId] = useState(null);
    const pulseTimerRef = useRef(null);

    // Filters
    const [searchInput, setSearchInput] = useState('');
    const [searchQuery, setSearchQuery] = useState('');
    const [tenantFilter, setTenantFilter] = useState('');
    const [refInput, setRefInput] = useState('');
    const [refFilter, setRefFilter] = useState('');
    const [methodFilter, setMethodFilter] = useState('');
    const [page, setPage] = useState(0);
    const [refreshTick, setRefreshTick] = useState(0);

    // Record payment modal state
    const [recordOpen, setRecordOpen] = useState(false);
    const [recordPreselectId, setRecordPreselectId] = useState(null);
    const [recordSession, setRecordSession] = useState(0);

    // Edit payment modal state (Landlord only)
    const [editTarget, setEditTarget] = useState(null);
    const [editForm, setEditForm] = useState({
        amount: '',
        method: 'CASH',
        referenceNumber: '',
        paymentDate: getTodayPhIso(),
        notes: '',
        reason: '',
    });
    const [editTouched, setEditTouched] = useState({});
    const [editSubmitted, setEditSubmitted] = useState(false);
    const [editServerError, setEditServerError] = useState(null);
    const [editFieldErrors, setEditFieldErrors] = useState({});
    const [editRefVerify, setEditRefVerify] = useState({ checking: false, duplicate: false });
    const [savingEdit, setSavingEdit] = useState(false);
    const savingEditRef = useRef(false);

    // Delete payment ConfirmDialog state (Landlord only)
    const [deleteTarget, setDeleteTarget] = useState(null);
    const [deleting, setDeleting] = useState(false);

    // Base ID for form fields
    const uid = useId();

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

    // Load uncapped tenants list for filter dropdown
    useEffect(() => {
        let cancelled = false;
        apiGet('/tenants/options')
            .then((res) => {
                if (!cancelled) {
                    setTenants(Array.isArray(res) ? res : []);
                }
            })
            .catch(() => {
                // Non-blocking
            });
        return () => {
            cancelled = true;
        };
    }, []);

    // Load collection handover summary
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
                if (!cancelled) {
                    setHandoverLoading(false);
                }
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

    // Honor ?new=1 and ?billId=... query params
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

    // Load paginated payments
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
                if (!cancelled) {
                    setLoading(false);
                }
            });
        return () => {
            cancelled = true;
        };
    }, [tenantFilter, refFilter, methodFilter, searchQuery, page, refreshTick]);

    // Export CSV with current filters
    const handleExportCsv = async () => {
        if (exportingCsv) return;
        setExportingCsv(true);
        try {
            const qs = buildQueryString({
                tenantId: tenantFilter || undefined,
                referenceNumber: refFilter.trim() || undefined,
                method: methodFilter || undefined,
                search: searchQuery.trim() || undefined,
            });
            await apiDownloadCsv(`/payments/export.csv${qs}`, 'rizwill-payments.csv');
        } catch (err) {
            setBanner({
                variant: 'error',
                title: 'Could not export payments',
                message: extractApiErrorMessage(err, 'Unable to download payments CSV.'),
            });
        } finally {
            setExportingCsv(false);
        }
    };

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

    // Edit payment modal (Landlord only)
    const openEditModal = (payment) => {
        setEditTarget(payment);
        setEditForm({
            amount: toMoneyInput(payment.amount),
            method: payment.method,
            referenceNumber: payment.referenceNumber ?? '',
            paymentDate: payment.paymentDate,
            notes: payment.notes ?? '',
            reason: '',
        });
        setEditTouched({});
        setEditSubmitted(false);
        setEditServerError(null);
        setEditFieldErrors({});
        setEditRefVerify({ checking: false, duplicate: false });
    };

    const closeEditModal = () => {
        if (savingEdit || savingEditRef.current) return;
        setEditTarget(null);
    };

    const editMaxAllowed = useMemo(() => {
        if (!editTarget || editTarget.onVoidedBill) return null;
        if (editTarget.billBalance == null) return null;
        return Math.round((Number(editTarget.billBalance) + Number(editTarget.amount)) * 100) / 100;
    }, [editTarget]);

    const liveEditErrors = useMemo(
        () => validateEditForm(editForm, editMaxAllowed),
        [editForm, editMaxAllowed]
    );

    const visibleEditError = (field) => {
        if (editFieldErrors[field]) return editFieldErrors[field];
        if (editSubmitted || editTouched[field]) return liveEditErrors[field];
        return undefined;
    };

    const handleEditSubmit = async (e) => {
        e.preventDefault();
        if (!editTarget || savingEditRef.current) return;
        setEditSubmitted(true);
        setEditServerError(null);
        setEditFieldErrors({});

        const errs = validateEditForm(editForm, editMaxAllowed);
        if (Object.keys(errs).length > 0) return;
        if (editForm.method !== 'CASH' && editRefVerify.duplicate) return;

        const amount = parseRequiredMoney(editForm.amount);
        const payload = {
            amount,
            method: editForm.method,
            referenceNumber:
                editForm.method === 'CASH' ? null : editForm.referenceNumber.trim() || null,
            paymentDate: editForm.paymentDate,
            notes: editForm.notes.trim() || null,
            reason: editForm.reason.trim(),
        };

        savingEditRef.current = true;
        setSavingEdit(true);
        try {
            const updated = await apiPut(`/payments/${editTarget.id}`, payload);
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
        } catch (err) {
            setEditServerError(extractApiErrorMessage(err, 'Could not update payment.'));
            setEditFieldErrors(extractFieldErrors(err));
        } finally {
            savingEditRef.current = false;
            setSavingEdit(false);
        }
    };

    // Delete payment (Landlord only, requires reason)
    const handleConfirmDelete = async (reason) => {
        if (!deleteTarget) return;
        setDeleting(true);
        try {
            await apiDelete(
                `/payments/${deleteTarget.id}${buildQueryString({ reason: reason?.trim() })}`
            );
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
    const byRecorder = handoverData?.byRecorder ?? [];

    return (
        <AppShell
            title="Payments"
            subtitle="Money received from tenants, newest first"
            headerActions={
                <div className="button-row">
                    <button
                        type="button"
                        className="btn btn-secondary money-touch-target"
                        onClick={handleExportCsv}
                        disabled={exportingCsv}
                    >
                        <Download size={16} aria-hidden="true" />
                        <span>{exportingCsv ? 'Exporting…' : 'Export CSV'}</span>
                    </button>
                    <button
                        type="button"
                        className="btn btn-primary money-touch-target"
                        onClick={() => openRecordModal()}
                    >
                        <Plus size={16} aria-hidden="true" />
                        <span>Record payment</span>
                    </button>
                </div>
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

            {/* Collection handover strip */}
            <section className="handover-strip" aria-label="Collection handover">
                <div className="handover-top">
                    <div className="handover-title-group">
                        <h2 className="handover-heading">Collection handover</h2>
                        {handoverData && !handoverLoading && (
                            <span className="text-xs text-muted tabular-nums">
                                {handoverData.paymentCount}{' '}
                                {handoverData.paymentCount === 1 ? 'payment' : 'payments'}
                            </span>
                        )}
                    </div>

                    <div className="button-row" style={{ gap: 'var(--space-2)' }}>
                        <div className="view-toggle" role="group" aria-label="Handover period">
                            {[
                                { key: 'TODAY', label: 'Today' },
                                { key: 'MONTH', label: 'This month' },
                                { key: 'ALL', label: 'All dates' },
                            ].map((opt) => (
                                <button
                                    key={opt.key}
                                    type="button"
                                    className="view-toggle-btn"
                                    aria-pressed={handoverPeriod === opt.key}
                                    onClick={() => setHandoverPeriod(opt.key)}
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
                            disabled={handoverLoading || !handoverData}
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

                {handoverError ? (
                    <p className="text-sm" style={{ color: 'var(--color-stamp-red)', margin: 0 }}>
                        {handoverError}
                    </p>
                ) : handoverLoading && !handoverData ? (
                    <p className="text-sm text-muted" style={{ margin: 0 }}>
                        Loading collection summary…
                    </p>
                ) : handoverData ? (
                    <>
                        <div className="handover-figures">
                            <div className="handover-figure">
                                <span className="handover-figure-label">Cash</span>
                                <strong>
                                    <PesoAmount amount={handoverData.cashTotal} />
                                </strong>
                            </div>
                            <div className="handover-figure">
                                <span className="handover-figure-label">GCash</span>
                                <strong>
                                    <PesoAmount amount={handoverData.gcashTotal} />
                                </strong>
                            </div>
                            <div className="handover-figure">
                                <span className="handover-figure-label">Bank transfer</span>
                                <strong>
                                    <PesoAmount amount={handoverData.bankTransferTotal} />
                                </strong>
                            </div>
                            <div className="handover-figure handover-figure-total">
                                <span className="handover-figure-label">Total</span>
                                <PesoAmount amount={handoverData.activeTotal} />
                            </div>
                        </div>

                        {handoverData.voidedBillPaymentCount > 0 && (
                            <p className="text-xs text-muted tabular-nums" style={{ margin: 0 }}>
                                Excludes {handoverData.voidedBillPaymentCount}{' '}
                                {handoverData.voidedBillPaymentCount === 1
                                    ? 'payment'
                                    : 'payments'}{' '}
                                ({formatPeso(handoverData.voidedBillPaymentsTotal)}) on voided
                                bills.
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
                                                    <td
                                                        data-label="Bank transfer"
                                                        className="col-num"
                                                    >
                                                        <PesoAmount
                                                            amount={rec.bankTransferTotal}
                                                        />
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

            {/* Search & Filters */}
            <form className="filter-bar" onSubmit={handleFilterSubmit}>
                <div className="filter-field" style={{ flex: '2 1 200px' }}>
                    <label htmlFor={`${uid}-search`}>Search</label>
                    <div className="row-wrap" style={{ flexWrap: 'nowrap' }}>
                        <input
                            id={`${uid}-search`}
                            type="search"
                            className="form-input"
                            placeholder="Receipt no., tenant, room or notes"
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
                    <label htmlFor={`${uid}-filter-tenant`}>Tenant</label>
                    <select
                        id={`${uid}-filter-tenant`}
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
                    <label htmlFor={`${uid}-filter-ref`}>Reference number</label>
                    <input
                        id={`${uid}-filter-ref`}
                        type="text"
                        className="form-input tabular-nums"
                        placeholder="GCash / Bank ref"
                        value={refInput}
                        onChange={(e) => setRefInput(e.target.value)}
                    />
                </div>

                <div className="filter-field">
                    <label htmlFor={`${uid}-filter-method`}>Method</label>
                    <select
                        id={`${uid}-filter-method`}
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
                    <div style={{ display: 'flex', alignItems: 'flex-end' }}>
                        <button type="button" className="btn btn-secondary" onClick={clearFilters}>
                            <RotateCcw size={15} aria-hidden="true" />
                            <span>Clear</span>
                        </button>
                    </div>
                )}
            </form>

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
                                                            onClick={() => openEditModal(payment)}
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

            {/* Edit Payment Modal (Landlord only) */}
            <ModalDialog
                open={editTarget !== null}
                onClose={closeEditModal}
                title="Edit payment"
                description={
                    editTarget
                        ? `Receipt ${editTarget.receiptNumber} · ${editTarget.tenantName}`
                        : undefined
                }
                size="sm"
                lightDismiss={false}
                busy={savingEdit}
            >
                {editTarget && (
                    <form onSubmit={handleEditSubmit} noValidate>
                        {editServerError && (
                            <div className="mb-3">
                                <AlertBanner
                                    variant="error"
                                    title="Update denied"
                                    message={editServerError}
                                />
                            </div>
                        )}

                        <div className="audit-meta-grid">
                            <div className="audit-meta-item">
                                <span className="audit-meta-label">Room</span>
                                <span className="audit-meta-value">
                                    {editTarget.roomNumber ? (
                                        <KeyTag
                                            roomNumber={editTarget.roomNumber}
                                            status={safeRoomStatus(editTarget.roomStatus)}
                                            size="sm"
                                        />
                                    ) : (
                                        '—'
                                    )}
                                </span>
                            </div>
                            <div className="audit-meta-item">
                                <span className="audit-meta-label">Billing month</span>
                                <span className="audit-meta-value">
                                    {formatBillingMonth(editTarget.billingMonth, true)}
                                </span>
                            </div>
                            {editMaxAllowed !== null && (
                                <div className="audit-meta-item">
                                    <span className="audit-meta-label">Max allowed</span>
                                    <span className="audit-meta-value">
                                        <PesoAmount amount={editMaxAllowed} />
                                    </span>
                                </div>
                            )}
                        </div>

                        <FormField
                            id={`${uid}-edit-amount`}
                            label="Amount (₱)"
                            required
                            error={visibleEditError('amount')}
                        >
                            {(fieldProps) => (
                                <input
                                    {...fieldProps}
                                    type="number"
                                    inputMode="decimal"
                                    step="0.01"
                                    min="0.01"
                                    max={editMaxAllowed ?? undefined}
                                    className="form-input tabular-nums"
                                    value={editForm.amount}
                                    onChange={(e) => {
                                        setEditForm((prev) => ({
                                            ...prev,
                                            amount: e.target.value,
                                        }));
                                        setEditTouched((t) => ({ ...t, amount: true }));
                                    }}
                                    disabled={savingEdit}
                                    required
                                />
                            )}
                        </FormField>

                        <PaymentMethodToggle
                            value={editForm.method}
                            onChange={(m) =>
                                setEditForm((prev) => ({
                                    ...prev,
                                    method: m,
                                    referenceNumber: m === 'CASH' ? '' : prev.referenceNumber,
                                }))
                            }
                            disabled={savingEdit}
                        />

                        {editForm.method !== 'CASH' && (
                            <PaymentReferenceField
                                id={`${uid}-edit-ref`}
                                method={editForm.method}
                                value={editForm.referenceNumber}
                                excludePaymentId={editTarget.id}
                                onChange={(nextValue) => {
                                    setEditForm((prev) => ({
                                        ...prev,
                                        referenceNumber: nextValue,
                                    }));
                                    setEditFieldErrors((prev) => ({
                                        ...prev,
                                        referenceNumber: undefined,
                                    }));
                                    setEditServerError(null);
                                }}
                                onBlur={() =>
                                    setEditTouched((t) => ({ ...t, referenceNumber: true }))
                                }
                                error={editFieldErrors.referenceNumber}
                                touched={Boolean(editTouched.referenceNumber)}
                                submitted={editSubmitted}
                                disabled={savingEdit}
                                onVerificationChange={setEditRefVerify}
                            />
                        )}

                        <FormField
                            id={`${uid}-edit-date`}
                            label="Payment date"
                            required
                            error={visibleEditError('paymentDate')}
                        >
                            {(fieldProps) => (
                                <input
                                    {...fieldProps}
                                    type="date"
                                    max={getTodayPhIso()}
                                    className="form-input tabular-nums"
                                    value={editForm.paymentDate}
                                    onChange={(e) => {
                                        setEditForm((prev) => ({
                                            ...prev,
                                            paymentDate: e.target.value,
                                        }));
                                        setEditTouched((t) => ({ ...t, paymentDate: true }));
                                    }}
                                    disabled={savingEdit}
                                    required
                                />
                            )}
                        </FormField>

                        <FormField id={`${uid}-edit-notes`} label="Notes" hint="Optional">
                            {(fieldProps) => (
                                <input
                                    {...fieldProps}
                                    type="text"
                                    className="form-input"
                                    value={editForm.notes}
                                    onChange={(e) =>
                                        setEditForm((prev) => ({ ...prev, notes: e.target.value }))
                                    }
                                    disabled={savingEdit}
                                />
                            )}
                        </FormField>

                        <FormField
                            id={`${uid}-edit-reason`}
                            label="Reason for editing"
                            required
                            hint="Logged in audit trail"
                            error={visibleEditError('reason')}
                        >
                            {(fieldProps) => (
                                <textarea
                                    {...fieldProps}
                                    className="form-textarea"
                                    style={{ minHeight: '76px' }}
                                    placeholder="e.g. Fixed reference number typo"
                                    value={editForm.reason}
                                    onChange={(e) => {
                                        setEditForm((prev) => ({
                                            ...prev,
                                            reason: e.target.value,
                                        }));
                                        setEditTouched((t) => ({ ...t, reason: true }));
                                    }}
                                    disabled={savingEdit}
                                    required
                                />
                            )}
                        </FormField>

                        <div
                            className="button-row button-row--end"
                            style={{ marginBlockStart: 'var(--space-4)' }}
                        >
                            <button
                                type="button"
                                className="btn btn-secondary"
                                onClick={closeEditModal}
                                disabled={savingEdit}
                            >
                                Cancel
                            </button>
                            <button
                                type="submit"
                                className="btn btn-primary"
                                disabled={savingEdit}
                            >
                                {savingEdit ? 'Updating…' : 'Update payment'}
                            </button>
                        </div>
                    </form>
                )}
            </ModalDialog>

            {/* Delete Payment Confirmation (Landlord only, requires reason) */}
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
                requireReason
                reasonLabel="Reason for deleting payment"
                reasonPlaceholder="e.g., Duplicate payment entry"
                loading={deleting}
            />
        </AppShell>
    );
}

export default PaymentsPage;
