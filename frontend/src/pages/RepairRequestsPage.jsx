import { useEffect, useId, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { Ban, CheckCircle2, Clock, Eye, Pencil, Plus, RefreshCw, RotateCcw, Search, Settings, Trash2, Wrench, } from 'lucide-react';
import { apiDelete, apiGet, apiPost, apiPut, ApiError, buildQueryString } from '../api/client';
import { AlertBanner, AppShell, ConfirmDialog, EmptyState, FormField, KeyTag, LoadingState, ModalDialog, Pagination, PesoAmount, ResponsiveTable, StatusChip, } from '../components';
import { useAuth } from '../context/useAuth';
import '../styles/pages-money.css';
import { formatPeso, formatPhDate, formatPhDateTime, formatPhPhoneDisplay, getTodayPhIso, validatePhPhone, } from '../utils/format';
import { computeCostVariance, formatMonthLabel, formatVarianceText, getCurrentPhMonth, getHistoryEventLabel, getRoomStatusSafe, pluralize, REPAIR_CATEGORIES, REPAIR_CATEGORY_LABELS, REPAIR_PRIORITIES, REPAIR_PRIORITY_LABELS, REPAIR_STATUS_LABELS, REPAIR_STATUSES, ROOM_STATUS_LABELS, } from './repairHelpers';
const PAGE_SIZE = 15;
function createDefaultRepairForm() {
    return {
        roomId: '',
        category: 'PLUMBING',
        priority: 'MEDIUM',
        estimatedCost: '',
        reportedDate: getTodayPhIso(),
        description: '',
    };
}
function validateRepairForm(form, todayIso) {
    const errors = {};
    if (!form.roomId) {
        errors.roomId = 'Select a room.';
    }
    const trimmedCost = form.estimatedCost.trim();
    const cost = Number(trimmedCost);
    if (!trimmedCost || !Number.isFinite(cost) || cost <= 0) {
        errors.estimatedCost = 'Estimated cost must be greater than ₱0.00.';
    }
    else if (cost > 1000000) {
        errors.estimatedCost = 'Estimated cost cannot exceed ₱1,000,000.00.';
    }
    if (!form.reportedDate) {
        errors.reportedDate = 'Reported date is required.';
    }
    else if (form.reportedDate < '2015-01-01') {
        errors.reportedDate = 'Reported date cannot be earlier than 2015-01-01.';
    }
    else if (form.reportedDate > todayIso) {
        errors.reportedDate = 'Reported date cannot be in the future.';
    }
    const trimmedDesc = form.description.trim();
    if (!trimmedDesc) {
        errors.description = 'Description is required.';
    }
    else if (trimmedDesc.length > 2000) {
        errors.description = 'Description must be at most 2000 characters.';
    }
    else if (trimmedDesc.length < 5 || !/\p{L}/u.test(trimmedDesc)) {
        errors.description = 'Description must be at least 5 characters and describe the issue.';
    }
    return errors;
}
function validateDispatchForm(form) {
    const errors = {};
    const trimmedName = form.repairerName.trim();
    if (!trimmedName) {
        errors.repairerName = 'Repairer name is required.';
    }
    else if (trimmedName.length < 2 || !/\p{L}/u.test(trimmedName)) {
        errors.repairerName = 'Repairer name must be at least 2 characters and contain letters.';
    }
    else if (trimmedName.length > 150) {
        errors.repairerName = 'Repairer name must be at most 150 characters.';
    }
    const phoneResult = validatePhPhone(form.repairerContact, true);
    if (!phoneResult.valid) {
        errors.repairerContact = phoneResult.error;
    }
    return errors;
}
function validateCompleteForm(form, reportedDate, todayIso) {
    const errors = {};
    const trimmedCost = form.actualCost.trim();
    const cost = Number(trimmedCost);
    if (!trimmedCost || !Number.isFinite(cost) || cost <= 0) {
        errors.actualCost = 'Actual cost must be greater than ₱0.00.';
    }
    else if (cost > 1000000) {
        errors.actualCost = 'Actual cost cannot exceed ₱1,000,000.00.';
    }
    if (!form.resolvedDate) {
        errors.resolvedDate = 'Resolved date is required.';
    }
    else if (form.resolvedDate < reportedDate) {
        errors.resolvedDate = `Resolved date cannot be earlier than ${formatPhDate(reportedDate)}.`;
    }
    else if (form.resolvedDate > todayIso) {
        errors.resolvedDate = 'Resolved date cannot be in the future.';
    }
    return errors;
}
function validateLimitInput(raw) {
    const trimmed = raw.trim();
    if (!trimmed) {
        return 'Auto-approve limit is required.';
    }
    const num = Number(trimmed);
    if (!Number.isFinite(num) || num < 0) {
        return 'Enter a valid peso amount of ₱0.00 or more.';
    }
    if (num > 1000000) {
        return 'Auto-approve limit cannot exceed ₱1,000,000.00.';
    }
    return undefined;
}
export function RepairRequestsPage() {
    const { isLandlord } = useAuth();
    const [searchParams, setSearchParams] = useSearchParams();
    // Data state
    const [repairsPage, setRepairsPage] = useState(null);
    const [summary, setSummary] = useState(null);
    const [rooms, setRooms] = useState([]);
    const [loading, setLoading] = useState(true);
    const [loadError, setLoadError] = useState(null);
    const [banner, setBanner] = useState(null);
    // Filters & pagination
    const initialStatus = searchParams.get('status') ?? '';
    const initialRoomId = searchParams.get('roomId') ?? '';
    const [summaryMonth, setSummaryMonth] = useState(() => getCurrentPhMonth());
    const [searchInput, setSearchInput] = useState('');
    const [searchQuery, setSearchQuery] = useState('');
    const [statusFilter, setStatusFilter] = useState(REPAIR_STATUSES.includes(initialStatus) ? initialStatus : '');
    const [roomFilter, setRoomFilter] = useState(initialRoomId);
    const [priorityFilter, setPriorityFilter] = useState('');
    const [dateFromFilter, setDateFromFilter] = useState('');
    const [dateToFilter, setDateToFilter] = useState('');
    const [page, setPage] = useState(0);
    const [refreshTick, setRefreshTick] = useState(0);
    // Create / Edit / Resubmit modal
    const [formMode, setFormMode] = useState(null);
    const [activeRepair, setActiveRepair] = useState(null);
    const [repairForm, setRepairForm] = useState(createDefaultRepairForm);
    const [repairFormErrors, setRepairFormErrors] = useState({});
    const [savingRepair, setSavingRepair] = useState(false);
    // Detail modal
    const [detailRepair, setDetailRepair] = useState(null);
    const [detailLoading, setDetailLoading] = useState(false);
    const [detailError, setDetailError] = useState(null);
    // Dispatch modal
    const [dispatchTarget, setDispatchTarget] = useState(null);
    const [dispatchForm, setDispatchForm] = useState({
        repairerName: '',
        repairerContact: '',
    });
    const [dispatchErrors, setDispatchErrors] = useState({});
    const [dispatching, setDispatching] = useState(false);
    // Complete modal
    const [completeTarget, setCompleteTarget] = useState(null);
    const [completeForm, setCompleteForm] = useState({
        actualCost: '',
        resolvedDate: getTodayPhIso(),
    });
    const [completeErrors, setCompleteErrors] = useState({});
    const [completing, setCompleting] = useState(false);
    // Confirm dialogs: Cancel & Delete
    const [cancelTarget, setCancelTarget] = useState(null);
    const [cancelling, setCancelling] = useState(false);
    const [deleteTarget, setDeleteTarget] = useState(null);
    const [deleting, setDeleting] = useState(false);
    // Auto-approve limit modal (Landlord only)
    const [limitModalOpen, setLimitModalOpen] = useState(false);
    const [limitInput, setLimitInput] = useState('');
    const [limitError, setLimitError] = useState(null);
    const [savingLimit, setSavingLimit] = useState(false);
    // IDs for accessibility
    const monthFilterId = useId();
    const searchId = useId();
    const statusId = useId();
    const roomIdFilter = useId();
    const priorityId = useId();
    const dateFromId = useId();
    const dateToId = useId();
    const fRoomId = useId();
    const fCategoryId = useId();
    const fPriorityId = useId();
    const fEstimatedCostId = useId();
    const fReportedDateId = useId();
    const fDescriptionId = useId();
    const dNameId = useId();
    const dContactId = useId();
    const cActualCostId = useId();
    const cResolvedDateId = useId();
    const limitFieldId = useId();
    const roomSelectRef = useRef(null);
    const costInputRef = useRef(null);
    const reportedDateRef = useRef(null);
    const descRef = useRef(null);
    const todayIso = getTodayPhIso();
    // Support /repairs?new=1 shortcut
    useEffect(() => {
        if (searchParams.get('new') === '1') {
            setFormMode('create');
            setActiveRepair(null);
            setRepairForm(createDefaultRepairForm());
            setRepairFormErrors({});
            const next = new URLSearchParams(searchParams);
            next.delete('new');
            setSearchParams(next, { replace: true });
        }
    }, [searchParams, setSearchParams]);
    // Load rooms once
    useEffect(() => {
        let cancelled = false;
        apiGet('/rooms/all')
            .then((list) => {
            if (!cancelled)
                setRooms(list);
        })
            .catch(() => {
            // Non-fatal: rooms list is also retried when refreshing if empty
        });
        return () => {
            cancelled = true;
        };
    }, [refreshTick]);
    // Load repairs page & summary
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
        Promise.all([
            apiGet(`/repairs${qs}`),
            apiGet(`/repairs/summary${summaryQs}`),
        ])
            .then(([paged, summaryData]) => {
            if (cancelled)
                return;
            setRepairsPage(paged);
            setSummary(summaryData);
            setLoadError(null);
        })
            .catch((err) => {
            if (cancelled)
                return;
            setLoadError(err instanceof ApiError ? err.message : 'Unable to load repair requests right now.');
        })
            .finally(() => {
            if (!cancelled)
                setLoading(false);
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
    const hasFilters = Boolean(searchQuery || statusFilter || roomFilter || priorityFilter || dateFromFilter || dateToFilter);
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
    // Modal openers
    const openCreateModal = () => {
        setFormMode('create');
        setActiveRepair(null);
        setRepairForm(createDefaultRepairForm());
        setRepairFormErrors({});
    };
    const openEditModal = (repair) => {
        setFormMode('edit');
        setActiveRepair(repair);
        setRepairForm({
            roomId: String(repair.roomId),
            category: repair.category,
            priority: repair.priority,
            estimatedCost: String(repair.estimatedCost),
            reportedDate: repair.reportedDate,
            description: repair.description,
        });
        setRepairFormErrors({});
    };
    const openResubmitModal = (repair) => {
        setFormMode('resubmit');
        setActiveRepair(repair);
        setRepairForm({
            roomId: String(repair.roomId),
            category: repair.category,
            priority: repair.priority,
            estimatedCost: String(repair.estimatedCost),
            reportedDate: repair.reportedDate,
            description: repair.description,
        });
        setRepairFormErrors({});
    };
    const openDetailModal = (repair) => {
        setDetailRepair(repair);
        setDetailLoading(true);
        setDetailError(null);
        apiGet(`/repairs/${repair.id}`)
            .then((fresh) => {
            setDetailRepair(fresh);
        })
            .catch((err) => {
            setDetailError(err instanceof ApiError ? err.message : 'Unable to load full repair details right now.');
        })
            .finally(() => {
            setDetailLoading(false);
        });
    };
    const openDispatchModal = (repair) => {
        setDispatchTarget(repair);
        setDispatchForm({
            repairerName: repair.repairerName ?? '',
            repairerContact: repair.repairerContact ?? '',
        });
        setDispatchErrors({});
    };
    const openCompleteModal = (repair) => {
        setCompleteTarget(repair);
        setCompleteForm({
            actualCost: String(repair.estimatedCost),
            resolvedDate: getTodayPhIso(),
        });
        setCompleteErrors({});
    };
    const openLimitModal = () => {
        setLimitInput(summary ? String(summary.autoApproveLimit) : '500.00');
        setLimitError(null);
        setLimitModalOpen(true);
    };
    // Live field updaters
    const updateRepairField = (key, value) => {
        const next = { ...repairForm, [key]: value };
        setRepairForm(next);
        const checked = validateRepairForm(next, todayIso);
        setRepairFormErrors((prev) => {
            const updated = { ...prev, form: undefined };
            if (key === 'roomId') {
                updated.roomId = value ? undefined : checked.roomId;
            }
            else if (key === 'estimatedCost') {
                updated.estimatedCost = String(value).trim() ? checked.estimatedCost : undefined;
            }
            else if (key === 'reportedDate') {
                updated.reportedDate = value ? checked.reportedDate : undefined;
            }
            else if (key === 'description') {
                updated.description = String(value).trim() ? checked.description : undefined;
            }
            return updated;
        });
    };
    const handleRepairFormSubmit = async (event) => {
        event.preventDefault();
        const errors = validateRepairForm(repairForm, todayIso);
        setRepairFormErrors(errors);
        if (errors.roomId) {
            roomSelectRef.current?.focus();
            return;
        }
        if (errors.estimatedCost) {
            costInputRef.current?.focus();
            return;
        }
        if (errors.reportedDate) {
            reportedDateRef.current?.focus();
            return;
        }
        if (errors.description) {
            descRef.current?.focus();
            return;
        }
        const payload = {
            roomId: Number(repairForm.roomId),
            category: repairForm.category,
            priority: repairForm.priority,
            estimatedCost: Number(repairForm.estimatedCost),
            reportedDate: repairForm.reportedDate,
            description: repairForm.description.trim(),
        };
        setSavingRepair(true);
        try {
            let saved;
            if (formMode === 'edit' && activeRepair) {
                saved = await apiPut(`/repairs/${activeRepair.id}`, payload);
                const suffix = saved.autoApproved
                    ? ' (approved automatically under the current limit).'
                    : '.';
                setBanner({ variant: 'success', message: `Repair request updated${suffix}` });
            }
            else if (formMode === 'resubmit' && activeRepair) {
                saved = await apiPost(`/repairs/${activeRepair.id}/resubmit`, payload);
                const suffix = saved.autoApproved
                    ? ' (approved automatically under the current limit).'
                    : ' and sent for Landlord approval.';
                setBanner({ variant: 'success', message: `Repair request resubmitted${suffix}` });
            }
            else {
                saved = await apiPost('/repairs', payload);
                const suffix = saved.autoApproved
                    ? ' — approved automatically.'
                    : ' — waiting for Landlord approval.';
                setBanner({ variant: 'success', message: `Repair request submitted${suffix}` });
            }
            setFormMode(null);
            setActiveRepair(null);
            if (detailRepair && saved.id === detailRepair.id) {
                setDetailRepair(saved);
            }
            reloadAll();
        }
        catch (err) {
            if (err instanceof ApiError) {
                setRepairFormErrors((prev) => ({
                    ...prev,
                    roomId: err.fieldErrors?.roomId ?? prev.roomId,
                    category: err.fieldErrors?.category ?? prev.category,
                    priority: err.fieldErrors?.priority ?? prev.priority,
                    estimatedCost: err.fieldErrors?.estimatedCost ?? prev.estimatedCost,
                    reportedDate: err.fieldErrors?.reportedDate ?? prev.reportedDate,
                    description: err.fieldErrors?.description ?? prev.description,
                    form: err.message,
                }));
            }
            else {
                setRepairFormErrors((prev) => ({
                    ...prev,
                    form: 'Unable to save repair request right now.',
                }));
            }
        }
        finally {
            setSavingRepair(false);
        }
    };
    const updateDispatchField = (key, value) => {
        const next = { ...dispatchForm, [key]: value };
        setDispatchForm(next);
        const checked = validateDispatchForm(next);
        setDispatchErrors((prev) => ({
            ...prev,
            form: undefined,
            [key]: value.trim() ? checked[key] : undefined,
        }));
    };
    const handleDispatchSubmit = async (event) => {
        event.preventDefault();
        if (!dispatchTarget)
            return;
        const errors = validateDispatchForm(dispatchForm);
        setDispatchErrors(errors);
        if (errors.repairerName || errors.repairerContact) {
            return;
        }
        setDispatching(true);
        try {
            const updated = await apiPost(`/repairs/${dispatchTarget.id}/dispatch`, {
                repairerName: dispatchForm.repairerName.trim(),
                repairerContact: dispatchForm.repairerContact.trim(),
            });
            setDispatchTarget(null);
            if (detailRepair && detailRepair.id === updated.id) {
                setDetailRepair(updated);
            }
            setBanner({
                variant: 'success',
                message: `Repairer dispatched (${updated.repairerName}).`,
            });
            reloadAll();
        }
        catch (err) {
            if (err instanceof ApiError) {
                setDispatchErrors((prev) => ({
                    ...prev,
                    repairerName: err.fieldErrors?.repairerName ?? prev.repairerName,
                    repairerContact: err.fieldErrors?.repairerContact ?? prev.repairerContact,
                    form: err.message,
                }));
            }
            else {
                setDispatchErrors((prev) => ({
                    ...prev,
                    form: 'Unable to dispatch repairer right now.',
                }));
            }
        }
        finally {
            setDispatching(false);
        }
    };
    const updateCompleteField = (key, value) => {
        const next = { ...completeForm, [key]: value };
        setCompleteForm(next);
        if (!completeTarget)
            return;
        const checked = validateCompleteForm(next, completeTarget.reportedDate, todayIso);
        setCompleteErrors((prev) => ({
            ...prev,
            form: undefined,
            [key]: value.trim() ? checked[key] : undefined,
        }));
    };
    const handleCompleteSubmit = async (event) => {
        event.preventDefault();
        if (!completeTarget)
            return;
        const errors = validateCompleteForm(completeForm, completeTarget.reportedDate, todayIso);
        setCompleteErrors(errors);
        if (errors.actualCost || errors.resolvedDate) {
            return;
        }
        if (!isLandlord && completeVariance?.exceedsCaretakerCap) {
            return;
        }
        setCompleting(true);
        try {
            const updated = await apiPost(`/repairs/${completeTarget.id}/complete`, {
                actualCost: Number(completeForm.actualCost),
                resolvedDate: completeForm.resolvedDate,
            });
            setCompleteTarget(null);
            if (detailRepair && detailRepair.id === updated.id) {
                setDetailRepair(updated);
            }
            setBanner({
                variant: 'success',
                message: `Repair marked done for Room ${updated.roomNumber}.`,
            });
            reloadAll();
        }
        catch (err) {
            if (err instanceof ApiError) {
                setCompleteErrors((prev) => ({
                    ...prev,
                    actualCost: err.fieldErrors?.actualCost ?? prev.actualCost,
                    resolvedDate: err.fieldErrors?.resolvedDate ?? prev.resolvedDate,
                    form: err.message,
                }));
            }
            else {
                setCompleteErrors((prev) => ({
                    ...prev,
                    form: 'Unable to mark this repair done right now.',
                }));
            }
        }
        finally {
            setCompleting(false);
        }
    };
    const handleConfirmCancel = async (reason) => {
        if (!cancelTarget || !reason)
            return;
        setCancelling(true);
        try {
            const updated = await apiPost(`/repairs/${cancelTarget.id}/cancel`, { reason });
            setCancelTarget(null);
            if (detailRepair && detailRepair.id === updated.id) {
                setDetailRepair(updated);
            }
            setBanner({
                variant: 'success',
                message: `Repair request cancelled for Room ${updated.roomNumber}.`,
            });
            reloadAll();
        }
        catch (err) {
            setCancelTarget(null);
            setBanner({
                variant: 'error',
                message: err instanceof ApiError ? err.message : 'Unable to cancel repair request.',
            });
        }
        finally {
            setCancelling(false);
        }
    };
    const handleConfirmDelete = async () => {
        if (!deleteTarget)
            return;
        setDeleting(true);
        try {
            const deletedRoom = deleteTarget.roomNumber;
            const deletedId = deleteTarget.id;
            await apiDelete(`/repairs/${deletedId}`);
            setDeleteTarget(null);
            if (detailRepair && detailRepair.id === deletedId) {
                setDetailRepair(null);
            }
            setBanner({
                variant: 'success',
                message: `Repair request deleted for Room ${deletedRoom}.`,
            });
            reloadAll();
        }
        catch (err) {
            setDeleteTarget(null);
            setBanner({
                variant: 'error',
                message: err instanceof ApiError ? err.message : 'Unable to delete repair request.',
            });
        }
        finally {
            setDeleting(false);
        }
    };
    const handleSaveAutoApproveLimit = async (event) => {
        event.preventDefault();
        const validationErr = validateLimitInput(limitInput);
        if (validationErr) {
            setLimitError(validationErr);
            return;
        }
        const numeric = Number(limitInput.trim());
        setSavingLimit(true);
        try {
            const updated = await apiPut('/settings/repair_auto_approve_limit', {
                settingValue: numeric.toFixed(2),
            });
            setLimitModalOpen(false);
            setLimitError(null);
            setBanner({
                variant: 'success',
                message: `Auto-approve limit updated to ${formatPeso(Number(updated.settingValue))}.`,
            });
            reloadAll();
        }
        catch (err) {
            setLimitError(err instanceof ApiError ? err.message : 'Unable to update auto-approve limit right now.');
        }
        finally {
            setSavingLimit(false);
        }
    };
    // Live auto-approve preview for Create / Edit / Resubmit modal
    const parsedEstimatedCost = Number(repairForm.estimatedCost.trim());
    const hasValidEstimate = repairForm.estimatedCost.trim() !== '' &&
        Number.isFinite(parsedEstimatedCost) &&
        parsedEstimatedCost > 0;
    const autoApproveLimit = summary?.autoApproveLimit ?? 500;
    const willAutoApprove = hasValidEstimate && parsedEstimatedCost <= autoApproveLimit;
    // Live variance preview for Complete modal
    const parsedActualCost = Number(completeForm.actualCost.trim());
    const completeVariance = completeTarget &&
        completeForm.actualCost.trim() !== '' &&
        Number.isFinite(parsedActualCost) &&
        parsedActualCost > 0
        ? computeCostVariance(completeTarget.estimatedCost, parsedActualCost)
        : null;
    // Normalized phone preview for Dispatch modal
    const dispatchPhoneCheck = dispatchForm.repairerContact.trim()
        ? validatePhPhone(dispatchForm.repairerContact, true)
        : null;
    const renderActionButtons = (repair, compact = true) => {
        const sizeClass = compact ? 'btn-sm' : '';
        return (<>
        <button type="button" className={`btn ${sizeClass} btn-secondary`} onClick={() => openDetailModal(repair)}>
          <Eye size={14} aria-hidden="true"/>
          <span>View</span>
        </button>

        {repair.status === 'PENDING_APPROVAL' && (<>
            <button type="button" className={`btn ${sizeClass} btn-secondary`} onClick={() => openEditModal(repair)}>
              <Pencil size={14} aria-hidden="true"/>
              <span>Edit</span>
            </button>
            {isLandlord && (<button type="button" className={`btn ${sizeClass} btn-danger-outline`} onClick={() => setDeleteTarget(repair)}>
                <Trash2 size={14} aria-hidden="true"/>
                <span>Delete</span>
              </button>)}
          </>)}

        {repair.status === 'REJECTED' && (<button type="button" className={`btn ${sizeClass} btn-primary`} onClick={() => openResubmitModal(repair)}>
            <RefreshCw size={14} aria-hidden="true"/>
            <span>Resubmit</span>
          </button>)}

        {repair.status === 'APPROVED' && (<>
            <button type="button" className={`btn ${sizeClass} btn-primary`} onClick={() => openDispatchModal(repair)}>
              <Wrench size={14} aria-hidden="true"/>
              <span>Dispatch</span>
            </button>
            {isLandlord && (<button type="button" className={`btn ${sizeClass} btn-danger-outline`} onClick={() => setCancelTarget(repair)}>
                <Ban size={14} aria-hidden="true"/>
                <span>Cancel</span>
              </button>)}
          </>)}

        {repair.status === 'IN_PROGRESS' && (<>
            <button type="button" className={`btn ${sizeClass} btn-primary`} onClick={() => openCompleteModal(repair)}>
              <CheckCircle2 size={14} aria-hidden="true"/>
              <span>Mark done</span>
            </button>
            {isLandlord && (<button type="button" className={`btn ${sizeClass} btn-danger-outline`} onClick={() => setCancelTarget(repair)}>
                <Ban size={14} aria-hidden="true"/>
                <span>Cancel</span>
              </button>)}
          </>)}
      </>);
    };
    const items = repairsPage?.content ?? [];
    const formModalTitle = formMode === 'edit'
        ? 'Edit repair request'
        : formMode === 'resubmit'
            ? 'Edit and resubmit repair request'
            : 'New repair request';
    const formSubmitLabel = formMode === 'edit'
        ? 'Save changes'
        : formMode === 'resubmit'
            ? 'Resubmit request'
            : 'Submit request';
    return (<AppShell title="Repair requests" subtitle="Report room problems and follow each one until it is fixed" headerActions={<button type="button" className="btn btn-sm btn-primary" onClick={openCreateModal}>
          <Plus size={15} aria-hidden="true"/>
          <span>New request</span>
        </button>}>
      {/* Top success / server error banner */}
      {banner && (<AlertBanner variant={banner.variant} message={banner.message} onDismiss={() => setBanner(null)}/>)}

      {loadError && (<AlertBanner variant="error" title="Could not load repair requests" message={loadError} primaryAction={{ label: 'Retry', onClick: reloadAll }}/>)}

      {/* Plain-text ledger summary line + month selector + auto-approve limit note */}
      <section aria-label="Repair ledger summary">
        <div className="ledger-toolbar-row">
          <div style={{ display: 'flex', flexDirection: 'column', gap: '4px' }}>
            {summary ? (<>
                <p className="ledger-summary-line">
                  <strong>{pluralize(summary.pendingApprovalsCount, 'pending approval')}</strong>
                  {' · '}
                  <strong>{pluralize(summary.openRequestsCount, 'open request')}</strong>
                  {' · '}
                  <strong>
                    <PesoAmount amount={summary.monthlyRepairCost}/>
                  </strong>{' '}
                  spent in {formatMonthLabel(summary.month)}
                </p>
                <div className="text-sm text-muted" style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: '8px' }}>
                  <span>
                    Requests up to <PesoAmount amount={summary.autoApproveLimit}/> are approved
                    automatically.
                  </span>
                  {isLandlord && (<button type="button" className="btn btn-sm btn-ghost money-touch-target" onClick={openLimitModal} style={{ padding: '2px 8px', minHeight: '30px' }}>
                      <Settings size={14} aria-hidden="true"/>
                      <span>Change limit</span>
                    </button>)}
                </div>
              </>) : (<p className="ledger-summary-line">Loading repair ledger summary…</p>)}
          </div>

          <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
            <label htmlFor={monthFilterId} className="text-sm text-muted" style={{ fontWeight: 600 }}>
              Spend month
            </label>
            <input id={monthFilterId} type="month" className="form-input money-month-input" value={summaryMonth} onChange={(e) => {
            if (e.target.value)
                setSummaryMonth(e.target.value);
        }}/>
          </div>
        </div>
      </section>

      {/* Search & Filters */}
      <form className="filter-bar" onSubmit={handleFilterSubmit} aria-label="Filter repair requests">
        <div className="filter-field" style={{ flex: '2 1 220px' }}>
          <label htmlFor={searchId}>Search</label>
          <input id={searchId} type="search" className="form-input" value={searchInput} onChange={(e) => setSearchInput(e.target.value)} placeholder="Room, issue, repairer, or reporter"/>
        </div>

        <div className="filter-field">
          <label htmlFor={statusId}>Status</label>
          <select id={statusId} className="form-select" value={statusFilter} onChange={(e) => {
            setStatusFilter(e.target.value);
            setPage(0);
        }}>
            <option value="">All statuses</option>
            {REPAIR_STATUSES.map((st) => (<option key={st} value={st}>
                {REPAIR_STATUS_LABELS[st]}
              </option>))}
          </select>
        </div>

        <div className="filter-field">
          <label htmlFor={roomIdFilter}>Room</label>
          <select id={roomIdFilter} className="form-select" value={roomFilter} onChange={(e) => {
            setRoomFilter(e.target.value);
            setPage(0);
        }}>
            <option value="">All rooms</option>
            {rooms.map((rm) => (<option key={rm.id} value={String(rm.id)}>
                Room {rm.roomNumber} ({ROOM_STATUS_LABELS[rm.status]})
              </option>))}
          </select>
        </div>

        <div className="filter-field">
          <label htmlFor={priorityId}>Priority</label>
          <select id={priorityId} className="form-select" value={priorityFilter} onChange={(e) => {
            setPriorityFilter(e.target.value);
            setPage(0);
        }}>
            <option value="">All priorities</option>
            {REPAIR_PRIORITIES.map((p) => (<option key={p} value={p}>
                {REPAIR_PRIORITY_LABELS[p]}
              </option>))}
          </select>
        </div>

        <div className="filter-field">
          <label htmlFor={dateFromId}>Reported from</label>
          <input id={dateFromId} type="date" className="form-input" value={dateFromFilter} max={dateToFilter || todayIso} onChange={(e) => {
            setDateFromFilter(e.target.value);
            setPage(0);
        }}/>
        </div>

        <div className="filter-field">
          <label htmlFor={dateToId}>Reported to</label>
          <input id={dateToId} type="date" className="form-input" value={dateToFilter} min={dateFromFilter || undefined} max={todayIso} onChange={(e) => {
            setDateToFilter(e.target.value);
            setPage(0);
        }}/>
        </div>

        <div className="button-row">
          <button type="submit" className="btn btn-primary">
            <Search size={16} aria-hidden="true"/>
            <span>Search</span>
          </button>
          {hasFilters && (<button type="button" className="btn btn-secondary" onClick={handleClearFilters}>
              <RotateCcw size={16} aria-hidden="true"/>
              <span>Clear</span>
            </button>)}
        </div>
      </form>

      {/* Main Content */}
      {loading && !repairsPage ? (<LoadingState label="Loading repair requests"/>) : items.length === 0 ? (loadError ? null : (<EmptyState title={hasFilters ? 'No matching repair requests' : 'No repair requests yet'} description={hasFilters
                ? 'Try a different search or clear the filters.'
                : 'Nothing is broken, or nothing has been reported. New requests will appear here.'} icon={<Wrench size={32} strokeWidth={1.6}/>} action={hasFilters ? (<button type="button" className="btn btn-secondary" onClick={handleClearFilters}>
                Clear filters
              </button>) : undefined}/>)) : (<>
          {/* Desktop / Tablet Table */}
          <div className="tenant-desktop-table">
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
                {items.map((repair) => (<tr key={repair.id}>
                    <th scope="row" data-label="Room">
                      <KeyTag roomNumber={repair.roomNumber} status={getRoomStatusSafe(repair.roomStatus)} size="sm"/>
                    </th>
                    <td data-label="Category and issue" style={{ maxWidth: '320px' }}>
                      <div style={{ display: 'flex', flexDirection: 'column', gap: '2px' }}>
                        <div style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: '6px' }}>
                          <span style={{ fontWeight: 600 }}>
                            {repair.categoryLabel || REPAIR_CATEGORY_LABELS[repair.category]}
                          </span>
                          {repair.resubmissionCount > 0 && (<span className="status-chip status-chip--brass">
                              Resubmitted #{repair.resubmissionCount}
                            </span>)}
                        </div>
                        <span className="text-sm text-muted" style={{
                    overflow: 'hidden',
                    textOverflow: 'ellipsis',
                    display: '-webkit-box',
                    WebkitLineClamp: 2,
                    WebkitBoxOrient: 'vertical',
                }}>
                          {repair.description}
                        </span>
                        {repair.repairerName && (<span className="text-sm text-muted">
                            Repairer: {repair.repairerName}
                          </span>)}
                      </div>
                    </td>
                    <td data-label="Priority">
                      <StatusChip status={repair.priority}/>
                    </td>
                    <td data-label="Reported" className="col-date">
                      <div>{formatPhDate(repair.reportedDate)}</div>
                      {repair.reportedByName && (<div className="text-sm text-muted">{repair.reportedByName}</div>)}
                    </td>
                    <td data-label="Estimated / actual" className="col-num">
                      <div>
                        <PesoAmount amount={repair.estimatedCost}/>
                      </div>
                      {repair.actualCost != null && (<div className="text-sm text-muted">
                          Actual: <PesoAmount amount={repair.actualCost}/>
                        </div>)}
                    </td>
                    <td data-label="Status">
                      <div style={{ display: 'flex', flexDirection: 'column', gap: '4px', alignItems: 'flex-start' }}>
                        <StatusChip status={repair.status}/>
                        {repair.autoApproved && (<span className="text-sm text-muted">Auto-approved</span>)}
                      </div>
                    </td>
                    <td data-label="Actions" className="col-actions">
                      <div className="row-actions">{renderActionButtons(repair, true)}</div>
                    </td>
                  </tr>))}
              </tbody>
            </ResponsiveTable>
          </div>

          {/* Mobile Stacked Cards (key tag left, details middle, status right) */}
          <div className="tenant-mobile-list" aria-label="Repair requests list">
            {items.map((repair) => (<article key={repair.id} className="tenant-mobile-card">
                <div className="tenant-mobile-header">
                  <KeyTag roomNumber={repair.roomNumber} status={getRoomStatusSafe(repair.roomStatus)} size="sm"/>
                  <div className="tenant-mobile-identity">
                    <div className="tenant-mobile-name">
                      {repair.categoryLabel || REPAIR_CATEGORY_LABELS[repair.category]}
                    </div>
                    <div className="tenant-mobile-contact">
                      {formatPhDate(repair.reportedDate)} ·{' '}
                      <PesoAmount amount={repair.estimatedCost}/>
                      {repair.actualCost != null && (<>
                          {' '}
                          (Actual <PesoAmount amount={repair.actualCost}/>)
                        </>)}
                    </div>
                  </div>
                  <StatusChip status={repair.status}/>
                </div>

                <p className="text-sm" style={{ color: 'var(--color-ink)' }}>
                  {repair.description}
                </p>

                <div style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: '6px' }}>
                  <StatusChip status={repair.priority}/>
                  {repair.autoApproved && (<span className="status-chip status-chip--neutral">Auto-approved</span>)}
                  {repair.resubmissionCount > 0 && (<span className="status-chip status-chip--brass">
                      Resubmitted #{repair.resubmissionCount}
                    </span>)}
                  {repair.repairerName && (<span className="text-sm text-muted">Repairer: {repair.repairerName}</span>)}
                </div>

                <div className="tenant-mobile-actions">{renderActionButtons(repair, true)}</div>
              </article>))}
          </div>

          {repairsPage && (<Pagination page={repairsPage.page} totalPages={repairsPage.totalPages} totalElements={repairsPage.totalElements} size={repairsPage.size} onPageChange={(nextPage) => setPage(nextPage)}/>)}
        </>)}

      {/* New / Edit / Resubmit Repair Modal */}
      <ModalDialog open={formMode !== null} onClose={() => {
            if (!savingRepair) {
                setFormMode(null);
                setActiveRepair(null);
            }
        }} title={formModalTitle} description={formMode === 'resubmit'
            ? 'Update the details to address the rejection reason. Prior rejection history is kept.'
            : formMode === 'edit'
                ? 'Changes re-check the current auto-approval limit.'
                : 'Vacant and unavailable rooms can also be logged for repairs.'} size="md" lightDismiss={false}>
        <form onSubmit={handleRepairFormSubmit} noValidate>
          {repairFormErrors.form && (<div style={{ marginBlockEnd: 'var(--space-3)' }}>
              <AlertBanner variant="error" title="Request not saved" message={repairFormErrors.form}/>
            </div>)}

          {formMode === 'resubmit' && activeRepair?.rejectionReason && (<div style={{ marginBlockEnd: 'var(--space-3)' }}>
              <AlertBanner variant="warning" title="Previous rejection reason" message={activeRepair.rejectionReason}/>
            </div>)}

          <div className="form-grid">
            <FormField id={fRoomId} label="Room" required error={repairFormErrors.roomId}>
              {(fieldProps) => (<select {...fieldProps} ref={roomSelectRef} className="form-select" value={repairForm.roomId} onChange={(e) => updateRepairField('roomId', e.target.value)} disabled={savingRepair} required>
                  <option value="" disabled>Select a room</option>
                  {rooms.map((rm) => (<option key={rm.id} value={String(rm.id)}>
                      Room {rm.roomNumber} — {ROOM_STATUS_LABELS[rm.status]}
                    </option>))}
                </select>)}
            </FormField>

            <FormField id={fCategoryId} label="Category" required error={repairFormErrors.category}>
              {(fieldProps) => (<select {...fieldProps} className="form-select" value={repairForm.category} onChange={(e) => updateRepairField('category', e.target.value)} disabled={savingRepair} required>
                  {REPAIR_CATEGORIES.map((cat) => (<option key={cat} value={cat}>
                      {REPAIR_CATEGORY_LABELS[cat]}
                    </option>))}
                </select>)}
            </FormField>
          </div>

          <div className="form-grid" style={{ marginBlockStart: 'var(--space-3)' }}>
            <FormField id={fPriorityId} label="Priority" required error={repairFormErrors.priority}>
              {(fieldProps) => (<select {...fieldProps} className="form-select" value={repairForm.priority} onChange={(e) => updateRepairField('priority', e.target.value)} disabled={savingRepair} required>
                  {REPAIR_PRIORITIES.map((p) => (<option key={p} value={p}>
                      {REPAIR_PRIORITY_LABELS[p]}
                    </option>))}
                </select>)}
            </FormField>

            <FormField id={fReportedDateId} label="Reported date" required hint="Cannot be in the future." error={repairFormErrors.reportedDate}>
              {(fieldProps) => (<input {...fieldProps} ref={reportedDateRef} type="date" className="form-input tabular-nums" value={repairForm.reportedDate} min="2015-01-01" max={todayIso} onChange={(e) => updateRepairField('reportedDate', e.target.value)} disabled={savingRepair} required/>)}
            </FormField>
          </div>

          <div style={{ marginBlockStart: 'var(--space-3)' }}>
            <FormField id={fEstimatedCostId} label="Estimated cost (₱)" required hint={`Current auto-approve limit: ${formatPeso(autoApproveLimit)}`} error={repairFormErrors.estimatedCost}>
              {(fieldProps) => (<input {...fieldProps} ref={costInputRef} type="number" inputMode="decimal" step="0.01" min="0.01" max="1000000" className="form-input tabular-nums" value={repairForm.estimatedCost} onChange={(e) => updateRepairField('estimatedCost', e.target.value)} placeholder="0.00" disabled={savingRepair} required/>)}
            </FormField>
          </div>

          {hasValidEstimate && (<div style={{ marginBlockEnd: 'var(--space-3)' }}>
              <AlertBanner variant={willAutoApprove ? 'info' : 'warning'} message={willAutoApprove
                ? `Estimated cost is within ${formatPeso(autoApproveLimit)} — this request will be approved automatically.`
                : `Estimated cost exceeds ${formatPeso(autoApproveLimit)} — this request will wait for Landlord approval.`}/>
            </div>)}

          <FormField id={fDescriptionId} label="Issue description" required hint="Describe what needs repair and any parts or work required." error={repairFormErrors.description}>
            {(fieldProps) => (<textarea {...fieldProps} ref={descRef} className="form-textarea" value={repairForm.description} onChange={(e) => updateRepairField('description', e.target.value)} maxLength={2000} placeholder="e.g. Leaking sink trap under the bathroom basin" disabled={savingRepair} required/>)}
          </FormField>

          <div className="button-row button-row--end" style={{ marginBlockStart: 'var(--space-4)' }}>
            <button type="button" className="btn btn-secondary" onClick={() => {
            setFormMode(null);
            setActiveRepair(null);
        }} disabled={savingRepair}>
              Cancel
            </button>
            <button type="submit" className="btn btn-primary" disabled={savingRepair}>
              {savingRepair ? 'Saving…' : formSubmitLabel}
            </button>
          </div>
        </form>
      </ModalDialog>

      {/* Repair Detail Modal */}
      <ModalDialog open={detailRepair !== null} onClose={() => setDetailRepair(null)} title={detailRepair
            ? `${detailRepair.categoryLabel || REPAIR_CATEGORY_LABELS[detailRepair.category]} — Room ${detailRepair.roomNumber}`
            : 'Repair request details'} size="lg" footer={detailRepair ? (<div className="button-row button-row--end" style={{ width: '100%' }}>
              {detailRepair.status === 'PENDING_APPROVAL' && (<>
                  <button type="button" className="btn btn-secondary" onClick={() => {
                    const target = detailRepair;
                    setDetailRepair(null);
                    openEditModal(target);
                }}>
                    <Pencil size={15} aria-hidden="true"/>
                    <span>Edit</span>
                  </button>
                  {isLandlord && (<button type="button" className="btn btn-danger-outline" onClick={() => setDeleteTarget(detailRepair)}>
                      <Trash2 size={15} aria-hidden="true"/>
                      <span>Delete</span>
                    </button>)}
                </>)}
              {detailRepair.status === 'REJECTED' && (<button type="button" className="btn btn-primary" onClick={() => {
                    const target = detailRepair;
                    setDetailRepair(null);
                    openResubmitModal(target);
                }}>
                  <RefreshCw size={15} aria-hidden="true"/>
                  <span>Edit and resubmit</span>
                </button>)}
              {detailRepair.status === 'APPROVED' && (<>
                  <button type="button" className="btn btn-primary" onClick={() => openDispatchModal(detailRepair)}>
                    <Wrench size={15} aria-hidden="true"/>
                    <span>Dispatch</span>
                  </button>
                  {isLandlord && (<button type="button" className="btn btn-danger-outline" onClick={() => setCancelTarget(detailRepair)}>
                      <Ban size={15} aria-hidden="true"/>
                      <span>Cancel request</span>
                    </button>)}
                </>)}
              {detailRepair.status === 'IN_PROGRESS' && (<>
                  <button type="button" className="btn btn-primary" onClick={() => openCompleteModal(detailRepair)}>
                    <CheckCircle2 size={15} aria-hidden="true"/>
                    <span>Mark done</span>
                  </button>
                  {isLandlord && (<button type="button" className="btn btn-danger-outline" onClick={() => setCancelTarget(detailRepair)}>
                      <Ban size={15} aria-hidden="true"/>
                      <span>Cancel request</span>
                    </button>)}
                </>)}
              <button type="button" className="btn btn-secondary" onClick={() => setDetailRepair(null)}>
                Close
              </button>
            </div>) : undefined}>
        {detailRepair && (<div style={{ display: 'flex', flexDirection: 'column', gap: 'var(--space-3)' }}>
            {detailError && <AlertBanner variant="error" message={detailError}/>}

            {/* Top badges */}
            <div style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: '8px' }}>
              <KeyTag roomNumber={detailRepair.roomNumber} status={getRoomStatusSafe(detailRepair.roomStatus)} size="sm"/>
              <StatusChip status={detailRepair.status} size="md"/>
              <StatusChip status={detailRepair.priority} size="md"/>
              {detailRepair.autoApproved && (<span className="status-chip status-chip--neutral">Auto-approved</span>)}
              {detailRepair.resubmissionCount > 0 && (<span className="status-chip status-chip--brass">
                  Resubmitted #{detailRepair.resubmissionCount}
                </span>)}
            </div>

            {/* Description */}
            <div>
              <div className="audit-meta-label">Description</div>
              <p className="prose" style={{ marginBlockStart: '4px' }}>
                {detailRepair.description}
              </p>
            </div>

            {/* Rejection / Cancellation reason callout */}
            {detailRepair.rejectionReason && (<AlertBanner variant="error" title={`Rejected${detailRepair.rejectedByName ? ` by ${detailRepair.rejectedByName}` : ''}${detailRepair.rejectedAt ? ` on ${formatPhDateTime(detailRepair.rejectedAt)}` : ''}`} message={detailRepair.rejectionReason}/>)}

            {detailRepair.cancelReason && (<AlertBanner variant="warning" title={`Cancelled${detailRepair.cancelledByName ? ` by ${detailRepair.cancelledByName}` : ''}${detailRepair.cancelledAt ? ` on ${formatPhDateTime(detailRepair.cancelledAt)}` : ''}`} message={detailRepair.cancelReason}/>)}

            {/* Estimated vs Actual Cost Comparison */}
            <div className="audit-meta-grid" style={{ marginBlockEnd: 0 }}>
              <div className="audit-meta-item">
                <span className="audit-meta-label">Estimated cost</span>
                <span className="audit-meta-value">
                  <PesoAmount amount={detailRepair.estimatedCost}/>
                </span>
              </div>
              <div className="audit-meta-item">
                <span className="audit-meta-label">Actual cost</span>
                <span className="audit-meta-value">
                  {detailRepair.actualCost != null ? (<PesoAmount amount={detailRepair.actualCost}/>) : (<span className="text-muted">Pending completion</span>)}
                </span>
              </div>
              <div className="audit-meta-item">
                <span className="audit-meta-label">Cost variance</span>
                <span className="audit-meta-value tabular-nums" style={{
                fontWeight: 600,
                color: detailRepair.costVariance != null && detailRepair.costVariance > 0
                    ? 'var(--color-stamp-red)'
                    : detailRepair.costVariance != null && detailRepair.costVariance < 0
                        ? 'var(--color-stamp-green)'
                        : 'var(--color-ink)',
            }}>
                  {formatVarianceText(detailRepair.costVariance, detailRepair.costVariancePercent)}
                </span>
              </div>
            </div>

            {/* People, Repairer & Dates */}
            <div className="audit-meta-grid" style={{ marginBlockEnd: 0 }}>
              <div className="audit-meta-item">
                <span className="audit-meta-label">Reported</span>
                <span className="audit-meta-value tabular-nums">
                  {formatPhDate(detailRepair.reportedDate)}
                  {detailRepair.reportedByName ? ` · ${detailRepair.reportedByName}` : ''}
                </span>
              </div>

              {(detailRepair.approvedAt || detailRepair.autoApproved) && (<div className="audit-meta-item">
                  <span className="audit-meta-label">Approval</span>
                  <span className="audit-meta-value">
                    {detailRepair.autoApproved
                    ? 'Auto-approved'
                    : detailRepair.approvedByName || 'Approved'}
                    {detailRepair.approvedAt ? ` · ${formatPhDateTime(detailRepair.approvedAt)}` : ''}
                  </span>
                </div>)}

              {detailRepair.repairerName && (<div className="audit-meta-item">
                  <span className="audit-meta-label">Dispatched repairer</span>
                  <span className="audit-meta-value tabular-nums">
                    {detailRepair.repairerName}
                    {detailRepair.repairerContact
                    ? ` · ${formatPhPhoneDisplay(detailRepair.repairerContact)}`
                    : ''}
                  </span>
                  {detailRepair.dispatchedAt && (<span className="text-sm text-muted">
                      {formatPhDateTime(detailRepair.dispatchedAt)}
                    </span>)}
                </div>)}

              {detailRepair.resolvedDate && (<div className="audit-meta-item">
                  <span className="audit-meta-label">Resolved</span>
                  <span className="audit-meta-value tabular-nums">
                    {formatPhDate(detailRepair.resolvedDate)}
                    {detailRepair.completedByName ? ` · ${detailRepair.completedByName}` : ''}
                  </span>
                </div>)}
            </div>

            {/* History timeline */}
            <div className="sheet-section" style={{ paddingBlockStart: 'var(--space-3)' }}>
              <h2 style={{ fontSize: 'var(--text-md)' }}>Activity and resubmission history</h2>
              {detailLoading ? (<LoadingState label="Loading history"/>) : detailRepair.history.length === 0 ? (<p className="text-sm text-muted">No recorded history events.</p>) : (<ol className="occupant-list">
                  {detailRepair.history.map((entry, idx) => {
                    const isRejection = entry.event === 'REJECTED';
                    return (<li key={`${entry.event}-${entry.timestamp}-${idx}`} className="occupant-list-item" style={{
                            alignItems: 'flex-start',
                            borderInlineStart: isRejection
                                ? '3px solid var(--color-stamp-red)'
                                : undefined,
                            backgroundColor: isRejection ? 'var(--surface-red-tint)' : undefined,
                        }}>
                        <div style={{ display: 'flex', flexDirection: 'column', gap: '2px', minWidth: 0 }}>
                          <div style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: '8px' }}>
                            <span style={{ fontWeight: 600 }}>
                              {getHistoryEventLabel(entry.event)}
                            </span>
                            {entry.actorName && (<span className="text-sm text-muted">
                                by {entry.actorName}
                                {entry.actorRole
                                ? ` (${entry.actorRole === 'LANDLORD' ? 'Landlord' : 'Caretaker'})`
                                : ''}
                              </span>)}
                          </div>
                          {entry.note && (<p className="text-sm" style={{ color: 'var(--color-ink)' }}>
                              {entry.note}
                            </p>)}
                          {(entry.estimatedCost != null || entry.actualCost != null) && (<div className="text-sm text-muted tabular-nums">
                              {entry.estimatedCost != null && (<>
                                  Est: <PesoAmount amount={entry.estimatedCost}/>
                                </>)}
                              {entry.actualCost != null && (<>
                                  {' · '}Actual: <PesoAmount amount={entry.actualCost}/>
                                </>)}
                            </div>)}
                        </div>
                        <span className="text-sm text-muted tabular-nums" style={{ display: 'inline-flex', alignItems: 'center', gap: '4px', flexShrink: 0 }}>
                          <Clock size={13} aria-hidden="true"/>
                          <span>{formatPhDateTime(entry.timestamp)}</span>
                        </span>
                      </li>);
                })}
                </ol>)}
            </div>
          </div>)}
      </ModalDialog>

      {/* Dispatch Repairer Modal */}
      <ModalDialog open={dispatchTarget !== null} onClose={() => {
            if (!dispatching)
                setDispatchTarget(null);
        }} title="Dispatch repairer" description={dispatchTarget
            ? `Assign a technician for Room ${dispatchTarget.roomNumber} (${dispatchTarget.categoryLabel}).`
            : undefined} size="sm" lightDismiss={false}>
        <form onSubmit={handleDispatchSubmit} noValidate>
          {dispatchErrors.form && (<div style={{ marginBlockEnd: 'var(--space-3)' }}>
              <AlertBanner variant="error" title="Could not dispatch" message={dispatchErrors.form}/>
            </div>)}

          {dispatchTarget && (<div className="transfer-preview">
              <KeyTag roomNumber={dispatchTarget.roomNumber} status={getRoomStatusSafe(dispatchTarget.roomStatus)} size="sm"/>
              <div style={{ minWidth: 0 }}>
                <div style={{ fontWeight: 600 }}>{dispatchTarget.categoryLabel}</div>
                <div className="text-sm text-muted">
                  Estimate: <PesoAmount amount={dispatchTarget.estimatedCost}/>
                </div>
              </div>
            </div>)}

          <FormField id={dNameId} label="Repairer name" required error={dispatchErrors.repairerName}>
            {(fieldProps) => (<input {...fieldProps} type="text" className="form-input" value={dispatchForm.repairerName} onChange={(e) => updateDispatchField('repairerName', e.target.value)} maxLength={150} placeholder="e.g. Mang Rudy Plumbing" disabled={dispatching} required/>)}
          </FormField>

          <FormField id={dContactId} label="Repairer mobile number" required hint={dispatchPhoneCheck?.valid
            ? `Normalized: ${formatPhPhoneDisplay(dispatchPhoneCheck.normalized)}`
            : 'Philippine mobile format: 09XXXXXXXXX or +639XXXXXXXXX.'} error={dispatchErrors.repairerContact}>
            {(fieldProps) => (<input {...fieldProps} type="tel" inputMode="tel" className="form-input tabular-nums" value={dispatchForm.repairerContact} onChange={(e) => updateDispatchField('repairerContact', e.target.value)} placeholder="0917 555 0192" disabled={dispatching} required/>)}
          </FormField>

          <div className="button-row button-row--end" style={{ marginBlockStart: 'var(--space-4)' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setDispatchTarget(null)} disabled={dispatching}>
              Cancel
            </button>
            <button type="submit" className="btn btn-primary" disabled={dispatching}>
              {dispatching ? 'Dispatching…' : 'Dispatch'}
            </button>
          </div>
        </form>
      </ModalDialog>

      {/* Mark Done / Complete Modal */}
      <ModalDialog open={completeTarget !== null} onClose={() => {
            if (!completing)
                setCompleteTarget(null);
        }} title="Mark repair done" description={completeTarget
            ? `Record final cost and completion date for Room ${completeTarget.roomNumber}.`
            : undefined} size="md" lightDismiss={false}>
        <form onSubmit={handleCompleteSubmit} noValidate>
          {completeErrors.form && (<div style={{ marginBlockEnd: 'var(--space-3)' }}>
              <AlertBanner variant="error" title="Action denied" message={completeErrors.form}/>
            </div>)}

          {completeTarget && (<div className="audit-meta-grid">
              <div className="audit-meta-item">
                <span className="audit-meta-label">Room</span>
                <div>
                  <KeyTag roomNumber={completeTarget.roomNumber} status={getRoomStatusSafe(completeTarget.roomStatus)} size="sm"/>
                </div>
              </div>
              <div className="audit-meta-item">
                <span className="audit-meta-label">Estimated cost</span>
                <span className="audit-meta-value">
                  <PesoAmount amount={completeTarget.estimatedCost}/>
                </span>
              </div>
              <div className="audit-meta-item">
                <span className="audit-meta-label">Reported date</span>
                <span className="audit-meta-value tabular-nums">
                  {formatPhDate(completeTarget.reportedDate)}
                </span>
              </div>
            </div>)}

          <div className="form-grid">
            <FormField id={cActualCostId} label="Actual cost (₱)" required error={completeErrors.actualCost}>
              {(fieldProps) => (<input {...fieldProps} type="number" inputMode="decimal" step="0.01" min="0.01" max="1000000" className="form-input tabular-nums" value={completeForm.actualCost} onChange={(e) => updateCompleteField('actualCost', e.target.value)} placeholder="0.00" disabled={completing} required/>)}
            </FormField>

            <FormField id={cResolvedDateId} label="Resolved date" required hint={completeTarget
            ? `Between ${formatPhDate(completeTarget.reportedDate)} and today.`
            : undefined} error={completeErrors.resolvedDate}>
              {(fieldProps) => (<input {...fieldProps} type="date" className="form-input tabular-nums" value={completeForm.resolvedDate} min={completeTarget?.reportedDate} max={todayIso} onChange={(e) => updateCompleteField('resolvedDate', e.target.value)} disabled={completing} required/>)}
            </FormField>
          </div>

          {/* Live Estimated vs Actual Variance */}
          {completeTarget && completeVariance && (<div style={{ marginBlockStart: 'var(--space-3)' }}>
              <div className="audit-meta-grid" style={{
                marginBlockEnd: !isLandlord && completeVariance.exceedsCaretakerCap ? 'var(--space-3)' : 0,
            }}>
                <div className="audit-meta-item">
                  <span className="audit-meta-label">Estimated</span>
                  <span className="audit-meta-value">
                    <PesoAmount amount={completeTarget.estimatedCost}/>
                  </span>
                </div>
                <div className="audit-meta-item">
                  <span className="audit-meta-label">Actual</span>
                  <span className="audit-meta-value">
                    <PesoAmount amount={parsedActualCost}/>
                  </span>
                </div>
                <div className="audit-meta-item">
                  <span className="audit-meta-label">Variance</span>
                  <span className="audit-meta-value tabular-nums" style={{
                fontWeight: 600,
                color: completeVariance.variance > 0
                    ? 'var(--color-stamp-red)'
                    : completeVariance.variance < 0
                        ? 'var(--color-stamp-green)'
                        : 'var(--color-ink)',
            }}>
                    {formatVarianceText(completeVariance.variance, completeVariance.percent)}
                  </span>
                </div>
              </div>

              {!isLandlord && completeVariance.exceedsCaretakerCap && (<AlertBanner variant="warning" title="Exceeds +20% Caretaker completion cap" message={`Actual cost is more than 20% above the estimate (maximum ${formatPeso(completeVariance.caretakerMaxCost)} for Caretakers). Only the Landlord can complete this repair.`}/>)}
            </div>)}

          <div className="button-row button-row--end" style={{ marginBlockStart: 'var(--space-4)' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setCompleteTarget(null)} disabled={completing}>
              Cancel
            </button>
            <button type="submit" className="btn btn-primary" disabled={completing || (!isLandlord && Boolean(completeVariance?.exceedsCaretakerCap))}>
              {completing ? 'Completing…' : 'Mark done'}
            </button>
          </div>
        </form>
      </ModalDialog>

      {/* Cancel Confirm Dialog (Landlord only, reason required) */}
      <ConfirmDialog open={cancelTarget !== null} onClose={() => setCancelTarget(null)} onConfirm={handleConfirmCancel} title="Cancel repair request" message={cancelTarget
            ? `Cancel the ${cancelTarget.categoryLabel} repair for Room ${cancelTarget.roomNumber}? This will be recorded in the audit trail.`
            : ''} confirmLabel="Cancel request" cancelLabel="Keep request" variant="danger" requireReason minReasonLength={5} reasonLabel="Cancellation reason" reasonPlaceholder="Explain why this repair is being cancelled" loading={cancelling}/>

      {/* Delete Confirm Dialog (Landlord only, pending requests only) */}
      <ConfirmDialog open={deleteTarget !== null} onClose={() => setDeleteTarget(null)} onConfirm={handleConfirmDelete} title="Delete repair request" message={deleteTarget
            ? `Permanently delete this pending ${deleteTarget.categoryLabel} request for Room ${deleteTarget.roomNumber} (${formatPeso(deleteTarget.estimatedCost)})? This action cannot be undone.`
            : ''} confirmLabel="Delete request" cancelLabel="Keep request" variant="danger" loading={deleting}/>

      {/* Auto-approve Limit Settings Modal (Landlord only) */}
      {isLandlord && (<ModalDialog open={limitModalOpen} onClose={() => {
                if (!savingLimit)
                    setLimitModalOpen(false);
            }} title="Repair auto-approve limit" description="Requests with an estimated cost at or below this amount are approved automatically." size="sm" lightDismiss={false}>
          <form onSubmit={handleSaveAutoApproveLimit} noValidate>
            <FormField id={limitFieldId} label="Auto-approve limit (₱)" required hint="Set to 0.00 to require Landlord approval for every repair request." error={limitError}>
              {(fieldProps) => (<input {...fieldProps} type="number" inputMode="decimal" step="0.01" min="0" max="1000000" className="form-input tabular-nums" value={limitInput} onChange={(e) => {
                    setLimitInput(e.target.value);
                    setLimitError(e.target.value.trim() ? (validateLimitInput(e.target.value) ?? null) : null);
                }} disabled={savingLimit} required/>)}
            </FormField>

            <div className="button-row button-row--end" style={{ marginBlockStart: 'var(--space-4)' }}>
              <button type="button" className="btn btn-secondary" onClick={() => setLimitModalOpen(false)} disabled={savingLimit}>
                Cancel
              </button>
              <button type="submit" className="btn btn-primary" disabled={savingLimit}>
                {savingLimit ? 'Saving…' : 'Save limit'}
              </button>
            </div>
          </form>
        </ModalDialog>)}
    </AppShell>);
}
