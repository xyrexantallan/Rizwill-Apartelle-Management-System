import { useEffect, useId, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { AlertCircle, AlertTriangle, Clock, Eye, LogOut, Pencil, RotateCcw, Search, ShieldAlert, Trash2, UserCheck, UserPlus, } from 'lucide-react';
import { apiDelete, apiGet, apiPost, apiPut, ApiError, buildQueryString } from '../api/client';
import { AlertBanner, AppShell, ConfirmDialog, EmptyState, FormField, KeyTag, LoadingState, ModalDialog, Pagination, ResponsiveTable, RubberStamp, StatusChip, } from '../components';
import { useAuth } from '../context/useAuth';
import '../styles/pages-ops.css';
import { formatElapsedMinutes, formatPhDate, formatPhDateTime, formatPhPhoneDisplay, formatPhTime, validatePersonName, } from '../utils/format';
const PAGE_SIZE = 15;
const MATCH_TYPE_LABELS = {
    NONE: 'None',
    EXACT_PHONE: 'Matched blocklist by exact phone number',
    EXACT_NAME: 'Matched blocklist by exact full name',
    INVALID_FAKE_PHONE: 'Invalid or placeholder mobile number',
    SIMILAR_NAME: 'Possible name match on blocklist',
    SIMILAR_PHONE: 'Possible phone match (1 digit differs)',
};
const CATEGORY_LABELS = {
    THEFT: 'Theft',
    HARASSMENT: 'Harassment',
    UNPAID_DEBT: 'Unpaid debt',
    DISTURBANCE: 'Disturbance',
    OTHER: 'Other',
};
const DEFAULT_CHECKIN = {
    visitorName: '',
    contactNumber: '',
    purpose: '',
    tenantId: '',
    idVerified: false,
    hostConfirmed: false,
};
function toDatetimeLocalValue(iso) {
    if (!iso)
        return '';
    return iso.slice(0, 16);
}
function normalizeDatetimeLocalForApi(value) {
    const trimmed = (value ?? '').trim();
    if (!trimmed)
        return null;
    if (trimmed.length === 16)
        return `${trimmed}:00`;
    return trimmed.slice(0, 19);
}
function getNowPhDatetimeLocal() {
    const parts = new Intl.DateTimeFormat('en-CA', {
        timeZone: 'Asia/Manila',
        year: 'numeric',
        month: '2-digit',
        day: '2-digit',
        hour: '2-digit',
        minute: '2-digit',
        hour12: false,
    }).formatToParts(new Date());
    const find = (type, fb) => parts.find((p) => p.type === type)?.value ?? fb;
    const hour = find('hour', '00') === '24' ? '00' : find('hour', '00');
    return `${find('year', '2026')}-${find('month', '01')}-${find('day', '01')}T${hour}:${find('minute', '00')}`;
}
export function VisitorLogPage() {
    const { isLandlord } = useAuth();
    const [searchParams, setSearchParams] = useSearchParams();
    const [visitorsPage, setVisitorsPage] = useState(null);
    const [summary, setSummary] = useState(null);
    const [activeTenants, setActiveTenants] = useState([]);
    const [loading, setLoading] = useState(true);
    const [loadError, setLoadError] = useState(null);
    const [banner, setBanner] = useState(null);
    // Filters
    const [searchInput, setSearchInput] = useState('');
    const [searchQuery, setSearchQuery] = useState('');
    const [dateFrom, setDateFrom] = useState('');
    const [dateTo, setDateTo] = useState('');
    const [tenantFilter, setTenantFilter] = useState('');
    const [currentlyInside, setCurrentlyInside] = useState(false);
    const [deniedOnly, setDeniedOnly] = useState(() => searchParams.get('denied') === '1');
    const [deniedByNameOnly, setDeniedByNameOnly] = useState(false);
    const [page, setPage] = useState(0);
    const [refreshTick, setRefreshTick] = useState(0);
    // Record visitor modal
    const [recordOpen, setRecordOpen] = useState(() => searchParams.get('new') === '1');
    const [checkIn, setCheckIn] = useState(DEFAULT_CHECKIN);
    const [checkInErrors, setCheckInErrors] = useState({});
    const [submittingCheckIn, setSubmittingCheckIn] = useState(false);
    const submittingCheckInRef = useRef(false);
    const [checkInResult, setCheckInResult] = useState(null);
    // Autocomplete suggestions
    const [suggestions, setSuggestions] = useState([]);
    const [showSuggestions, setShowSuggestions] = useState(false);
    const [activeSuggestionIdx, setActiveSuggestionIdx] = useState(-1);
    const [selectedPriorDenials, setSelectedPriorDenials] = useState(0);
    // Detail & edit modal
    const [detailVisitor, setDetailVisitor] = useState(null);
    const [detailLoading, setDetailLoading] = useState(false);
    const [detailError, setDetailError] = useState(null);
    const detailReqRef = useRef(0);
    const [editingDetail, setEditingDetail] = useState(false);
    const [editForm, setEditForm] = useState(null);
    const [editError, setEditError] = useState(null);
    const [savingEdit, setSavingEdit] = useState(false);
    const savingEditRef = useRef(false);
    // Quick time-out & delete states
    const [timingOutId, setTimingOutId] = useState(null);
    const timingOutRef = useRef(false);
    const [deleteTarget, setDeleteTarget] = useState(null);
    const [deleting, setDeleting] = useState(false);
    const deletingRef = useRef(false);
    const searchId = useId();
    const fromId = useId();
    const toId = useId();
    const tenantFilterId = useId();
    const vNameId = useId();
    const vSuggestionsId = `${vNameId}-suggestions`;
    const vPhoneId = useId();
    const vPurposeId = useId();
    const vTenantId = useId();
    const vIdVerifiedId = useId();
    const vHostId = useId();
    const eNameId = useId();
    const ePhoneId = useId();
    const ePurposeId = useId();
    const eTenantId = useId();
    const eIdVerifiedId = useId();
    const eTimeOutId = useId();
    const eHostId = useId();
    const vNameRef = useRef(null);
    const vPurposeRef = useRef(null);
    const vTenantRef = useRef(null);
    const vIdVerifiedRef = useRef(null);
    // Handle ?new=1 and ?denied=1 quick links (both on mount and while already mounted)
    const newParam = searchParams.get('new');
    const deniedParam = searchParams.get('denied');
    useEffect(() => {
        const wantNew = newParam === '1';
        const wantDenied = deniedParam === '1';
        if (!wantNew && !wantDenied)
            return;
        let cancelled = false;
        void Promise.resolve().then(() => {
            if (cancelled)
                return;
            if (wantNew) {
                setCheckIn(DEFAULT_CHECKIN);
                setCheckInErrors({});
                setCheckInResult(null);
                setSuggestions([]);
                setShowSuggestions(false);
                setActiveSuggestionIdx(-1);
                setSelectedPriorDenials(0);
                setRecordOpen(true);
            }
            if (wantDenied) {
                setDeniedOnly(true);
                setDeniedByNameOnly(false);
                setCurrentlyInside(false);
                setPage(0);
            }
            setSearchParams((prev) => {
                const next = new URLSearchParams(prev);
                next.delete('new');
                next.delete('denied');
                return next;
            }, { replace: true });
        });
        return () => {
            cancelled = true;
        };
    }, [newParam, deniedParam, setSearchParams]);
    // Load visitors, summary, and active tenants
    useEffect(() => {
        let cancelled = false;
        const qs = buildQueryString({
            name: searchQuery || undefined,
            dateFrom: dateFrom || undefined,
            dateTo: dateTo || undefined,
            tenantId: tenantFilter || undefined,
            currentlyInside: currentlyInside ? true : undefined,
            denied: deniedOnly ? true : undefined,
            deniedByName: deniedByNameOnly ? true : undefined,
            page,
            size: PAGE_SIZE,
        });
        Promise.all([
            apiGet(`/visitors${qs}`),
            apiGet('/visitors/summary'),
            apiGet('/tenants/active'),
        ])
            .then(([paged, sum, tenants]) => {
            if (cancelled)
                return;
            setVisitorsPage(paged);
            setSummary(sum);
            setActiveTenants(tenants);
            setLoadError(null);
        })
            .catch((err) => {
            if (cancelled)
                return;
            setLoadError(err instanceof ApiError ? err.message : 'Unable to load visitor log right now.');
        })
            .finally(() => {
            if (!cancelled)
                setLoading(false);
        });
        return () => {
            cancelled = true;
        };
    }, [
        searchQuery,
        dateFrom,
        dateTo,
        tenantFilter,
        currentlyInside,
        deniedOnly,
        deniedByNameOnly,
        page,
        refreshTick,
    ]);
    // Debounced returning visitor autocomplete (~200ms)
    useEffect(() => {
        if (!recordOpen)
            return;
        const q = checkIn.visitorName.trim();
        if (q.length < 2) {
            return;
        }
        let cancelled = false;
        const timer = window.setTimeout(() => {
            apiGet(`/visitors/suggest${buildQueryString({ q })}`)
                .then((items) => {
                if (!cancelled) {
                    setSuggestions(items);
                    setActiveSuggestionIdx(-1);
                }
            })
                .catch(() => {
                if (!cancelled) {
                    setSuggestions([]);
                    setActiveSuggestionIdx(-1);
                }
            });
        }, 200);
        return () => {
            cancelled = true;
            window.clearTimeout(timer);
        };
    }, [checkIn.visitorName, recordOpen]);
    const reloadVisitors = () => {
        setLoading(true);
        setRefreshTick((t) => t + 1);
    };
    const openRecordModal = () => {
        setCheckIn(DEFAULT_CHECKIN);
        setCheckInErrors({});
        setCheckInResult(null);
        setSuggestions([]);
        setShowSuggestions(false);
        setActiveSuggestionIdx(-1);
        setSelectedPriorDenials(0);
        setRecordOpen(true);
    };
    const closeRecordModal = () => {
        if (submittingCheckIn || submittingCheckInRef.current)
            return;
        setRecordOpen(false);
        setCheckInResult(null);
        setSuggestions([]);
        setShowSuggestions(false);
        setActiveSuggestionIdx(-1);
    };
    const handleSelectSuggestion = (item) => {
        setCheckIn((prev) => ({
            ...prev,
            visitorName: item.visitorName,
            contactNumber: item.contactNumber ?? '',
        }));
        setSelectedPriorDenials(item.previouslyDeniedCount);
        setShowSuggestions(false);
        setActiveSuggestionIdx(-1);
        setSuggestions([]);
        setCheckInErrors((prev) => ({ ...prev, visitorName: undefined, contactNumber: undefined }));
    };
    const submitCheckIn = async (proceedDespiteWarning) => {
        if (submittingCheckInRef.current)
            return;
        const errors = {};
        const nameRes = validatePersonName(checkIn.visitorName, {
            requireTwoParts: false,
            minLength: 2,
            label: 'Visitor name',
        });
        if (!nameRes.valid) {
            errors.visitorName = nameRes.error;
        }
        const trimmedPurpose = checkIn.purpose.trim();
        if (!trimmedPurpose) {
            errors.purpose = 'Purpose of visit is required.';
        }
        else if (trimmedPurpose.length < 2 || !/\p{L}/u.test(trimmedPurpose)) {
            errors.purpose = 'Purpose of visit must contain valid text (at least 2 characters).';
        }
        if (!checkIn.tenantId)
            errors.tenantId = 'Select the tenant being visited.';
        if (!checkIn.idVerified) {
            errors.idVerified = 'Confirm that you visually checked a valid physical ID matching the visitor name.';
        }
        setCheckInErrors(errors);
        if (errors.visitorName) {
            vNameRef.current?.focus();
            return;
        }
        if (errors.tenantId) {
            vTenantRef.current?.focus();
            return;
        }
        if (errors.purpose) {
            vPurposeRef.current?.focus();
            return;
        }
        if (errors.idVerified) {
            vIdVerifiedRef.current?.focus();
            return;
        }
        submittingCheckInRef.current = true;
        setSubmittingCheckIn(true);
        setCheckInErrors({});
        try {
            const trimmedPhone = checkIn.contactNumber.trim();
            const response = await apiPost('/visitors/check-in', {
                visitorName: checkIn.visitorName.trim(),
                contactNumber: trimmedPhone || null,
                purpose: trimmedPurpose,
                tenantId: Number(checkIn.tenantId),
                idVerified: checkIn.idVerified,
                hostConfirmed: checkIn.hostConfirmed,
                proceedDespiteWarning,
            });
            if (response.decision === 'ALLOWED') {
                setRecordOpen(false);
                setCheckInResult(null);
                setBanner({
                    variant: 'success',
                    message: proceedDespiteWarning
                        ? `Visitor recorded with warning acknowledged (${checkIn.visitorName.trim()}).`
                        : `Visitor recorded (${checkIn.visitorName.trim()}).`,
                });
                setPage(0);
                reloadVisitors();
            }
            else if (response.decision === 'DENIED') {
                setCheckInResult(response);
                // Denied entry is saved in DB — immediately refresh log behind modal
                reloadVisitors();
            }
            else if (response.decision === 'WARNING') {
                setCheckInResult(response);
            }
        }
        catch (err) {
            if (err instanceof ApiError) {
                setCheckInErrors({
                    form: err.message,
                    visitorName: err.fieldErrors?.visitorName,
                    contactNumber: err.fieldErrors?.contactNumber,
                    purpose: err.fieldErrors?.purpose,
                    tenantId: err.fieldErrors?.tenantId,
                });
            }
            else {
                setCheckInErrors({ form: 'Unable to record visitor right now. Please try again.' });
            }
        }
        finally {
            submittingCheckInRef.current = false;
            setSubmittingCheckIn(false);
        }
    };
    const handleCheckInFormSubmit = (event) => {
        event.preventDefault();
        void submitCheckIn(false);
    };
    // Quick time-out
    const handleTimeOut = async (visitorId, visitorName) => {
        if (timingOutRef.current)
            return;
        timingOutRef.current = true;
        setTimingOutId(visitorId);
        try {
            const updated = await apiPost(`/visitors/${visitorId}/time-out`, {});
            setBanner({ variant: 'success', message: `Time out recorded for ${visitorName}.` });
            if (detailVisitor?.id === visitorId) {
                setDetailVisitor(updated);
            }
            reloadVisitors();
        }
        catch (err) {
            setBanner({
                variant: 'error',
                message: err instanceof ApiError ? err.message : 'Unable to record time out right now.',
            });
        }
        finally {
            timingOutRef.current = false;
            setTimingOutId(null);
        }
    };
    // Open detail modal (loads FULL unmasked contact number)
    const openDetailModal = (visitorId) => {
        const reqId = ++detailReqRef.current;
        setDetailLoading(true);
        setDetailError(null);
        setEditingDetail(false);
        setEditForm(null);
        setEditError(null);
        apiGet(`/visitors/${visitorId}`)
            .then((detail) => {
            if (detailReqRef.current !== reqId)
                return;
            setDetailVisitor(detail);
        })
            .catch((err) => {
            if (detailReqRef.current !== reqId)
                return;
            setDetailError(err instanceof ApiError ? err.message : 'Unable to load visitor details right now.');
        })
            .finally(() => {
            if (detailReqRef.current === reqId)
                setDetailLoading(false);
        });
    };
    const closeDetailModal = () => {
        if (savingEdit || savingEditRef.current)
            return;
        detailReqRef.current += 1;
        setDetailVisitor(null);
        setDetailLoading(false);
        setDetailError(null);
        setEditingDetail(false);
    };
    const startEditingDetail = () => {
        if (!detailVisitor)
            return;
        setEditForm({
            visitorName: detailVisitor.visitorName,
            contactNumber: detailVisitor.contactNumber ?? '',
            purpose: detailVisitor.purpose,
            tenantId: String(detailVisitor.tenantId),
            idVerified: Boolean(detailVisitor.idVerified),
            hostConfirmed: detailVisitor.hostConfirmed,
            timeOut: toDatetimeLocalValue(detailVisitor.timeOut),
        });
        setEditError(null);
        setEditingDetail(true);
    };
    const handleSaveDetailEdit = async (event) => {
        event.preventDefault();
        if (!detailVisitor || !editForm || savingEditRef.current)
            return;
        const nameRes = validatePersonName(editForm.visitorName, {
            requireTwoParts: false,
            minLength: 2,
            label: 'Visitor name',
        });
        if (!nameRes.valid) {
            setEditError(nameRes.error);
            return;
        }
        const trimmedPurpose = editForm.purpose.trim();
        if (trimmedPurpose.length < 2 || !/\p{L}/u.test(trimmedPurpose)) {
            setEditError('Purpose of visit must contain valid text (at least 2 characters).');
            return;
        }
        if (detailVisitor.status === 'ALLOWED' && !editForm.idVerified) {
            setEditError('Physical ID verification is required for allowed visitors.');
            return;
        }
        const normalizedTimeOut = normalizeDatetimeLocalForApi(editForm.timeOut);
        if (normalizedTimeOut) {
            const minTimeIn = detailVisitor.timeIn ? detailVisitor.timeIn.slice(0, 19) : '';
            if (minTimeIn && normalizedTimeOut < minTimeIn) {
                setEditError('Time out cannot be earlier than time in.');
                return;
            }
            if (normalizedTimeOut.slice(0, 16) > getNowPhDatetimeLocal()) {
                setEditError('Time out cannot be in the future.');
                return;
            }
        }
        savingEditRef.current = true;
        setSavingEdit(true);
        setEditError(null);
        try {
            const trimmedEditPhone = editForm.contactNumber.trim();
            const updated = await apiPut(`/visitors/${detailVisitor.id}`, {
                visitorName: editForm.visitorName.trim(),
                contactNumber: trimmedEditPhone || null,
                purpose: trimmedPurpose,
                tenantId: Number(editForm.tenantId),
                idVerified: editForm.idVerified,
                hostConfirmed: editForm.hostConfirmed,
                timeOut: normalizedTimeOut,
            });
            setDetailVisitor(updated);
            setEditingDetail(false);
            setBanner({ variant: 'success', message: 'Visitor log updated.' });
            reloadVisitors();
        }
        catch (err) {
            setEditError(err instanceof ApiError ? err.message : 'Unable to update visitor log right now.');
        }
        finally {
            savingEditRef.current = false;
            setSavingEdit(false);
        }
    };
    const handleConfirmDelete = async () => {
        if (!deleteTarget || deletingRef.current)
            return;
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
        }
        catch (err) {
            setDeleteTarget(null);
            setBanner({
                variant: 'error',
                message: err instanceof ApiError ? err.message : 'Unable to delete visitor record.',
            });
        }
        finally {
            deletingRef.current = false;
            setDeleting(false);
        }
    };
    const handleFilterSubmit = (event) => {
        event.preventDefault();
        setPage(0);
        setSearchQuery(searchInput.trim());
    };
    const hasFilters = Boolean(searchQuery ||
        dateFrom ||
        dateTo ||
        tenantFilter ||
        currentlyInside ||
        deniedOnly ||
        deniedByNameOnly);
    const handleClearFilters = () => {
        setSearchInput('');
        setSearchQuery('');
        setDateFrom('');
        setDateTo('');
        setTenantFilter('');
        setCurrentlyInside(false);
        setDeniedOnly(false);
        setDeniedByNameOnly(false);
        setPage(0);
    };
    const visitors = visitorsPage?.content ?? [];
    return (<AppShell title="Visitor log" subtitle="Who came today, who is still inside, and who was turned away" headerActions={<button type="button" className="btn btn-sm btn-primary" onClick={openRecordModal}>
          <UserPlus size={15} aria-hidden="true"/>
          <span>Record visitor</span>
        </button>}>
      {banner && (<AlertBanner variant={banner.variant} title={banner.variant === 'error' ? 'Action denied' : undefined} message={banner.message} onDismiss={() => setBanner(null)}/>)}

      {/* Plain-text summary line (NO stat card row) */}
      {summary && (<div className="ledger-toolbar-row">
          <p className="ledger-summary-line">
            <strong>{summary.visitorsToday}</strong>{' '}
            {summary.visitorsToday === 1 ? 'visitor' : 'visitors'} today ·{' '}
            <strong>{summary.currentlyInside}</strong> currently inside ·{' '}
            <strong>{summary.deniedToday}</strong> denied today
          </p>
          {summary.previousDayOpenCount > 0 && (<StatusChip status="WARNING" label={`${summary.previousDayOpenCount} open ${summary.previousDayOpenCount === 1 ? 'visit' : 'visits'} from a previous day`}/>)}
        </div>)}

      {/* Quick filter toggles */}
      <div className="filter-chips-row" role="group" aria-label="Quick visitor filters">
        <button type="button" className="filter-chip" aria-pressed={currentlyInside} onClick={() => {
            setCurrentlyInside((v) => !v);
            setDeniedOnly(false);
            setDeniedByNameOnly(false);
            setPage(0);
        }}>
          <Clock size={14} aria-hidden="true"/>
          <span>Currently inside</span>
        </button>

        <button type="button" className="filter-chip filter-chip--red" aria-pressed={deniedOnly} onClick={() => {
            setDeniedOnly((v) => !v);
            setCurrentlyInside(false);
            setPage(0);
        }}>
          <ShieldAlert size={14} aria-hidden="true"/>
          <span>Denied</span>
        </button>

        <button type="button" className="filter-chip filter-chip--red" aria-pressed={deniedByNameOnly} onClick={() => {
            setDeniedByNameOnly((v) => !v);
            setCurrentlyInside(false);
            setPage(0);
        }}>
          <AlertTriangle size={14} aria-hidden="true"/>
          <span>Denied by name</span>
        </button>
      </div>

      {/* Search & filter controls */}
      <search>
        <form className="filter-bar" onSubmit={handleFilterSubmit}>
          <div className="filter-field" style={{ flex: '2 1 200px' }}>
            <label htmlFor={searchId}>Search visitor name</label>
            <input id={searchId} type="search" className="form-input" value={searchInput} onChange={(e) => setSearchInput(e.target.value)} placeholder="Visitor name or purpose"/>
          </div>

          <div className="filter-field">
            <label htmlFor={tenantFilterId}>Tenant visited</label>
            <select id={tenantFilterId} className="form-select" value={tenantFilter} onChange={(e) => {
            setTenantFilter(e.target.value);
            setPage(0);
        }}>
              <option value="">All tenants</option>
              {activeTenants.map((t) => (<option key={t.id} value={String(t.id)}>
                  {t.fullName}
                  {t.roomNumber ? ` (Room ${t.roomNumber})` : ''}
                </option>))}
            </select>
          </div>

          <div className="filter-field">
            <label htmlFor={fromId}>Date from</label>
            <input id={fromId} type="date" className="form-input tabular-nums" value={dateFrom} max={dateTo || undefined} onChange={(e) => {
            setDateFrom(e.target.value);
            setPage(0);
        }}/>
          </div>

          <div className="filter-field">
            <label htmlFor={toId}>Date to</label>
            <input id={toId} type="date" className="form-input tabular-nums" value={dateTo} min={dateFrom || undefined} onChange={(e) => {
            setDateTo(e.target.value);
            setPage(0);
        }}/>
          </div>

          <div className="button-row">
            <button type="submit" className="btn btn-secondary">
              <Search size={16} aria-hidden="true"/>
              <span>Filter</span>
            </button>
            {hasFilters && (<button type="button" className="btn btn-ghost" onClick={handleClearFilters}>
                <RotateCcw size={15} aria-hidden="true"/>
                <span>Clear</span>
              </button>)}
          </div>
        </form>
      </search>

      {loadError && (<AlertBanner variant="error" title="Could not load visitor log" message={loadError}/>)}

      {loading ? (<LoadingState label="Loading visitor log"/>) : visitors.length === 0 ? (<EmptyState title="No visitor entries found" description={hasFilters
                ? 'No visitor records match your active search or filters.'
                : 'Record every guest check-in here for instant blocklist screening and occupancy tracking.'} action={hasFilters ? (<button type="button" className="btn btn-secondary" onClick={handleClearFilters}>
                Clear filters
              </button>) : (<button type="button" className="btn btn-primary" onClick={openRecordModal}>
                Record visitor
              </button>)}/>) : (<>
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
                return (<tr key={v.id}>
                    <td data-label="Room">
                      {v.roomNumberSnapshot ? (<KeyTag roomNumber={v.roomNumberSnapshot} status={v.roomStatusSnapshot ?? 'OCCUPIED'} size="sm"/>) : (<span className="text-sm text-muted">—</span>)}
                    </td>
                    <th scope="row" data-label="Visitor">
                      <div>
                        <strong>{v.visitorName}</strong>
                        <div className="text-sm text-muted">
                          {v.purpose}
                        </div>
                      </div>
                    </th>
                    <td data-label="Phone" className="col-phone">
                      {v.contactNumber || '—'}
                    </td>
                    <td data-label="Visiting">
                      <div>{v.tenantName}</div>
                      {v.hostConfirmed && (<div className="text-sm text-muted">Host confirmed</div>)}
                    </td>
                    <td data-label="Time in / out" className="col-date">
                      <div>{formatPhDateTime(v.timeIn)}</div>
                      {v.status === 'ALLOWED' &&
                        (v.timeOut ? (<div className="text-sm text-muted">
                            Out {formatPhTime(v.timeOut)}
                          </div>) : (<div className="text-sm" style={{ fontWeight: 600 }}>
                            {formatElapsedMinutes(v.elapsedMinutes)}
                          </div>))}
                    </td>
                    <td data-label="Status">
                      <div style={{ display: 'flex', flexWrap: 'wrap', gap: '4px' }}>
                        <StatusChip status={v.status}/>
                        {v.warningAcknowledged && (<StatusChip status="WARNING" label="Near-match override"/>)}
                        {v.flaggedPreviousDay && (<StatusChip status="WARNING" label="Open from previous day"/>)}
                      </div>
                    </td>
                    <td data-label="Actions" className="col-actions">
                      <div className="row-actions">
                        {isInside && (<button type="button" className="btn btn-sm btn-primary" disabled={timingOutId === v.id} onClick={() => void handleTimeOut(v.id, v.visitorName)}>
                            <LogOut size={14} aria-hidden="true"/>
                            <span>{timingOutId === v.id ? 'Timing out…' : 'Time out'}</span>
                          </button>)}
                        <button type="button" className="btn btn-sm btn-secondary" onClick={() => openDetailModal(v.id)} aria-label={`View details for ${v.visitorName}`}>
                          <Eye size={14} aria-hidden="true"/>
                          <span>Details</span>
                        </button>
                      </div>
                    </td>
                  </tr>);
            })}
            </tbody>
          </ResponsiveTable>

          {visitorsPage && (<Pagination page={visitorsPage.page} totalPages={visitorsPage.totalPages} totalElements={visitorsPage.totalElements} size={visitorsPage.size} onPageChange={setPage}/>)}
        </>)}

      {/* Record Visitor Check-In Modal */}
      <ModalDialog open={recordOpen} onClose={closeRecordModal} title="Record visitor" description="Screens the visitor against the active blocklist before allowing entry." size="md" lightDismiss={!submittingCheckIn && checkInResult?.decision !== 'WARNING'} busy={submittingCheckIn}>
        {/* Full-width stamp-red DENIED panel */}
        {checkInResult?.decision === 'DENIED' && (<div className="visitor-denied-panel" role="alert">
            <div className="visitor-denied-header">
              <div>
                <h2 style={{ color: 'var(--color-stamp-red)', marginBlockEnd: '4px' }}>
                  Entry denied
                </h2>
                <p className="prose">{checkInResult.message}</p>
                <p className="text-sm text-muted" style={{ marginBlockStart: '4px' }}>
                  {MATCH_TYPE_LABELS[checkInResult.matchType] ?? checkInResult.matchType} — this
                  denied attempt has been recorded in the visitor log.
                </p>
              </div>
              <RubberStamp variant="DENIED" size="md" animate/>
            </div>

            {checkInResult.matchedBlocklistEntry && (<div className="matched-entry-box">
                <div>
                  <div className="audit-meta-label">Blocklist name</div>
                  <strong>{checkInResult.matchedBlocklistEntry.fullName}</strong>
                </div>
                <div>
                  <div className="audit-meta-label">Category</div>
                  <strong>
                    {CATEGORY_LABELS[checkInResult.matchedBlocklistEntry.reasonCategory]}
                  </strong>
                </div>
                <div>
                  <div className="audit-meta-label">Duration</div>
                  <strong>
                    {checkInResult.matchedBlocklistEntry.permanent
                    ? 'Permanent'
                    : `Until ${formatPhDate(checkInResult.matchedBlocklistEntry.expiresAt)}`}
                  </strong>
                </div>
                <div style={{ gridColumn: '1 / -1' }}>
                  <div className="audit-meta-label">Reason</div>
                  <div>{checkInResult.matchedBlocklistEntry.reason}</div>
                </div>
              </div>)}

            <div className="button-row button-row--end">
              <button type="button" className="btn btn-secondary" onClick={openRecordModal}>
                Record another visitor
              </button>
              <button type="button" className="btn btn-primary" onClick={closeRecordModal}>
                Close
              </button>
            </div>
          </div>)}

        {/* Brass Near-Match WARNING panel with Proceed anyway / Cancel */}
        {checkInResult?.decision === 'WARNING' && (<div className="visitor-warning-panel" role="alert">
            <div className="visitor-denied-header">
              <div>
                <h2 style={{ marginBlockEnd: '4px' }}>Possible blocklist match</h2>
                <p className="prose">{checkInResult.message}</p>
                <p className="text-sm text-muted" style={{ marginBlockStart: '4px' }}>
                  {MATCH_TYPE_LABELS[checkInResult.matchType] ?? checkInResult.matchType}. Verify
                  the visitor&apos;s identity before deciding whether to allow entry.
                </p>
              </div>
              <StatusChip status="WARNING" label="Near match" size="md"/>
            </div>

            {checkInResult.matchedBlocklistEntry && (<div className="matched-entry-box">
                <div>
                  <div className="audit-meta-label">Blocklist name</div>
                  <strong>{checkInResult.matchedBlocklistEntry.fullName}</strong>
                </div>
                <div>
                  <div className="audit-meta-label">Phone on file</div>
                  <strong className="tabular-nums">
                    {checkInResult.matchedBlocklistEntry.contactNumber
                    ? formatPhPhoneDisplay(checkInResult.matchedBlocklistEntry.contactNumber)
                    : 'No phone on file'}
                  </strong>
                </div>
                <div>
                  <div className="audit-meta-label">Category</div>
                  <strong>
                    {CATEGORY_LABELS[checkInResult.matchedBlocklistEntry.reasonCategory]}
                  </strong>
                </div>
                <div style={{ gridColumn: '1 / -1' }}>
                  <div className="audit-meta-label">Reason</div>
                  <div>{checkInResult.matchedBlocklistEntry.reason}</div>
                </div>
              </div>)}

            <div className="button-row button-row--end">
              <button type="button" className="btn btn-secondary" disabled={submittingCheckIn} onClick={() => setCheckInResult(null)} autoFocus>
                Cancel
              </button>
              <button type="button" className="btn btn-primary" disabled={submittingCheckIn} onClick={() => void submitCheckIn(true)}>
                <UserCheck size={16} aria-hidden="true"/>
                <span>{submittingCheckIn ? 'Recording…' : 'Proceed anyway'}</span>
              </button>
            </div>
          </div>)}

        {/* Standard Check-In Form (single-column, fast mobile flow) */}
        {!checkInResult && (<form className="visitor-checkin-form" onSubmit={handleCheckInFormSubmit} noValidate>
            {checkInErrors.form && (<div style={{ marginBlockEnd: 'var(--space-3)' }}>
                <AlertBanner variant="error" title="Check-in denied" message={checkInErrors.form}/>
              </div>)}

            {selectedPriorDenials > 0 && (<div style={{ marginBlockEnd: 'var(--space-3)' }}>
                <AlertBanner variant="warning" message={`Returning visitor notice: previously denied ${selectedPriorDenials} ${selectedPriorDenials === 1 ? 'time' : 'times'}.`}/>
              </div>)}

            <FormField id={vNameId} label="Visitor full name" required error={checkInErrors.visitorName}>
              {(fieldProps) => {
                const isSuggestionsOpen = showSuggestions && suggestions.length > 0;
                const activeOptionId = isSuggestionsOpen && activeSuggestionIdx >= 0 && activeSuggestionIdx < suggestions.length
                    ? `${vSuggestionsId}-opt-${activeSuggestionIdx}`
                    : undefined;
                return (<div className="autocomplete-wrap">
                  <input {...fieldProps} ref={vNameRef} type="text" role="combobox" aria-autocomplete="list" aria-expanded={isSuggestionsOpen} aria-controls={isSuggestionsOpen ? vSuggestionsId : undefined} aria-activedescendant={activeOptionId} className="form-input" value={checkIn.visitorName} onChange={(e) => {
                    const val = e.target.value;
                    setCheckIn((prev) => ({ ...prev, visitorName: val }));
                    setSelectedPriorDenials(0);
                    setActiveSuggestionIdx(-1);
                    setShowSuggestions(val.trim().length >= 2);
                    if (val.trim().length < 2)
                        setSuggestions([]);
                    if (checkInErrors.visitorName) {
                        setCheckInErrors((p) => ({ ...p, visitorName: undefined }));
                    }
                }} onFocus={() => {
                    if (suggestions.length > 0)
                        setShowSuggestions(true);
                }} onBlur={() => {
                    window.setTimeout(() => {
                        setShowSuggestions(false);
                        setActiveSuggestionIdx(-1);
                    }, 180);
                }} onKeyDown={(e) => {
                    if (!isSuggestionsOpen) {
                        if (e.key === 'ArrowDown' && suggestions.length > 0) {
                            e.preventDefault();
                            setShowSuggestions(true);
                            setActiveSuggestionIdx(0);
                        }
                        return;
                    }
                    if (e.key === 'ArrowDown') {
                        e.preventDefault();
                        setActiveSuggestionIdx((idx) => (idx + 1) % suggestions.length);
                    }
                    else if (e.key === 'ArrowUp') {
                        e.preventDefault();
                        setActiveSuggestionIdx((idx) => (idx <= 0 ? suggestions.length - 1 : idx - 1));
                    }
                    else if (e.key === 'Enter' && activeSuggestionIdx >= 0 && activeSuggestionIdx < suggestions.length) {
                        e.preventDefault();
                        handleSelectSuggestion(suggestions[activeSuggestionIdx]);
                    }
                    else if (e.key === 'Escape') {
                        e.preventDefault();
                        e.stopPropagation();
                        setShowSuggestions(false);
                        setActiveSuggestionIdx(-1);
                    }
                }} placeholder="Full name" autoComplete="off" maxLength={150} required autoFocus disabled={submittingCheckIn}/>
                  {isSuggestionsOpen && (<ul id={vSuggestionsId} className="autocomplete-list" role="listbox" aria-label="Returning visitors">
                      {suggestions.map((s, idx) => {
                        const isActive = activeSuggestionIdx === idx;
                        return (<li key={`${s.visitorName}-${s.contactNumber ?? ''}`} id={`${vSuggestionsId}-opt-${idx}`} role="option" aria-selected={isActive}>
                          <button type="button" tabIndex={-1} className="autocomplete-item-btn" style={isActive ? { backgroundColor: 'var(--color-ledger-mint)' } : undefined} onMouseEnter={() => setActiveSuggestionIdx(idx)} onMouseDown={(e) => {
                            e.preventDefault();
                            handleSelectSuggestion(s);
                        }}>
                            <strong>{s.visitorName}</strong>
                            <span className="text-sm text-muted tabular-nums">
                              {s.maskedContactNumber ? `${s.maskedContactNumber} · ` : ''}Last visit {formatPhDate(s.lastVisitDate)}
                              {s.previouslyDeniedCount > 0
                            ? ` · Previously denied ${s.previouslyDeniedCount}x`
                            : ''}
                            </span>
                          </button>
                        </li>);
                    })}
                    </ul>)}
                </div>);
            }}
            </FormField>

            <FormField id={vPhoneId} label="Contact number (optional)" hint="09XX or +639XX" error={checkInErrors.contactNumber}>
              {(fieldProps) => (<input {...fieldProps} type="tel" inputMode="tel" className="form-input tabular-nums" value={checkIn.contactNumber} onChange={(e) => {
                    setCheckIn((prev) => ({ ...prev, contactNumber: e.target.value }));
                    if (checkInErrors.contactNumber) {
                        setCheckInErrors((p) => ({ ...p, contactNumber: undefined }));
                    }
                }} placeholder="0917 123 4567" disabled={submittingCheckIn}/>)}
            </FormField>

            <FormField id={vTenantId} label="Tenant visited" required error={checkInErrors.tenantId}>
              {(fieldProps) => (<select {...fieldProps} ref={vTenantRef} className="form-select" value={checkIn.tenantId} onChange={(e) => {
                    setCheckIn((prev) => ({ ...prev, tenantId: e.target.value }));
                    if (checkInErrors.tenantId) {
                        setCheckInErrors((p) => ({ ...p, tenantId: undefined }));
                    }
                }} required disabled={submittingCheckIn}>
                  <option value="" disabled>Select active tenant…</option>
                  {activeTenants.map((t) => (<option key={t.id} value={String(t.id)}>
                      {t.fullName}
                      {t.roomNumber ? ` — Room ${t.roomNumber}` : ' — Unassigned'}
                    </option>))}
                </select>)}
            </FormField>

            <FormField id={vPurposeId} label="Purpose of visit" required error={checkInErrors.purpose}>
              {(fieldProps) => (<input {...fieldProps} ref={vPurposeRef} type="text" className="form-input" value={checkIn.purpose} onChange={(e) => {
                    setCheckIn((prev) => ({ ...prev, purpose: e.target.value }));
                    if (checkInErrors.purpose) {
                        setCheckInErrors((p) => ({ ...p, purpose: undefined }));
                    }
                }} placeholder="e.g. Family visit, delivery" maxLength={300} required disabled={submittingCheckIn}/>)}
            </FormField>

            <div className="visitor-checkin-extras">
              <div className="form-field">
                <label className="checkbox-field" htmlFor={vIdVerifiedId}>
                  <input id={vIdVerifiedId} ref={vIdVerifiedRef} type="checkbox" checked={checkIn.idVerified} aria-invalid={checkInErrors.idVerified ? 'true' : 'false'} aria-describedby={[`${vIdVerifiedId}-hint`, checkInErrors.idVerified ? `${vIdVerifiedId}-error` : null].filter(Boolean).join(' ')} onChange={(e) => {
                    setCheckIn((prev) => ({ ...prev, idVerified: e.target.checked }));
                    if (e.target.checked && checkInErrors.idVerified) {
                        setCheckInErrors((p) => ({ ...p, idVerified: undefined }));
                    }
                }} required disabled={submittingCheckIn}/>
                  <span>
                    Valid physical ID visually checked{' '}
                    <span className="form-required-mark" aria-hidden="true">*</span>
                  </span>
                </label>
                <span id={`${vIdVerifiedId}-hint`} className="form-hint">
                  Check name against physical ID — do not record ID numbers.
                </span>
                {checkInErrors.idVerified && (<div id={`${vIdVerifiedId}-error`} className="form-error">
                    <AlertCircle size={15} strokeWidth={2} aria-hidden="true"/>
                    <span>{checkInErrors.idVerified}</span>
                  </div>)}
              </div>

              <div className="form-field">
                <label className="checkbox-field" htmlFor={vHostId}>
                  <input id={vHostId} type="checkbox" checked={checkIn.hostConfirmed} onChange={(e) => setCheckIn((prev) => ({ ...prev, hostConfirmed: e.target.checked }))} disabled={submittingCheckIn}/>
                  <span>Host confirmed visit</span>
                </label>
              </div>
            </div>

            <div className="button-row button-row--end visitor-checkin-actions">
              <button type="button" className="btn btn-secondary" onClick={closeRecordModal} disabled={submittingCheckIn}>
                Cancel
              </button>
              <button type="submit" className="btn btn-primary" disabled={submittingCheckIn}>
                {submittingCheckIn ? 'Checking blocklist…' : 'Record visitor'}
              </button>
            </div>
          </form>)}
      </ModalDialog>

      {/* Visitor Detail & Edit Modal (FULL UNMASKED phone number) */}
      <ModalDialog open={Boolean(detailVisitor) || detailLoading || Boolean(detailError)} onClose={closeDetailModal} title={detailVisitor ? detailVisitor.visitorName : 'Visitor details'} size="md" busy={savingEdit} footer={detailVisitor &&
            !editingDetail && (<>
              {detailVisitor.status === 'ALLOWED' && !detailVisitor.timeOut && (<button type="button" className="btn btn-primary" disabled={timingOutId === detailVisitor.id} onClick={() => void handleTimeOut(detailVisitor.id, detailVisitor.visitorName)}>
                  <LogOut size={15} aria-hidden="true"/>
                  <span>Record time out</span>
                </button>)}
              <button type="button" className="btn btn-secondary" onClick={startEditingDetail}>
                <Pencil size={15} aria-hidden="true"/>
                <span>Edit</span>
              </button>
              {isLandlord && detailVisitor.status !== 'DENIED' && (<button type="button" className="btn btn-danger-outline" onClick={() => setDeleteTarget(detailVisitor)}>
                  <Trash2 size={15} aria-hidden="true"/>
                  <span>Delete</span>
                </button>)}
              <button type="button" className="btn btn-secondary" onClick={closeDetailModal}>
                Close
              </button>
            </>)}>
        {detailLoading ? (<LoadingState label="Loading visitor record"/>) : detailError ? (<AlertBanner variant="error" message={detailError}/>) : detailVisitor && editingDetail && editForm ? (<form onSubmit={handleSaveDetailEdit} noValidate>
            {editError && (<div style={{ marginBlockEnd: 'var(--space-3)' }}>
                <AlertBanner variant="error" title="Update denied" message={editError}/>
              </div>)}

            <FormField id={eNameId} label="Visitor name" required>
              {(fieldProps) => (<input {...fieldProps} type="text" className="form-input" value={editForm.visitorName} onChange={(e) => setEditForm((p) => p && { ...p, visitorName: e.target.value })} required disabled={savingEdit}/>)}
            </FormField>

            <FormField id={ePhoneId} label="Contact number (optional)" hint="Optional — PH mobile (09XX or +639XX)">
              {(fieldProps) => (<input {...fieldProps} type="tel" className="form-input tabular-nums" value={editForm.contactNumber} onChange={(e) => setEditForm((p) => p && { ...p, contactNumber: e.target.value })} disabled={savingEdit}/>)}
            </FormField>

            <FormField id={eTenantId} label="Tenant visited" required>
              {(fieldProps) => (<select {...fieldProps} className="form-select" value={editForm.tenantId} onChange={(e) => setEditForm((p) => p && { ...p, tenantId: e.target.value })} required disabled={savingEdit}>
                  {detailVisitor.tenantId != null &&
                !activeTenants.some((t) => String(t.id) === String(detailVisitor.tenantId)) && (<option value={String(detailVisitor.tenantId)}>
                        {detailVisitor.tenantName ?? `Tenant #${detailVisitor.tenantId}`} (Moved out — current record)
                      </option>)}
                  {activeTenants.map((t) => (<option key={t.id} value={String(t.id)}>
                      {t.fullName}
                      {t.roomNumber ? ` — Room ${t.roomNumber}` : ''}
                    </option>))}
                </select>)}
            </FormField>

            <FormField id={ePurposeId} label="Purpose" required>
              {(fieldProps) => (<input {...fieldProps} type="text" className="form-input" value={editForm.purpose} onChange={(e) => setEditForm((p) => p && { ...p, purpose: e.target.value })} required disabled={savingEdit}/>)}
            </FormField>

            {detailVisitor.status === 'ALLOWED' && (<FormField id={eTimeOutId} label="Time out (optional)" hint={`Between ${formatPhDate(detailVisitor.timeIn)} and now`}>
                {(fieldProps) => (<input {...fieldProps} type="datetime-local" min={toDatetimeLocalValue(detailVisitor.timeIn)} max={getNowPhDatetimeLocal()} className="form-input tabular-nums" value={editForm.timeOut} onChange={(e) => setEditForm((p) => p && { ...p, timeOut: e.target.value })} disabled={savingEdit}/>)}
              </FormField>)}

            <div className="visitor-checkin-extras">
              <label className="checkbox-field" htmlFor={eIdVerifiedId}>
                <input id={eIdVerifiedId} type="checkbox" checked={editForm.idVerified} onChange={(e) => setEditForm((p) => p && { ...p, idVerified: e.target.checked })} disabled={savingEdit || detailVisitor.status === 'ALLOWED'}/>
                <span>Valid physical ID visually checked</span>
              </label>

              <label className="checkbox-field" htmlFor={eHostId}>
                <input id={eHostId} type="checkbox" checked={editForm.hostConfirmed} onChange={(e) => setEditForm((p) => p && { ...p, hostConfirmed: e.target.checked })} disabled={savingEdit}/>
                <span>Host tenant confirmed visit</span>
              </label>
            </div>

            <div className="button-row button-row--end" style={{ marginBlockStart: 'var(--space-4)' }}>
              <button type="button" className="btn btn-secondary" onClick={() => setEditingDetail(false)} disabled={savingEdit}>
                Cancel
              </button>
              <button type="submit" className="btn btn-primary" disabled={savingEdit}>
                {savingEdit ? 'Saving…' : 'Save changes'}
              </button>
            </div>
          </form>) : (detailVisitor && (<>
              <div style={{
                display: 'flex',
                flexWrap: 'wrap',
                alignItems: 'center',
                justifyContent: 'space-between',
                gap: 'var(--space-3)',
                marginBlockEnd: 'var(--space-3)',
            }}>
                <div style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: '8px' }}>
                  {detailVisitor.roomNumberSnapshot && (<KeyTag roomNumber={detailVisitor.roomNumberSnapshot} status={detailVisitor.roomStatusSnapshot ?? 'OCCUPIED'} size="md"/>)}
                  <StatusChip status={detailVisitor.status} size="md"/>
                  {detailVisitor.warningAcknowledged && (<StatusChip status="WARNING" label="Near-match override"/>)}
                </div>
                {detailVisitor.status === 'DENIED' && <RubberStamp variant="DENIED" size="sm"/>}
              </div>

              <div className="audit-meta-grid">
                <div className="audit-meta-item">
                  <span className="audit-meta-label">Contact number</span>
                  <span className="audit-meta-value tabular-nums">
                    {detailVisitor.contactNumber ? formatPhPhoneDisplay(detailVisitor.contactNumber) : 'Not provided'}
                  </span>
                </div>
                <div className="audit-meta-item">
                  <span className="audit-meta-label">Visiting tenant</span>
                  <span className="audit-meta-value">{detailVisitor.tenantName}</span>
                </div>
                <div className="audit-meta-item">
                  <span className="audit-meta-label">Purpose</span>
                  <span className="audit-meta-value">{detailVisitor.purpose}</span>
                </div>
                <div className="audit-meta-item">
                  <span className="audit-meta-label">Verification / Host</span>
                  <span className="audit-meta-value">
                    {detailVisitor.idVerified ? 'ID checked' : 'ID not checked'} ·{' '}
                    {detailVisitor.hostConfirmed ? 'Host confirmed' : 'Not confirmed'}
                  </span>
                </div>
                <div className="audit-meta-item">
                  <span className="audit-meta-label">Time in</span>
                  <span className="audit-meta-value tabular-nums">
                    {formatPhDateTime(detailVisitor.timeIn)}
                  </span>
                </div>
                <div className="audit-meta-item">
                  <span className="audit-meta-label">Time out</span>
                  <span className="audit-meta-value tabular-nums">
                    {detailVisitor.status === 'DENIED'
                ? 'Entry denied'
                : detailVisitor.timeOut
                    ? formatPhDateTime(detailVisitor.timeOut)
                    : formatElapsedMinutes(detailVisitor.elapsedMinutes)}
                  </span>
                </div>
                {detailVisitor.recordedByName && (<div className="audit-meta-item">
                    <span className="audit-meta-label">Recorded by</span>
                    <span className="audit-meta-value">{detailVisitor.recordedByName}</span>
                  </div>)}
              </div>

              {detailVisitor.denialReason && (<div style={{ marginBlockEnd: 'var(--space-3)' }}>
                  <AlertBanner variant="error" title={MATCH_TYPE_LABELS[detailVisitor.matchType] ?? 'Entry denied'} message={detailVisitor.denialReason}/>
                </div>)}

              {detailVisitor.warningAcknowledged && detailVisitor.warningDetails && (<div style={{ marginBlockEnd: 'var(--space-3)' }}>
                  <AlertBanner variant="warning" title="Near-match warning acknowledged" message={detailVisitor.warningDetails}/>
                </div>)}

              {detailVisitor.matchedBlocklistName && (<div className="matched-entry-box">
                  <div>
                    <div className="audit-meta-label">Matched blocklist entry</div>
                    <strong>{detailVisitor.matchedBlocklistName}</strong>
                  </div>
                  {detailVisitor.matchedBlocklistCategory && (<div>
                      <div className="audit-meta-label">Category</div>
                      <strong>{CATEGORY_LABELS[detailVisitor.matchedBlocklistCategory]}</strong>
                    </div>)}
                  {detailVisitor.matchedBlocklistReason && (<div style={{ gridColumn: '1 / -1' }}>
                      <div className="audit-meta-label">Blocklist reason</div>
                      <div>{detailVisitor.matchedBlocklistReason}</div>
                    </div>)}
                </div>)}
            </>))}
      </ModalDialog>

      {/* Delete Visitor Confirm (Landlord only, never for DENIED records) */}
      <ConfirmDialog open={Boolean(deleteTarget)} onClose={() => setDeleteTarget(null)} onConfirm={handleConfirmDelete} title="Delete visitor record" message={deleteTarget
            ? `Delete the visitor log entry for ${deleteTarget.visitorName}? This action is recorded in the audit trail.`
            : ''} confirmLabel="Delete record" variant="danger" loading={deleting}/>
    </AppShell>);
}
