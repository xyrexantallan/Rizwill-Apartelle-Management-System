import { useEffect, useId, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { Ban, CheckCircle2, Eye, LayoutGrid, Pencil, Plus, RotateCcw, Search, Table2, } from 'lucide-react';
import { apiGet, apiPatch, apiPost, apiPut, ApiError, buildQueryString } from '../api/client';
import { AlertBanner, AppShell, ConfirmDialog, EmptyState, FormField, KeyTag, LoadingState, ModalDialog, Pagination, PesoAmount, ResponsiveTable, StatusChip, } from '../components';
import { useAuth } from '../context/useAuth';
import { formatPhDate, formatPhPhoneDisplay } from '../utils/format';
const PAGE_SIZE = 12;
const ROOM_TYPE_LABELS = {
    SINGLE: 'Single',
    DOUBLE: 'Double',
    QUAD: 'Quad',
    STUDIO: 'Studio',
    BEDSPACE: 'Bedspace',
};
const ROOM_TYPES = Object.keys(ROOM_TYPE_LABELS);
const DEFAULT_FORM = {
    roomNumber: '',
    type: 'SINGLE',
    capacity: '1',
    monthlyRate: '',
    notes: '',
};
function validateRoomForm(form) {
    const errors = {};
    const roomNum = form.roomNumber.trim();
    if (!roomNum) {
        errors.roomNumber = 'Room number is required.';
    }
    else if (roomNum.length > 30) {
        errors.roomNumber = 'Room number must not exceed 30 characters.';
    }
    else if (!/^[A-Za-z0-9\s\-./]+$/.test(roomNum) || !/[A-Za-z0-9]/.test(roomNum)) {
        errors.roomNumber = 'Room number may only contain letters, digits, spaces, hyphens, periods, and slashes.';
    }
    const cap = Number(form.capacity);
    if (!form.capacity.trim() || !Number.isInteger(cap) || cap < 1) {
        errors.capacity = 'Capacity must be a whole number of at least 1.';
    }
    else if (cap > 20) {
        errors.capacity = 'Capacity cannot exceed 20 beds.';
    }
    const rate = Number(form.monthlyRate);
    if (!form.monthlyRate.trim() || !Number.isFinite(rate) || rate <= 0) {
        errors.monthlyRate = 'Monthly rate must be greater than ₱0.00.';
    }
    else if (rate > 500000) {
        errors.monthlyRate = 'Monthly rate cannot exceed ₱500,000.00.';
    }
    return errors;
}
export function RoomsPage() {
    const { isLandlord } = useAuth();
    const [roomsPage, setRoomsPage] = useState(null);
    const [allRooms, setAllRooms] = useState([]);
    const [loading, setLoading] = useState(true);
    const [loadError, setLoadError] = useState(null);
    const [banner, setBanner] = useState(null);
    // View & filters
    const [viewMode, setViewMode] = useState('grid');
    const [searchInput, setSearchInput] = useState('');
    const [searchQuery, setSearchQuery] = useState('');
    const [statusFilter, setStatusFilter] = useState('');
    const [typeFilter, setTypeFilter] = useState('');
    const [page, setPage] = useState(0);
    const [refreshTick, setRefreshTick] = useState(0);
    // Add / Edit modal
    const [modalMode, setModalMode] = useState(null);
    const [editingRoom, setEditingRoom] = useState(null);
    const [form, setForm] = useState(DEFAULT_FORM);
    const [formErrors, setFormErrors] = useState({});
    const [saving, setSaving] = useState(false);
    const savingRef = useRef(false);
    // Detail modal
    const [detailRoom, setDetailRoom] = useState(null);
    const [detailLoading, setDetailLoading] = useState(false);
    const [detailError, setDetailError] = useState(null);
    const detailReqRef = useRef(0);
    // Status toggle confirm
    const [statusTarget, setStatusTarget] = useState(null);
    const [togglingStatus, setTogglingStatus] = useState(false);
    const togglingStatusRef = useRef(false);
    const searchId = useId();
    const statusId = useId();
    const typeId = useId();
    const roomNumId = useId();
    const roomTypeId = useId();
    const capacityId = useId();
    const rateId = useId();
    const notesId = useId();
    const roomNumRef = useRef(null);
    const capacityRef = useRef(null);
    const rateRef = useRef(null);
    useEffect(() => {
        let cancelled = false;
        const qs = buildQueryString({
            status: statusFilter || undefined,
            type: typeFilter || undefined,
            search: searchQuery || undefined,
            page,
            size: PAGE_SIZE,
        });
        Promise.all([
            apiGet(`/rooms${qs}`),
            apiGet('/rooms/all'),
        ])
            .then(([paged, fullList]) => {
            if (cancelled)
                return;
            setRoomsPage(paged);
            setAllRooms(fullList);
            setLoadError(null);
        })
            .catch((err) => {
            if (cancelled)
                return;
            setLoadError(err instanceof ApiError ? err.message : 'Unable to load rooms right now.');
        })
            .finally(() => {
            if (!cancelled)
                setLoading(false);
        });
        return () => {
            cancelled = true;
        };
    }, [statusFilter, typeFilter, searchQuery, page, refreshTick]);
    const reloadRooms = () => {
        setLoading(true);
        setRefreshTick((t) => t + 1);
    };
    const handleFilterSubmit = (event) => {
        event.preventDefault();
        setPage(0);
        setSearchQuery(searchInput.trim());
    };
    const hasFilters = Boolean(searchQuery || statusFilter || typeFilter);
    const handleClearFilters = () => {
        setSearchInput('');
        setSearchQuery('');
        setStatusFilter('');
        setTypeFilter('');
        setPage(0);
    };
    const openAddModal = () => {
        setModalMode('add');
        setEditingRoom(null);
        setForm(DEFAULT_FORM);
        setFormErrors({});
    };
    const openEditModal = (room) => {
        setModalMode('edit');
        setEditingRoom(room);
        setForm({
            roomNumber: room.roomNumber,
            type: room.type,
            capacity: String(room.capacity),
            monthlyRate: String(room.monthlyRate),
            notes: room.notes ?? '',
        });
        setFormErrors({});
    };
    const openDetailModal = (room) => {
        const reqId = ++detailReqRef.current;
        setDetailRoom(room);
        setDetailLoading(true);
        setDetailError(null);
        apiGet(`/rooms/${room.id}`)
            .then((fresh) => {
            if (detailReqRef.current !== reqId)
                return;
            setDetailRoom(fresh);
        })
            .catch((err) => {
            if (detailReqRef.current !== reqId)
                return;
            setDetailError(err instanceof ApiError ? err.message : 'Unable to load room occupants right now.');
        })
            .finally(() => {
            if (detailReqRef.current === reqId)
                setDetailLoading(false);
        });
    };
    const closeDetailModal = () => {
        detailReqRef.current += 1;
        setDetailRoom(null);
        setDetailLoading(false);
        setDetailError(null);
    };
    const updateFormField = (key, value) => {
        const nextForm = { ...form, [key]: value };
        setForm(nextForm);
        // Live as-you-type validation for roomNumber, capacity & monthlyRate
        if (key === 'capacity' || key === 'monthlyRate' || key === 'roomNumber') {
            const checked = validateRoomForm(nextForm);
            const errKey = key;
            setFormErrors((prev) => ({
                ...prev,
                form: undefined,
                [errKey]: value.trim() ? checked[errKey] : undefined,
            }));
        }
    };
    const handleSaveRoom = async (event) => {
        event.preventDefault();
        if (savingRef.current)
            return;
        const errors = validateRoomForm(form);
        setFormErrors(errors);
        if (errors.roomNumber) {
            roomNumRef.current?.focus();
            return;
        }
        if (errors.capacity) {
            capacityRef.current?.focus();
            return;
        }
        if (errors.monthlyRate) {
            rateRef.current?.focus();
            return;
        }
        const payload = {
            roomNumber: form.roomNumber.trim(),
            type: form.type,
            capacity: Number(form.capacity),
            monthlyRate: Number(form.monthlyRate),
            notes: form.notes.trim() || null,
        };
        savingRef.current = true;
        setSaving(true);
        try {
            if (modalMode === 'add') {
                const created = await apiPost('/rooms', payload);
                setModalMode(null);
                setBanner({ variant: 'success', message: `Room ${created.roomNumber} added.` });
                setPage(0);
            }
            else if (editingRoom) {
                const updated = await apiPut(`/rooms/${editingRoom.id}`, payload);
                setModalMode(null);
                setBanner({ variant: 'success', message: `Room ${updated.roomNumber} updated.` });
            }
            reloadRooms();
        }
        catch (err) {
            if (err instanceof ApiError) {
                const nextErrs = { form: err.message };
                if (err.fieldErrors?.roomNumber)
                    nextErrs.roomNumber = err.fieldErrors.roomNumber;
                if (err.fieldErrors?.capacity)
                    nextErrs.capacity = err.fieldErrors.capacity;
                if (err.fieldErrors?.monthlyRate)
                    nextErrs.monthlyRate = err.fieldErrors.monthlyRate;
                setFormErrors(nextErrs);
            }
            else {
                setFormErrors({ form: 'Unable to save room right now. Please try again.' });
            }
        }
        finally {
            savingRef.current = false;
            setSaving(false);
        }
    };
    const handleConfirmToggleStatus = async () => {
        if (!statusTarget || togglingStatusRef.current)
            return;
        togglingStatusRef.current = true;
        setTogglingStatus(true);
        try {
            const updated = await apiPatch(`/rooms/${statusTarget.room.id}/status`, {
                status: statusTarget.nextStatus,
            });
            const verb = statusTarget.nextStatus === 'UNAVAILABLE'
                ? `Room ${updated.roomNumber} marked unavailable.`
                : `Room ${updated.roomNumber} marked available.`;
            setStatusTarget(null);
            setBanner({ variant: 'success', message: verb });
            reloadRooms();
        }
        catch (err) {
            setStatusTarget(null);
            setBanner({
                variant: 'error',
                message: err instanceof ApiError ? err.message : 'Unable to update room status right now.',
            });
        }
        finally {
            togglingStatusRef.current = false;
            setTogglingStatus(false);
        }
    };
    // Property-wide plain-text summary counts
    const totalCount = allRooms.length;
    const occupiedCount = allRooms.filter((r) => r.status === 'OCCUPIED').length;
    const availableCount = allRooms.filter((r) => r.status === 'AVAILABLE').length;
    const unavailableCount = allRooms.filter((r) => r.status === 'UNAVAILABLE').length;
    const rooms = roomsPage?.content ?? [];
    return (<AppShell title="Rooms" subtitle="Every room, its monthly rate, and who is staying in it" headerActions={isLandlord ? (<button type="button" className="btn btn-sm btn-primary" onClick={openAddModal}>
          <Plus size={15} aria-hidden="true"/>
          <span>Add room</span>
        </button>) : undefined}>
      {banner && (<AlertBanner variant={banner.variant} title={banner.variant === 'error' ? 'Action denied' : undefined} message={banner.message} onDismiss={() => setBanner(null)}/>)}

      {/* Plain-text occupancy summary line + Grid/Table toggle */}
      <div className="ledger-toolbar-row">
        <p className="ledger-summary-line">
          {totalCount > 0 ? (<>
              <strong>
                {occupiedCount} of {totalCount}
              </strong>{' '}
              {totalCount === 1 ? 'room' : 'rooms'} occupied ·{' '}
              <strong>{availableCount}</strong> available ·{' '}
              <strong>{unavailableCount}</strong> unavailable
            </>) : ('No rooms registered yet.')}
        </p>

        <div className="view-toggle" role="group" aria-label="Show rooms as">
          <button type="button" className="view-toggle-btn" aria-pressed={viewMode === 'grid'} onClick={() => setViewMode('grid')}>
            <LayoutGrid size={15} aria-hidden="true"/>
            <span>Key tags</span>
          </button>
          <button type="button" className="view-toggle-btn" aria-pressed={viewMode === 'table'} onClick={() => setViewMode('table')}>
            <Table2 size={15} aria-hidden="true"/>
            <span>Table</span>
          </button>
        </div>
      </div>

      {/* Search & filter bar */}
      <search>
        <form className="filter-bar" onSubmit={handleFilterSubmit}>
          <div className="filter-field" style={{ flex: '2 1 220px' }}>
            <label htmlFor={searchId}>Search room number or notes</label>
            <input id={searchId} type="search" className="form-input" value={searchInput} onChange={(e) => setSearchInput(e.target.value)} placeholder="e.g. 101, 204, balcony"/>
          </div>

          <div className="filter-field">
            <label htmlFor={statusId}>Status</label>
            <select id={statusId} className="form-select" value={statusFilter} onChange={(e) => {
            setStatusFilter(e.target.value);
            setPage(0);
        }}>
              <option value="">All statuses</option>
              <option value="AVAILABLE">Available</option>
              <option value="OCCUPIED">Occupied</option>
              <option value="UNAVAILABLE">Unavailable</option>
            </select>
          </div>

          <div className="filter-field">
            <label htmlFor={typeId}>Room type</label>
            <select id={typeId} className="form-select" value={typeFilter} onChange={(e) => {
            setTypeFilter(e.target.value);
            setPage(0);
        }}>
              <option value="">All types</option>
              {ROOM_TYPES.map((rt) => (<option key={rt} value={rt}>
                  {ROOM_TYPE_LABELS[rt]}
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

      {loadError && <AlertBanner variant="error" title="Could not load rooms" message={loadError}/>}

      {loading ? (<LoadingState label="Loading rooms"/>) : rooms.length === 0 ? (<EmptyState title="No rooms found" description={hasFilters
                ? 'No rooms match your current search or filter settings.'
                : isLandlord
                    ? 'Add your first boarding house room to begin assigning tenants and generating bills.'
                    : 'No rooms have been registered by the landlord yet.'} action={hasFilters ? (<button type="button" className="btn btn-secondary" onClick={handleClearFilters}>
                Clear filters
              </button>) : isLandlord ? (<button type="button" className="btn btn-primary" onClick={openAddModal}>
                Add room
              </button>) : undefined}/>) : (<>
          {viewMode === 'grid' ? (<div className="key-tag-grid">
              {rooms.map((room) => {
                    const activeCount = room.activeTenantCount ?? 0;
                    return (<article key={room.id} className="room-card">
                    <div className="room-card-top">
                      <KeyTag roomNumber={room.roomNumber} status={room.status} size="md" onClick={() => openDetailModal(room)}/>
                      <span className="text-sm text-muted">
                        {ROOM_TYPE_LABELS[room.type] ?? room.type}
                      </span>
                    </div>

                    <div className="room-card-meta">
                      <div className="room-card-meta-item">
                        <span className="room-card-meta-label">Monthly rate</span>
                        <span className="room-card-meta-value">
                          <PesoAmount amount={room.monthlyRate}/>
                        </span>
                      </div>
                      <div className="room-card-meta-item">
                        <span className="room-card-meta-label">Occupancy</span>
                        <span className="room-card-meta-value">
                          {activeCount} / {room.capacity}
                        </span>
                      </div>
                    </div>

                    {room.notes && <p className="room-card-notes">{room.notes}</p>}

                    <div className="room-card-actions">
                      <button type="button" className="btn btn-sm btn-secondary" onClick={() => openDetailModal(room)} aria-label={`View room ${room.roomNumber}`}>
                        <Eye size={14} aria-hidden="true"/>
                        <span>Details</span>
                      </button>
                      {isLandlord && (<button type="button" className="btn btn-sm btn-secondary" onClick={() => openEditModal(room)} aria-label={`Edit room ${room.roomNumber}`}>
                          <Pencil size={14} aria-hidden="true"/>
                          <span>Edit</span>
                        </button>)}
                      {room.status === 'UNAVAILABLE' ? (<button type="button" className="btn btn-sm btn-secondary" onClick={() => setStatusTarget({ room, nextStatus: 'AVAILABLE' })} aria-label={`Mark room ${room.roomNumber} available`}>
                          <CheckCircle2 size={14} aria-hidden="true"/>
                          <span>Set available</span>
                        </button>) : (<button type="button" className="btn btn-sm btn-danger-outline" onClick={() => setStatusTarget({ room, nextStatus: 'UNAVAILABLE' })} aria-label={`Mark room ${room.roomNumber} unavailable`}>
                          <Ban size={14} aria-hidden="true"/>
                          <span>Set unavailable</span>
                        </button>)}
                    </div>
                  </article>);
                })}
            </div>) : (<ResponsiveTable caption="Rizwill Apartelle rooms ledger">
              <thead>
                <tr>
                  <th scope="col">Room</th>
                  <th scope="col">Type</th>
                  <th scope="col" className="col-num">
                    Occupancy
                  </th>
                  <th scope="col" className="col-num">
                    Monthly rate
                  </th>
                  <th scope="col">Status</th>
                  <th scope="col">Notes</th>
                  <th scope="col" className="col-actions">
                    Actions
                  </th>
                </tr>
              </thead>
              <tbody>
                {rooms.map((room) => {
                    const activeCount = room.activeTenantCount ?? 0;
                    return (<tr key={room.id}>
                      <th scope="row" data-label="Room">
                        <KeyTag roomNumber={room.roomNumber} status={room.status} size="sm" onClick={() => openDetailModal(room)}/>
                      </th>
                      <td data-label="Type">{ROOM_TYPE_LABELS[room.type] ?? room.type}</td>
                      <td data-label="Occupancy" className="col-num">
                        {activeCount} / {room.capacity}
                      </td>
                      <td data-label="Monthly rate" className="col-num">
                        <PesoAmount amount={room.monthlyRate}/>
                      </td>
                      <td data-label="Status">
                        <StatusChip status={room.status === 'OCCUPIED'
                            ? 'ACTIVE'
                            : room.status === 'AVAILABLE'
                                ? 'ALLOWED'
                                : 'DISABLED'} label={room.status === 'OCCUPIED'
                            ? 'Occupied'
                            : room.status === 'AVAILABLE'
                                ? 'Available'
                                : 'Unavailable'}/>
                      </td>
                      <td data-label="Notes" className="text-muted">
                        {room.notes || '—'}
                      </td>
                      <td data-label="Actions" className="col-actions">
                        <div className="row-actions">
                          <button type="button" className="btn btn-sm btn-secondary" onClick={() => openDetailModal(room)} aria-label={`View room ${room.roomNumber}`}>
                            <Eye size={14} aria-hidden="true"/>
                            <span>Details</span>
                          </button>
                          {isLandlord && (<button type="button" className="btn btn-sm btn-secondary" onClick={() => openEditModal(room)} aria-label={`Edit room ${room.roomNumber}`}>
                              <Pencil size={14} aria-hidden="true"/>
                              <span>Edit</span>
                            </button>)}
                          {room.status === 'UNAVAILABLE' ? (<button type="button" className="btn btn-sm btn-secondary" onClick={() => setStatusTarget({ room, nextStatus: 'AVAILABLE' })}>
                              Set available
                            </button>) : (<button type="button" className="btn btn-sm btn-danger-outline" onClick={() => setStatusTarget({ room, nextStatus: 'UNAVAILABLE' })}>
                              Set unavailable
                            </button>)}
                        </div>
                      </td>
                    </tr>);
                })}
              </tbody>
            </ResponsiveTable>)}

          {roomsPage && (<Pagination page={roomsPage.page} totalPages={roomsPage.totalPages} totalElements={roomsPage.totalElements} size={roomsPage.size} onPageChange={setPage}/>)}
        </>)}

      {/* Add / Edit Room Modal */}
      <ModalDialog open={modalMode !== null} onClose={() => !saving && setModalMode(null)} title={modalMode === 'add' ? 'Add room' : `Edit room ${editingRoom?.roomNumber ?? ''}`} description={modalMode === 'edit' && editingRoom
            ? `Currently occupied by ${editingRoom.activeTenantCount ?? 0} active ${(editingRoom.activeTenantCount ?? 0) === 1 ? 'tenant' : 'tenants'}.`
            : 'New rooms start as Available and automatically switch to Occupied when at capacity.'} lightDismiss={!saving} busy={saving}>
        <form onSubmit={handleSaveRoom} noValidate>
          {formErrors.form && (<div style={{ marginBlockEnd: 'var(--space-3)' }}>
              <AlertBanner variant="error" title="Save denied" message={formErrors.form}/>
            </div>)}

          <div className="form-grid">
            <FormField id={roomNumId} label="Room number" hint="e.g. 101, 204-A" required error={formErrors.roomNumber}>
              {(fieldProps) => (<input {...fieldProps} ref={roomNumRef} type="text" className="form-input" value={form.roomNumber} onChange={(e) => updateFormField('roomNumber', e.target.value)} maxLength={30} required autoFocus disabled={saving}/>)}
            </FormField>

            <FormField id={roomTypeId} label="Room type" required>
              {(fieldProps) => (<select {...fieldProps} className="form-select" value={form.type} onChange={(e) => updateFormField('type', e.target.value)} disabled={saving}>
                  {ROOM_TYPES.map((rt) => (<option key={rt} value={rt}>
                      {ROOM_TYPE_LABELS[rt]}
                    </option>))}
                </select>)}
            </FormField>

            <FormField id={capacityId} label="Capacity (beds)" hint={modalMode === 'edit' && editingRoom
            ? `1–20 beds (min ${editingRoom.activeTenantCount ?? 0} occupied)`
            : '1–20 beds'} required error={formErrors.capacity}>
              {(fieldProps) => (<input {...fieldProps} ref={capacityRef} type="number" inputMode="numeric" min={1} max={20} step={1} className="form-input tabular-nums" value={form.capacity} onChange={(e) => updateFormField('capacity', e.target.value)} required disabled={saving}/>)}
            </FormField>

            <FormField id={rateId} label="Monthly rate (₱)" hint="Up to ₱500,000/month" required error={formErrors.monthlyRate}>
              {(fieldProps) => (<input {...fieldProps} ref={rateRef} type="number" inputMode="decimal" min="0.01" max="500000" step="0.01" className="form-input tabular-nums" value={form.monthlyRate} onChange={(e) => updateFormField('monthlyRate', e.target.value)} placeholder="4500.00" required disabled={saving}/>)}
            </FormField>
          </div>

          <FormField id={notesId} label="Notes" hint="e.g. Aircon, private CR, 2nd floor">
            {(fieldProps) => (<textarea {...fieldProps} className="form-textarea" value={form.notes} onChange={(e) => updateFormField('notes', e.target.value)} maxLength={500} disabled={saving}/>)}
          </FormField>

          <div className="button-row button-row--end" style={{ marginBlockStart: 'var(--space-4)' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setModalMode(null)} disabled={saving}>
              Cancel
            </button>
            <button type="submit" className="btn btn-primary" disabled={saving}>
              {saving ? 'Saving…' : modalMode === 'add' ? 'Add room' : 'Save changes'}
            </button>
          </div>
        </form>
      </ModalDialog>

      {/* Room Detail Modal */}
      <ModalDialog open={Boolean(detailRoom)} onClose={closeDetailModal} title={detailRoom ? `Room ${detailRoom.roomNumber}` : 'Room details'} footer={detailRoom && (<>
              {isLandlord && (<button type="button" className="btn btn-secondary" onClick={() => {
                    const target = detailRoom;
                    closeDetailModal();
                    openEditModal(target);
                }}>
                  Edit room
                </button>)}
              <button type="button" className="btn btn-primary" onClick={closeDetailModal}>
                Close
              </button>
            </>)}>
        {detailRoom && (<>
            <div className="audit-meta-grid">
              <div className="audit-meta-item">
                <span className="audit-meta-label">Key tag</span>
                <div>
                  <KeyTag roomNumber={detailRoom.roomNumber} status={detailRoom.status} size="lg" holeBg="mint"/>
                </div>
              </div>
              <div className="audit-meta-item">
                <span className="audit-meta-label">Type and capacity</span>
                <span className="audit-meta-value tabular-nums">
                  {ROOM_TYPE_LABELS[detailRoom.type] ?? detailRoom.type} ·{' '}
                  {detailRoom.activeTenantCount ?? detailRoom.occupants?.length ?? 0} /{' '}
                  {detailRoom.capacity} occupied
                </span>
              </div>
              <div className="audit-meta-item">
                <span className="audit-meta-label">Monthly rate</span>
                <span className="audit-meta-value">
                  <PesoAmount amount={detailRoom.monthlyRate}/>
                </span>
              </div>
            </div>

            {detailRoom.notes && (<div style={{ marginBlockEnd: 'var(--space-3)' }}>
                <div className="audit-meta-label" style={{ marginBlockEnd: '4px' }}>
                  Notes
                </div>
                <p className="prose">{detailRoom.notes}</p>
              </div>)}

            <div>
              <h2 style={{ fontSize: 'var(--text-md)', marginBlockEnd: 'var(--space-2)' }}>
                Active occupants
              </h2>
              {detailLoading ? (<LoadingState label="Loading occupants"/>) : detailError ? (<AlertBanner variant="error" message={detailError}/>) : !detailRoom.occupants || detailRoom.occupants.length === 0 ? (<p className="text-muted text-sm">No active tenants currently assigned to this room.</p>) : (<ul className="occupant-list">
                  {detailRoom.occupants.map((occ) => (<li key={occ.id} className="occupant-list-item">
                      <div>
                        <strong>{occ.fullName}</strong>
                        <div className="text-sm text-muted tabular-nums">
                          {formatPhPhoneDisplay(occ.contactNumber)}
                          {occ.moveInDate ? ` · Moved in ${formatPhDate(occ.moveInDate)}` : ''}
                        </div>
                      </div>
                      <Link to={`/tenants/${occ.id}/statement`} className="btn btn-sm btn-secondary" onClick={closeDetailModal}>
                        View statement
                      </Link>
                    </li>))}
                </ul>)}
            </div>
          </>)}
      </ModalDialog>

      {/* Toggle Available / Unavailable ConfirmDialog */}
      <ConfirmDialog open={Boolean(statusTarget)} onClose={() => setStatusTarget(null)} onConfirm={handleConfirmToggleStatus} title={statusTarget?.nextStatus === 'UNAVAILABLE'
            ? `Mark room ${statusTarget.room.roomNumber} unavailable`
            : `Mark room ${statusTarget?.room.roomNumber ?? ''} available`} message={statusTarget?.nextStatus === 'UNAVAILABLE'
            ? `Room ${statusTarget.room.roomNumber} will be removed from room assignments until marked available again. Rooms with active tenants cannot be marked unavailable.`
            : `Room ${statusTarget?.room.roomNumber ?? ''} will become available for tenant assignments.`} confirmLabel={statusTarget?.nextStatus === 'UNAVAILABLE' ? 'Mark unavailable' : 'Mark available'} variant={statusTarget?.nextStatus === 'UNAVAILABLE' ? 'danger' : 'primary'} loading={togglingStatus}/>
    </AppShell>);
}
