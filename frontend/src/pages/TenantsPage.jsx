import { useEffect, useId, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight, ArrowRightLeft, BedDouble, FileText, LogOut, Pencil, RotateCcw, Search, UserPlus, } from 'lucide-react';
import { apiGet, apiPost, apiPut, ApiError, buildQueryString } from '../api/client';
import { AlertBanner, AppShell, EmptyState, FormField, KeyTag, LoadingState, ModalDialog, Pagination, PesoAmount, ResponsiveTable, StatusChip, } from '../components';
import { formatPeso, formatPhDate, formatPhPhoneDisplay, getDatePlusYearsPhIso, getTodayPhIso, validatePersonName, validatePhPhone, } from '../utils/format';
const PAGE_SIZE = 15;
function defaultTenantForm() {
    return {
        fullName: '',
        contactNumber: '',
        emergencyContactName: '',
        emergencyContactNumber: '',
        moveInDate: getTodayPhIso(),
        roomId: '',
    };
}
function validateTenantForm(form) {
    const errors = {};
    const nameRes = validatePersonName(form.fullName, { requireTwoParts: true, label: 'Full name' });
    if (!nameRes.valid) {
        errors.fullName = nameRes.error;
    }
    const phoneRes = validatePhPhone(form.contactNumber, true);
    if (!phoneRes.valid) {
        errors.contactNumber = phoneRes.error;
    }
    const hasEmName = Boolean(form.emergencyContactName.trim());
    const hasEmPhone = Boolean(form.emergencyContactNumber.trim());
    if (hasEmName !== hasEmPhone) {
        if (!hasEmName) {
            errors.emergencyContactName = 'Enter the emergency contact name.';
        }
        if (!hasEmPhone) {
            errors.emergencyContactNumber = 'Enter the emergency contact mobile number.';
        }
    }
    else if (hasEmName && hasEmPhone) {
        const emNameRes = validatePersonName(form.emergencyContactName, {
            requireTwoParts: false,
            label: 'Emergency contact name',
        });
        if (!emNameRes.valid || form.emergencyContactName.trim().length < 2) {
            errors.emergencyContactName = emNameRes.error || 'Emergency contact name must be at least 2 characters.';
        }
        const emRes = validatePhPhone(form.emergencyContactNumber, false);
        if (!emRes.valid) {
            errors.emergencyContactNumber = emRes.error;
        }
        else if (phoneRes.valid && emRes.normalized === phoneRes.normalized) {
            errors.emergencyContactNumber = "Emergency contact number cannot be the same as the tenant's own mobile number.";
        }
    }
    const maxMoveIn = getDatePlusYearsPhIso(1);
    if (!form.moveInDate) {
        errors.moveInDate = 'Move-in date is required.';
    }
    else if (form.moveInDate < '2015-01-01' || form.moveInDate > maxMoveIn) {
        errors.moveInDate = `Move-in date must be between 2015-01-01 and ${maxMoveIn}.`;
    }
    return errors;
}
function roomOptionLabel(room) {
    const active = room.activeTenantCount ?? 0;
    const slotsLeft = Math.max(0, room.capacity - active);
    const statusTag = room.status === 'UNAVAILABLE'
        ? 'Unavailable'
        : slotsLeft === 0
            ? 'Full'
            : `${slotsLeft} ${slotsLeft === 1 ? 'slot' : 'slots'} open`;
    return `Room ${room.roomNumber} (${active}/${room.capacity} · ${statusTag} · ${formatPeso(room.monthlyRate)})`;
}
export function TenantsPage() {
    const [tenantsPage, setTenantsPage] = useState(null);
    const [rooms, setRooms] = useState([]);
    const [loading, setLoading] = useState(true);
    const [loadError, setLoadError] = useState(null);
    const [banner, setBanner] = useState(null);
    // Filters
    const [searchInput, setSearchInput] = useState('');
    const [searchQuery, setSearchQuery] = useState('');
    const [statusFilter, setStatusFilter] = useState('');
    const [roomFilter, setRoomFilter] = useState('');
    const [page, setPage] = useState(0);
    const [refreshTick, setRefreshTick] = useState(0);
    // Register / Edit modal
    const [modalMode, setModalMode] = useState(null);
    const [editingTenant, setEditingTenant] = useState(null);
    const [form, setForm] = useState(defaultTenantForm);
    const [formErrors, setFormErrors] = useState({});
    const [saving, setSaving] = useState(false);
    // Assign room modal
    const [assignTarget, setAssignTarget] = useState(null);
    const [assignRoomId, setAssignRoomId] = useState('');
    const [assignError, setAssignError] = useState(null);
    const [assigning, setAssigning] = useState(false);
    // Transfer room modal
    const [transferTarget, setTransferTarget] = useState(null);
    const [transferRoomId, setTransferRoomId] = useState('');
    const [transferError, setTransferError] = useState(null);
    const [transferring, setTransferring] = useState(false);
    // Move out modal
    const [moveOutTarget, setMoveOutTarget] = useState(null);
    const [moveOutDate, setMoveOutDate] = useState(getTodayPhIso);
    const [moveOutPreview, setMoveOutPreview] = useState(null);
    const [moveOutPreviewLoading, setMoveOutPreviewLoading] = useState(false);
    const [moveOutError, setMoveOutError] = useState(null);
    const [movingOut, setMovingOut] = useState(false);
    const searchId = useId();
    const statusId = useId();
    const roomFilterId = useId();
    const nameId = useId();
    const contactId = useId();
    const emNameId = useId();
    const emPhoneId = useId();
    const moveInId = useId();
    const roomSelectId = useId();
    const assignRoomSelectId = useId();
    const transferRoomSelectId = useId();
    const moveOutDateId = useId();
    const nameRef = useRef(null);
    const contactRef = useRef(null);
    const emNameRef = useRef(null);
    const emPhoneRef = useRef(null);
    const moveInRef = useRef(null);
    useEffect(() => {
        let cancelled = false;
        const qs = buildQueryString({
            status: statusFilter || undefined,
            roomId: roomFilter || undefined,
            search: searchQuery || undefined,
            page,
            size: PAGE_SIZE,
        });
        Promise.all([
            apiGet(`/tenants${qs}`),
            apiGet('/rooms/all'),
        ])
            .then(([paged, allRooms]) => {
            if (cancelled)
                return;
            setTenantsPage(paged);
            setRooms(allRooms);
            setLoadError(null);
        })
            .catch((err) => {
            if (cancelled)
                return;
            setLoadError(err instanceof ApiError ? err.message : 'Unable to load tenants right now.');
        })
            .finally(() => {
            if (!cancelled)
                setLoading(false);
        });
        return () => {
            cancelled = true;
        };
    }, [statusFilter, roomFilter, searchQuery, page, refreshTick]);
    const reloadTenants = () => {
        setLoading(true);
        setRefreshTick((t) => t + 1);
    };
    const handleFilterSubmit = (event) => {
        event.preventDefault();
        setPage(0);
        setSearchQuery(searchInput.trim());
    };
    const hasFilters = Boolean(searchQuery || statusFilter || roomFilter);
    const handleClearFilters = () => {
        setSearchInput('');
        setSearchQuery('');
        setStatusFilter('');
        setRoomFilter('');
        setPage(0);
    };
    const roomsById = new Map(rooms.map((r) => [r.id, r]));
    const selectableAvailableRooms = rooms.filter((r) => r.status !== 'UNAVAILABLE' && (r.activeTenantCount ?? 0) < r.capacity);
    // --- Register / Edit ---
    const openRegisterModal = () => {
        setModalMode('register');
        setEditingTenant(null);
        setForm(defaultTenantForm());
        setFormErrors({});
    };
    const openEditModal = (tenant) => {
        setModalMode('edit');
        setEditingTenant(tenant);
        setForm({
            fullName: tenant.fullName,
            contactNumber: tenant.contactNumber,
            emergencyContactName: tenant.emergencyContactName ?? '',
            emergencyContactNumber: tenant.emergencyContactNumber ?? '',
            moveInDate: tenant.moveInDate,
            roomId: tenant.roomId ? String(tenant.roomId) : '',
        });
        setFormErrors({});
    };
    const updateFormField = (key, value) => {
        const next = { ...form, [key]: value };
        setForm(next);
        if (key === 'contactNumber') {
            const res = validatePhPhone(value, false);
            setFormErrors((prev) => ({
                ...prev,
                form: undefined,
                contactNumber: value.trim() && !res.valid ? res.error : undefined,
            }));
        }
        else if (key === 'emergencyContactNumber') {
            const res = validatePhPhone(value, false);
            const mainRes = validatePhPhone(next.contactNumber, false);
            let emErr = value.trim() && !res.valid ? res.error : undefined;
            if (!emErr && res.valid && mainRes.valid && res.normalized === mainRes.normalized && value.trim()) {
                emErr = "Emergency contact number cannot be the same as the tenant's own mobile number.";
            }
            setFormErrors((prev) => ({
                ...prev,
                form: undefined,
                emergencyContactNumber: emErr,
            }));
        }
        else {
            setFormErrors((prev) => ({ ...prev, form: undefined, [key]: undefined }));
        }
    };
    const handleSaveTenant = async (event) => {
        event.preventDefault();
        const errors = validateTenantForm(form);
        setFormErrors(errors);
        if (errors.fullName) {
            nameRef.current?.focus();
            return;
        }
        if (errors.contactNumber) {
            contactRef.current?.focus();
            return;
        }
        if (errors.emergencyContactName) {
            emNameRef.current?.focus();
            return;
        }
        if (errors.emergencyContactNumber) {
            emPhoneRef.current?.focus();
            return;
        }
        if (errors.moveInDate) {
            moveInRef.current?.focus();
            return;
        }
        setSaving(true);
        try {
            if (modalMode === 'register') {
                const created = await apiPost('/tenants', {
                    fullName: form.fullName.trim(),
                    contactNumber: form.contactNumber.trim(),
                    emergencyContactName: form.emergencyContactName.trim() || null,
                    emergencyContactNumber: form.emergencyContactNumber.trim() || null,
                    moveInDate: form.moveInDate,
                    roomId: form.roomId ? Number(form.roomId) : null,
                });
                setModalMode(null);
                setBanner({ variant: 'success', message: `Tenant registered: ${created.fullName}.` });
                setPage(0);
            }
            else if (editingTenant) {
                const updated = await apiPut(`/tenants/${editingTenant.id}`, {
                    fullName: form.fullName.trim(),
                    contactNumber: form.contactNumber.trim(),
                    emergencyContactName: form.emergencyContactName.trim() || null,
                    emergencyContactNumber: form.emergencyContactNumber.trim() || null,
                    moveInDate: form.moveInDate,
                });
                setModalMode(null);
                setBanner({ variant: 'success', message: `Tenant updated: ${updated.fullName}.` });
            }
            reloadTenants();
        }
        catch (err) {
            if (err instanceof ApiError) {
                const nextErrs = { form: err.message };
                if (err.fieldErrors?.fullName)
                    nextErrs.fullName = err.fieldErrors.fullName;
                if (err.fieldErrors?.contactNumber)
                    nextErrs.contactNumber = err.fieldErrors.contactNumber;
                if (err.fieldErrors?.emergencyContactName)
                    nextErrs.emergencyContactName = err.fieldErrors.emergencyContactName;
                if (err.fieldErrors?.emergencyContactNumber) {
                    nextErrs.emergencyContactNumber = err.fieldErrors.emergencyContactNumber;
                }
                if (err.fieldErrors?.moveInDate)
                    nextErrs.moveInDate = err.fieldErrors.moveInDate;
                if (err.fieldErrors?.roomId)
                    nextErrs.roomId = err.fieldErrors.roomId;
                setFormErrors(nextErrs);
            }
            else {
                setFormErrors({ form: 'Unable to save tenant right now. Please try again.' });
            }
        }
        finally {
            setSaving(false);
        }
    };
    // --- Assign room ---
    const openAssignModal = (tenant) => {
        setAssignTarget(tenant);
        setAssignRoomId(selectableAvailableRooms[0] ? String(selectableAvailableRooms[0].id) : '');
        setAssignError(null);
    };
    const handleAssignSubmit = async (event) => {
        event.preventDefault();
        if (!assignTarget)
            return;
        if (!assignRoomId) {
            setAssignError('Select a room to assign.');
            return;
        }
        setAssigning(true);
        setAssignError(null);
        try {
            const updated = await apiPost(`/tenants/${assignTarget.id}/assign-room`, {
                roomId: Number(assignRoomId),
            });
            setAssignTarget(null);
            setBanner({
                variant: 'success',
                message: `Room ${updated.roomNumber ?? ''} assigned to ${updated.fullName}.`,
            });
            reloadTenants();
        }
        catch (err) {
            setAssignError(err instanceof ApiError ? err.message : 'Unable to assign room right now.');
        }
        finally {
            setAssigning(false);
        }
    };
    // --- Transfer room ---
    const openTransferModal = (tenant) => {
        setTransferTarget(tenant);
        const otherAvailable = rooms.filter((r) => r.id !== tenant.roomId &&
            r.status !== 'UNAVAILABLE' &&
            (r.activeTenantCount ?? 0) < r.capacity);
        setTransferRoomId(otherAvailable[0] ? String(otherAvailable[0].id) : '');
        setTransferError(null);
    };
    const handleTransferSubmit = async (event) => {
        event.preventDefault();
        if (!transferTarget)
            return;
        if (!transferRoomId) {
            setTransferError('Select a target room.');
            return;
        }
        setTransferring(true);
        setTransferError(null);
        try {
            const updated = await apiPost(`/tenants/${transferTarget.id}/transfer-room`, {
                targetRoomId: Number(transferRoomId),
            });
            setTransferTarget(null);
            setBanner({
                variant: 'success',
                message: `${updated.fullName} transferred to Room ${updated.roomNumber ?? ''}.`,
            });
            reloadTenants();
        }
        catch (err) {
            setTransferError(err instanceof ApiError ? err.message : 'Unable to transfer tenant right now.');
        }
        finally {
            setTransferring(false);
        }
    };
    // --- Move out (fetches move-out-preview first; NEVER blocks on unpaid bills) ---
    const openMoveOutModal = (tenant) => {
        setMoveOutTarget(tenant);
        setMoveOutDate(getTodayPhIso());
        setMoveOutPreview(null);
        setMoveOutError(null);
        setMoveOutPreviewLoading(true);
        apiGet(`/tenants/${tenant.id}/move-out-preview`)
            .then((preview) => {
            setMoveOutPreview(preview);
        })
            .catch(() => {
            // Non-blocking: allow move-out submission even if preview fails
            setMoveOutPreview(null);
        })
            .finally(() => {
            setMoveOutPreviewLoading(false);
        });
    };
    const handleMoveOutSubmit = async (event) => {
        event.preventDefault();
        if (!moveOutTarget)
            return;
        if (!moveOutDate) {
            setMoveOutError('Move-out date is required.');
            return;
        }
        if (moveOutTarget.moveInDate && moveOutDate < moveOutTarget.moveInDate) {
            setMoveOutError(`Move-out date cannot be earlier than the move-in date (${moveOutTarget.moveInDate}).`);
            return;
        }
        if (moveOutDate > getTodayPhIso()) {
            setMoveOutError('Move-out date cannot be in the future.');
            return;
        }
        setMovingOut(true);
        setMoveOutError(null);
        try {
            const res = await apiPost(`/tenants/${moveOutTarget.id}/move-out`, {
                moveOutDate,
            });
            setMoveOutTarget(null);
            if (res.unpaidBillCount > 0) {
                setBanner({
                    variant: 'warning',
                    message: `Move-out recorded for ${res.tenant.fullName}. Note: ${res.unpaidBillCount} unpaid ${res.unpaidBillCount === 1 ? 'bill remains' : 'bills remain'} totaling ${formatPeso(res.unpaidBalance)}.`,
                });
            }
            else {
                setBanner({
                    variant: 'success',
                    message: `Move-out recorded for ${res.tenant.fullName}.`,
                });
            }
            reloadTenants();
        }
        catch (err) {
            setMoveOutError(err instanceof ApiError ? err.message : 'Unable to record move-out right now.');
        }
        finally {
            setMovingOut(false);
        }
    };
    const tenants = tenantsPage?.content ?? [];
    const selectedTransferRoom = transferRoomId ? roomsById.get(Number(transferRoomId)) : undefined;
    return (<AppShell title="Tenants" subtitle="Who is staying, in which room, and who has moved out" headerActions={<button type="button" className="btn btn-sm btn-primary" onClick={openRegisterModal}>
          <UserPlus size={15} aria-hidden="true"/>
          <span>Register tenant</span>
        </button>}>
      {banner && (<AlertBanner variant={banner.variant} title={banner.variant === 'error' ? 'Action denied' : undefined} message={banner.message} onDismiss={() => setBanner(null)}/>)}

      {/* Search & filter controls */}
      <search>
        <form className="filter-bar" onSubmit={handleFilterSubmit}>
          <div className="filter-field" style={{ flex: '2 1 220px' }}>
            <label htmlFor={searchId}>Search name or mobile number</label>
            <input id={searchId} type="search" className="form-input" value={searchInput} onChange={(e) => setSearchInput(e.target.value)} placeholder="e.g. Juan Dela Cruz or 0917…"/>
          </div>

          <div className="filter-field">
            <label htmlFor={statusId}>Status</label>
            <select id={statusId} className="form-select" value={statusFilter} onChange={(e) => {
            setStatusFilter(e.target.value);
            setPage(0);
        }}>
              <option value="">All statuses</option>
              <option value="ACTIVE">Active</option>
              <option value="MOVED_OUT">Moved out</option>
            </select>
          </div>

          <div className="filter-field">
            <label htmlFor={roomFilterId}>Room</label>
            <select id={roomFilterId} className="form-select" value={roomFilter} onChange={(e) => {
            setRoomFilter(e.target.value);
            setPage(0);
        }}>
              <option value="">All rooms</option>
              {rooms.map((r) => (<option key={r.id} value={String(r.id)}>
                  Room {r.roomNumber}
                </option>))}
            </select>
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

      {loadError && (<AlertBanner variant="error" title="Could not load tenants" message={loadError}/>)}

      {loading ? (<LoadingState label="Loading tenants"/>) : tenants.length === 0 ? (<EmptyState title="No tenants found" description={hasFilters
                ? 'No tenant records match your current search or filters.'
                : 'Register your first tenant and assign them to an available room.'} action={hasFilters ? (<button type="button" className="btn btn-secondary" onClick={handleClearFilters}>
                Clear filters
              </button>) : (<button type="button" className="btn btn-primary" onClick={openRegisterModal}>
                Register tenant
              </button>)}/>) : (<>
          {/* Desktop / Tablet Ledger Table */}
          <div className="tenant-desktop-table">
            <ResponsiveTable caption="Rizwill Apartelle tenants directory" stackOnNarrow={false}>
              <thead>
                <tr>
                  <th scope="col">Room</th>
                  <th scope="col">Tenant</th>
                  <th scope="col">Contact</th>
                  <th scope="col">Emergency contact</th>
                  <th scope="col">Move-in / Move-out</th>
                  <th scope="col">Status</th>
                  <th scope="col" className="col-actions">
                    Actions
                  </th>
                </tr>
              </thead>
              <tbody>
                {tenants.map((tenant) => {
                const roomStatus = tenant.room?.status ?? (tenant.status === 'ACTIVE' ? 'OCCUPIED' : 'AVAILABLE');
                return (<tr key={tenant.id}>
                      <td data-label="Room">
                        {tenant.roomNumber ? (<KeyTag roomNumber={tenant.roomNumber} status={tenant.status === 'MOVED_OUT' ? 'UNAVAILABLE' : roomStatus} size="sm"/>) : (<span className="text-sm text-muted">Unassigned</span>)}
                      </td>
                      <th scope="row" data-label="Tenant">
                        <strong>{tenant.fullName}</strong>
                      </th>
                      <td data-label="Contact" className="col-phone">
                        {formatPhPhoneDisplay(tenant.contactNumber)}
                      </td>
                      <td data-label="Emergency contact">
                        {tenant.emergencyContactName || tenant.emergencyContactNumber ? (<div>
                            {tenant.emergencyContactName && <div>{tenant.emergencyContactName}</div>}
                            {tenant.emergencyContactNumber && (<div className="text-sm text-muted tabular-nums">
                                {formatPhPhoneDisplay(tenant.emergencyContactNumber)}
                              </div>)}
                          </div>) : (<span className="text-muted">—</span>)}
                      </td>
                      <td data-label="Move-in / Move-out" className="col-date">
                        <div>{formatPhDate(tenant.moveInDate)}</div>
                        {tenant.moveOutDate && (<div className="text-sm text-muted">
                            Out {formatPhDate(tenant.moveOutDate)}
                          </div>)}
                      </td>
                      <td data-label="Status">
                        <StatusChip status={tenant.status}/>
                      </td>
                      <td data-label="Actions" className="col-actions">
                        <div className="row-actions">
                          <Link to={`/tenants/${tenant.id}/statement`} className="btn btn-sm btn-secondary">
                            <FileText size={14} aria-hidden="true"/>
                            <span>Statement</span>
                          </Link>

                          <button type="button" className="btn btn-sm btn-secondary" onClick={() => openEditModal(tenant)} aria-label={`Edit ${tenant.fullName}`}>
                            <Pencil size={14} aria-hidden="true"/>
                            <span>Edit</span>
                          </button>

                          {tenant.status === 'ACTIVE' &&
                        (tenant.roomId ? (<button type="button" className="btn btn-sm btn-secondary" onClick={() => openTransferModal(tenant)} aria-label={`Transfer room for ${tenant.fullName}`}>
                                <ArrowRightLeft size={14} aria-hidden="true"/>
                                <span>Transfer</span>
                              </button>) : (<button type="button" className="btn btn-sm btn-secondary" onClick={() => openAssignModal(tenant)} aria-label={`Assign room to ${tenant.fullName}`}>
                                <BedDouble size={14} aria-hidden="true"/>
                                <span>Assign room</span>
                              </button>))}

                          {tenant.status === 'ACTIVE' && (<button type="button" className="btn btn-sm btn-danger-outline" onClick={() => openMoveOutModal(tenant)} aria-label={`Move out ${tenant.fullName}`}>
                              <LogOut size={14} aria-hidden="true"/>
                              <span>Move out</span>
                            </button>)}
                        </div>
                      </td>
                    </tr>);
            })}
              </tbody>
            </ResponsiveTable>
          </div>

          {/* Mobile Stacked Card List: KeyTag left, Name & Contact middle, StatusChip right */}
          <div className="tenant-mobile-list" aria-label="Tenants list">
            {tenants.map((tenant) => {
                const roomStatus = tenant.room?.status ?? (tenant.status === 'ACTIVE' ? 'OCCUPIED' : 'AVAILABLE');
                return (<article key={tenant.id} className="tenant-mobile-card">
                  <div className="tenant-mobile-header">
                    <div>
                      {tenant.roomNumber ? (<KeyTag roomNumber={tenant.roomNumber} status={tenant.status === 'MOVED_OUT' ? 'UNAVAILABLE' : roomStatus} size="sm"/>) : (<span className="text-sm text-muted">No room</span>)}
                    </div>

                    <div className="tenant-mobile-identity">
                      <div className="tenant-mobile-name">{tenant.fullName}</div>
                      <div className="tenant-mobile-contact">
                        {formatPhPhoneDisplay(tenant.contactNumber)} · In{' '}
                        {formatPhDate(tenant.moveInDate)}
                      </div>
                    </div>

                    <div>
                      <StatusChip status={tenant.status}/>
                    </div>
                  </div>

                  <div className="tenant-mobile-actions">
                    <Link to={`/tenants/${tenant.id}/statement`} className="btn btn-sm btn-secondary">
                      <FileText size={14} aria-hidden="true"/>
                      <span>Statement</span>
                    </Link>
                    <button type="button" className="btn btn-sm btn-secondary" onClick={() => openEditModal(tenant)}>
                      Edit
                    </button>
                    {tenant.status === 'ACTIVE' &&
                        (tenant.roomId ? (<button type="button" className="btn btn-sm btn-secondary" onClick={() => openTransferModal(tenant)}>
                          Transfer
                        </button>) : (<button type="button" className="btn btn-sm btn-secondary" onClick={() => openAssignModal(tenant)}>
                          Assign room
                        </button>))}
                    {tenant.status === 'ACTIVE' && (<button type="button" className="btn btn-sm btn-danger-outline" onClick={() => openMoveOutModal(tenant)}>
                        Move out
                      </button>)}
                  </div>
                </article>);
            })}
          </div>

          {tenantsPage && (<Pagination page={tenantsPage.page} totalPages={tenantsPage.totalPages} totalElements={tenantsPage.totalElements} size={tenantsPage.size} onPageChange={setPage}/>)}
        </>)}

      {/* Register / Edit Tenant Modal */}
      <ModalDialog open={modalMode !== null} onClose={() => !saving && setModalMode(null)} title={modalMode === 'register'
            ? 'Register tenant'
            : `Edit tenant — ${editingTenant?.fullName ?? ''}`} description={modalMode === 'register'
            ? 'Enter the resident details and optionally assign an available room.'
            : 'Update resident contact details or move-in date.'} lightDismiss={!saving}>
        <form onSubmit={handleSaveTenant} noValidate>
          {formErrors.form && (<div style={{ marginBlockEnd: 'var(--space-3)' }}>
              <AlertBanner variant="error" title="Save denied" message={formErrors.form}/>
            </div>)}

          <FormField id={nameId} label="Full name" hint="First and last name (letters only)." required error={formErrors.fullName}>
            {(fieldProps) => (<input {...fieldProps} ref={nameRef} type="text" className="form-input" value={form.fullName} onChange={(e) => updateFormField('fullName', e.target.value)} onBlur={() => {
                if (form.fullName.trim()) {
                    const res = validatePersonName(form.fullName, { requireTwoParts: true, label: 'Full name' });
                    setFormErrors((prev) => ({
                        ...prev,
                        fullName: res.valid ? undefined : res.error,
                    }));
                }
            }} autoComplete="name" maxLength={150} required autoFocus disabled={saving}/>)}
          </FormField>

          <div className="form-grid">
            <FormField id={contactId} label="Mobile number" hint="PH mobile format: 09XXXXXXXXX or +639XXXXXXXXX." required error={formErrors.contactNumber}>
              {(fieldProps) => (<input {...fieldProps} ref={contactRef} type="tel" inputMode="tel" className="form-input tabular-nums" value={form.contactNumber} onChange={(e) => updateFormField('contactNumber', e.target.value)} onBlur={() => {
                const res = validatePhPhone(form.contactNumber, true);
                setFormErrors((prev) => ({
                    ...prev,
                    contactNumber: res.valid ? undefined : res.error,
                }));
            }} placeholder="0917 123 4567" autoComplete="tel" required disabled={saving}/>)}
            </FormField>

            <FormField id={moveInId} label="Move-in date" required error={formErrors.moveInDate}>
              {(fieldProps) => (<input {...fieldProps} ref={moveInRef} type="date" min="2015-01-01" max={getDatePlusYearsPhIso(1)} className="form-input tabular-nums" value={form.moveInDate} onChange={(e) => updateFormField('moveInDate', e.target.value)} required disabled={saving}/>)}
            </FormField>
          </div>

          <div className="form-grid">
            <FormField id={emNameId} label="Emergency contact name" hint="Optional; provide both name and mobile together." error={formErrors.emergencyContactName}>
              {(fieldProps) => (<input {...fieldProps} ref={emNameRef} type="text" className="form-input" value={form.emergencyContactName} onChange={(e) => updateFormField('emergencyContactName', e.target.value)} onBlur={() => {
                if (form.emergencyContactName.trim()) {
                    const res = validatePersonName(form.emergencyContactName, { requireTwoParts: false, label: 'Emergency contact name' });
                    setFormErrors((prev) => ({
                        ...prev,
                        emergencyContactName: res.valid ? undefined : res.error,
                    }));
                }
            }} maxLength={150} disabled={saving}/>)}
            </FormField>

            <FormField id={emPhoneId} label="Emergency contact mobile" hint="Must differ from tenant's own mobile." error={formErrors.emergencyContactNumber}>
              {(fieldProps) => (<input {...fieldProps} ref={emPhoneRef} type="tel" inputMode="tel" className="form-input tabular-nums" value={form.emergencyContactNumber} onChange={(e) => updateFormField('emergencyContactNumber', e.target.value)} onBlur={() => {
                if (form.emergencyContactNumber.trim()) {
                    const res = validatePhPhone(form.emergencyContactNumber, false);
                    const mainRes = validatePhPhone(form.contactNumber, false);
                    let emErr = res.valid ? undefined : res.error;
                    if (!emErr && res.valid && mainRes.valid && res.normalized === mainRes.normalized) {
                        emErr = "Emergency contact number cannot be the same as the tenant's own mobile number.";
                    }
                    setFormErrors((prev) => ({
                        ...prev,
                        emergencyContactNumber: emErr,
                    }));
                }
            }} placeholder="0918 234 5678" disabled={saving}/>)}
            </FormField>
          </div>

          {modalMode === 'register' && (<FormField id={roomSelectId} label="Assign room (optional)" hint="Select an available room now, or leave unassigned to assign later." error={formErrors.roomId}>
              {(fieldProps) => (<select {...fieldProps} className="form-select" value={form.roomId} onChange={(e) => updateFormField('roomId', e.target.value)} disabled={saving}>
                  <option value="">Leave unassigned for now</option>
                  {selectableAvailableRooms.map((r) => (<option key={r.id} value={String(r.id)}>
                      {roomOptionLabel(r)}
                    </option>))}
                </select>)}
            </FormField>)}

          <div className="button-row button-row--end" style={{ marginBlockStart: 'var(--space-4)' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setModalMode(null)} disabled={saving}>
              Cancel
            </button>
            <button type="submit" className="btn btn-primary" disabled={saving}>
              {saving ? 'Saving…' : modalMode === 'register' ? 'Register tenant' : 'Save changes'}
            </button>
          </div>
        </form>
      </ModalDialog>

      {/* Assign Room Modal */}
      <ModalDialog open={Boolean(assignTarget)} onClose={() => !assigning && setAssignTarget(null)} title="Assign room" description={assignTarget ? `Choose a room with open capacity for ${assignTarget.fullName}.` : undefined} size="sm" lightDismiss={!assigning}>
        <form onSubmit={handleAssignSubmit} noValidate>
          {assignError && (<div style={{ marginBlockEnd: 'var(--space-3)' }}>
              <AlertBanner variant="error" title="Assignment denied" message={assignError}/>
            </div>)}

          <FormField id={assignRoomSelectId} label="Room" required>
            {(fieldProps) => (<select {...fieldProps} className="form-select" value={assignRoomId} onChange={(e) => {
                setAssignRoomId(e.target.value);
                if (assignError)
                    setAssignError(null);
            }} required autoFocus disabled={assigning}>
                <option value="" disabled>Select a room…</option>
                {rooms.map((r) => {
                    const disabledOption = r.status === 'UNAVAILABLE' || (r.activeTenantCount ?? 0) >= r.capacity;
                    return (<option key={r.id} value={String(r.id)} disabled={disabledOption}>
                        {roomOptionLabel(r)}
                      </option>);
                })}
              </select>)}
          </FormField>

          <div className="button-row button-row--end" style={{ marginBlockStart: 'var(--space-4)' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setAssignTarget(null)} disabled={assigning}>
              Cancel
            </button>
            <button type="submit" className="btn btn-primary" disabled={assigning}>
              {assigning ? 'Assigning…' : 'Assign room'}
            </button>
          </div>
        </form>
      </ModalDialog>

      {/* Transfer Room Modal */}
      <ModalDialog open={Boolean(transferTarget)} onClose={() => !transferring && setTransferTarget(null)} title="Transfer room" description={transferTarget
            ? `Move ${transferTarget.fullName} from Room ${transferTarget.roomNumber ?? ''} to another room.`
            : undefined} size="sm" lightDismiss={!transferring}>
        <form onSubmit={handleTransferSubmit} noValidate>
          {transferError && (<div style={{ marginBlockEnd: 'var(--space-3)' }}>
              <AlertBanner variant="error" title="Transfer denied" message={transferError}/>
            </div>)}

          {transferTarget?.roomNumber && (<div className="transfer-preview">
              <KeyTag roomNumber={transferTarget.roomNumber} status="OCCUPIED" size="md" holeBg="mint"/>
              <ArrowRight size={18} aria-hidden="true"/>
              {selectedTransferRoom ? (<KeyTag roomNumber={selectedTransferRoom.roomNumber} status={selectedTransferRoom.status} size="md" holeBg="mint"/>) : (<span className="text-sm text-muted">Choose target room</span>)}
            </div>)}

          <FormField id={transferRoomSelectId} label="Target room" required>
            {(fieldProps) => (<select {...fieldProps} className="form-select" value={transferRoomId} onChange={(e) => {
                setTransferRoomId(e.target.value);
                if (transferError)
                    setTransferError(null);
            }} required autoFocus disabled={transferring}>
                <option value="" disabled>Select target room…</option>
                {rooms
                .filter((r) => r.id !== transferTarget?.roomId)
                .map((r) => {
                    const disabledOption = r.status === 'UNAVAILABLE' || (r.activeTenantCount ?? 0) >= r.capacity;
                    return (<option key={r.id} value={String(r.id)} disabled={disabledOption}>
                          {roomOptionLabel(r)}
                        </option>);
                })}
              </select>)}
          </FormField>

          <div className="button-row button-row--end" style={{ marginBlockStart: 'var(--space-4)' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setTransferTarget(null)} disabled={transferring}>
              Cancel
            </button>
            <button type="submit" className="btn btn-primary" disabled={transferring}>
              {transferring ? 'Transferring…' : 'Transfer room'}
            </button>
          </div>
        </form>
      </ModalDialog>

      {/* Move Out Modal (non-blocking unpaid balance warning) */}
      <ModalDialog open={Boolean(moveOutTarget)} onClose={() => !movingOut && setMoveOutTarget(null)} title="Record move-out" description={moveOutTarget
            ? `Record departure for ${moveOutTarget.fullName}${moveOutTarget.roomNumber ? ` (Room ${moveOutTarget.roomNumber})` : ''}. Historical billing and room records are preserved.`
            : undefined} size="sm" lightDismiss={false}>
        <form onSubmit={handleMoveOutSubmit} noValidate>
          {moveOutError && (<div style={{ marginBlockEnd: 'var(--space-3)' }}>
              <AlertBanner variant="error" title="Move-out denied" message={moveOutError}/>
            </div>)}

          {moveOutPreviewLoading ? (<LoadingState label="Checking unpaid balance"/>) : (moveOutPreview &&
            moveOutPreview.unpaidBillCount > 0 && (<div style={{ marginBlockEnd: 'var(--space-3)' }}>
                <AlertBanner variant="warning" title="Unpaid balance notice">
                  <p className="alert-banner-message">
                    This tenant has{' '}
                    <strong>
                      {moveOutPreview.unpaidBillCount}{' '}
                      {moveOutPreview.unpaidBillCount === 1 ? 'unpaid bill' : 'unpaid bills'}
                    </strong>{' '}
                    totaling <PesoAmount amount={moveOutPreview.unpaidBalance}/>. You can still
                    record the move-out, and unpaid bills will remain collectable.
                  </p>
                </AlertBanner>
              </div>))}

          <FormField id={moveOutDateId} label="Move-out date" required>
            {(fieldProps) => (<input {...fieldProps} type="date" min={moveOutTarget?.moveInDate || undefined} max={getTodayPhIso()} className="form-input tabular-nums" value={moveOutDate} onChange={(e) => {
                setMoveOutDate(e.target.value);
                if (moveOutError)
                    setMoveOutError(null);
            }} required disabled={movingOut}/>)}
          </FormField>

          <div className="button-row button-row--end" style={{ marginBlockStart: 'var(--space-4)' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setMoveOutTarget(null)} disabled={movingOut} autoFocus>
              Cancel
            </button>
            <button type="submit" className="btn btn-danger" disabled={movingOut}>
              {movingOut ? 'Recording…' : 'Record move-out'}
            </button>
          </div>
        </form>
      </ModalDialog>
    </AppShell>);
}
