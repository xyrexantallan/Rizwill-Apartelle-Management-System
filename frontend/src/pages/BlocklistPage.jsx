import { useEffect, useId, useRef, useState } from 'react';
import { Pencil, RotateCcw, Search, ShieldBan, ShieldOff } from 'lucide-react';
import { apiGet, apiPost, apiPut, ApiError, buildQueryString } from '../api/client';
import { AlertBanner, AppShell, ConfirmDialog, EmptyState, FormField, LoadingState, ModalDialog, Pagination, ResponsiveTable, StatusChip, } from '../components';
import { useAuth } from '../context/useAuth';
import { formatPhDate, formatPhDateTime, formatPhPhoneDisplay, getTodayPhIso, validatePersonName, validatePhPhone, } from '../utils/format';
const PAGE_SIZE = 15;
const CATEGORY_LABELS = {
    THEFT: 'Theft',
    HARASSMENT: 'Harassment',
    UNPAID_DEBT: 'Unpaid debt',
    DISTURBANCE: 'Disturbance',
    OTHER: 'Other',
};
const CATEGORIES = Object.keys(CATEGORY_LABELS);
const DEFAULT_FORM = {
    fullName: '',
    contactNumber: '',
    reasonCategory: 'DISTURBANCE',
    reason: '',
    permanent: true,
    expiresAt: '',
};
function validateBlocklistForm(form) {
    const errors = {};
    const nameRes = validatePersonName(form.fullName, { requireTwoParts: true, label: 'Full name' });
    if (!nameRes.valid) {
        errors.fullName = nameRes.error;
    }
    if (form.contactNumber.trim()) {
        const phone = validatePhPhone(form.contactNumber, false);
        if (!phone.valid) {
            errors.contactNumber = phone.error;
        }
    }
    const trimmedReason = form.reason.trim();
    if (!trimmedReason) {
        errors.reason = 'Reason is required.';
    }
    else if (trimmedReason.length < 5 || !/\p{L}/u.test(trimmedReason)) {
        errors.reason = 'Please enter a clear reason (at least 5 characters).';
    }
    if (!form.permanent) {
        if (!form.expiresAt) {
            errors.expiresAt = 'Choose an expiry date for a temporary ban.';
        }
        else if (form.expiresAt < getTodayPhIso()) {
            errors.expiresAt = 'Expiry date must be today or a future date.';
        }
    }
    return errors;
}
export function BlocklistPage() {
    const { isLandlord } = useAuth();
    const [entriesPage, setEntriesPage] = useState(null);
    const [loading, setLoading] = useState(true);
    const [loadError, setLoadError] = useState(null);
    const [banner, setBanner] = useState(null);
    // Filters
    const [searchInput, setSearchInput] = useState('');
    const [searchQuery, setSearchQuery] = useState('');
    const [statusFilter, setStatusFilter] = useState('');
    const [categoryFilter, setCategoryFilter] = useState('');
    const [page, setPage] = useState(0);
    const [refreshTick, setRefreshTick] = useState(0);
    // Add / Edit modal
    const [modalMode, setModalMode] = useState(null);
    const [editingEntry, setEditingEntry] = useState(null);
    const [form, setForm] = useState(DEFAULT_FORM);
    const [formErrors, setFormErrors] = useState({});
    const [saving, setSaving] = useState(false);
    // Lift ban confirm (Landlord only)
    const [liftTarget, setLiftTarget] = useState(null);
    const [lifting, setLifting] = useState(false);
    const searchId = useId();
    const statusId = useId();
    const categoryId = useId();
    const nameId = useId();
    const phoneId = useId();
    const formCatId = useId();
    const reasonId = useId();
    const permId = useId();
    const tempId = useId();
    const expiresId = useId();
    const nameRef = useRef(null);
    const phoneRef = useRef(null);
    const reasonRef = useRef(null);
    const expiresRef = useRef(null);
    useEffect(() => {
        let cancelled = false;
        const qs = buildQueryString({
            name: searchQuery || undefined,
            status: statusFilter || undefined,
            category: categoryFilter || undefined,
            page,
            size: PAGE_SIZE,
        });
        apiGet(`/blocklist${qs}`)
            .then((data) => {
            if (cancelled)
                return;
            setEntriesPage(data);
            setLoadError(null);
        })
            .catch((err) => {
            if (cancelled)
                return;
            setLoadError(err instanceof ApiError ? err.message : 'Unable to load blocklist right now.');
        })
            .finally(() => {
            if (!cancelled)
                setLoading(false);
        });
        return () => {
            cancelled = true;
        };
    }, [searchQuery, statusFilter, categoryFilter, page, refreshTick]);
    const reloadEntries = () => {
        setLoading(true);
        setRefreshTick((t) => t + 1);
    };
    const handleFilterSubmit = (event) => {
        event.preventDefault();
        setPage(0);
        setSearchQuery(searchInput.trim());
    };
    const hasFilters = Boolean(searchQuery || statusFilter || categoryFilter);
    const handleClearFilters = () => {
        setSearchInput('');
        setSearchQuery('');
        setStatusFilter('');
        setCategoryFilter('');
        setPage(0);
    };
    const openAddModal = () => {
        setModalMode('add');
        setEditingEntry(null);
        setForm(DEFAULT_FORM);
        setFormErrors({});
    };
    const openEditModal = (entry) => {
        setModalMode('edit');
        setEditingEntry(entry);
        setForm({
            fullName: entry.fullName,
            contactNumber: entry.contactNumber ?? '',
            reasonCategory: entry.reasonCategory,
            reason: entry.reason,
            permanent: entry.permanent,
            expiresAt: entry.expiresAt ?? '',
        });
        setFormErrors({});
    };
    const updateField = (key, value) => {
        const next = { ...form, [key]: value };
        setForm(next);
        if (key === 'fullName' && typeof value === 'string') {
            const nameRes = value.trim()
                ? validatePersonName(value, { requireTwoParts: true, label: 'Full name' })
                : { valid: true };
            setFormErrors((prev) => ({
                ...prev,
                form: undefined,
                fullName: nameRes.valid ? undefined : nameRes.error,
            }));
        }
        else if (key === 'contactNumber' && typeof value === 'string') {
            const res = validatePhPhone(value, false);
            setFormErrors((prev) => ({
                ...prev,
                form: undefined,
                contactNumber: value.trim() && !res.valid ? res.error : undefined,
            }));
        }
        else {
            setFormErrors((prev) => ({ ...prev, form: undefined, [key]: undefined }));
        }
    };
    const handleSaveEntry = async (event) => {
        event.preventDefault();
        const errors = validateBlocklistForm(form);
        setFormErrors(errors);
        if (errors.fullName) {
            nameRef.current?.focus();
            return;
        }
        if (errors.contactNumber) {
            phoneRef.current?.focus();
            return;
        }
        if (errors.reason) {
            reasonRef.current?.focus();
            return;
        }
        if (errors.expiresAt) {
            expiresRef.current?.focus();
            return;
        }
        const payload = {
            fullName: form.fullName.trim(),
            contactNumber: form.contactNumber.trim() || null,
            reasonCategory: form.reasonCategory,
            reason: form.reason.trim(),
            permanent: form.permanent,
            expiresAt: form.permanent ? null : form.expiresAt,
        };
        setSaving(true);
        try {
            if (modalMode === 'add') {
                const created = await apiPost('/blocklist', payload);
                setModalMode(null);
                setBanner({ variant: 'success', message: `${created.fullName} added to blocklist.` });
                setPage(0);
            }
            else if (editingEntry) {
                const updated = await apiPut(`/blocklist/${editingEntry.id}`, payload);
                setModalMode(null);
                setBanner({ variant: 'success', message: `Blocklist entry updated for ${updated.fullName}.` });
            }
            reloadEntries();
        }
        catch (err) {
            if (err instanceof ApiError) {
                setFormErrors({
                    form: err.message,
                    fullName: err.fieldErrors?.fullName,
                    contactNumber: err.fieldErrors?.contactNumber,
                    reason: err.fieldErrors?.reason,
                    expiresAt: err.fieldErrors?.expiresAt,
                });
            }
            else {
                setFormErrors({ form: 'Unable to save blocklist entry right now.' });
            }
        }
        finally {
            setSaving(false);
        }
    };
    const handleConfirmLift = async (reason) => {
        if (!liftTarget || !reason)
            return;
        setLifting(true);
        try {
            const lifted = await apiPost(`/blocklist/${liftTarget.id}/lift`, { reason });
            setLiftTarget(null);
            setBanner({
                variant: 'success',
                message: `Ban lifted for ${lifted.fullName}. The historical record remains visible as Lifted.`,
            });
            reloadEntries();
        }
        catch (err) {
            setLiftTarget(null);
            setBanner({
                variant: 'error',
                message: err instanceof ApiError ? err.message : 'Unable to lift ban right now.',
            });
        }
        finally {
            setLifting(false);
        }
    };
    const entries = entriesPage?.content ?? [];
    return (<AppShell title="Blocklist" subtitle="People who are stopped or flagged when they try to check in as visitors" headerActions={<button type="button" className="btn btn-sm btn-primary" onClick={openAddModal}>
          <ShieldBan size={15} aria-hidden="true"/>
          <span>Add to blocklist</span>
        </button>}>
      {banner && (<AlertBanner variant={banner.variant} title={banner.variant === 'error' ? 'Action denied' : undefined} message={banner.message} onDismiss={() => setBanner(null)}/>)}

      {/* Search & filters */}
      <search>
        <form className="filter-bar" onSubmit={handleFilterSubmit}>
          <div className="filter-field" style={{ flex: '2 1 220px' }}>
            <label htmlFor={searchId}>Search name</label>
            <input id={searchId} type="search" className="form-input" value={searchInput} onChange={(e) => setSearchInput(e.target.value)} placeholder="Visitor full name"/>
          </div>

          <div className="filter-field">
            <label htmlFor={statusId}>Status</label>
            <select id={statusId} className="form-select" value={statusFilter} onChange={(e) => {
            setStatusFilter(e.target.value);
            setPage(0);
        }}>
              <option value="">All statuses</option>
              <option value="ACTIVE">Active</option>
              <option value="LIFTED">Lifted</option>
              <option value="EXPIRED">Expired</option>
            </select>
          </div>

          <div className="filter-field">
            <label htmlFor={categoryId}>Category</label>
            <select id={categoryId} className="form-select" value={categoryFilter} onChange={(e) => {
            setCategoryFilter(e.target.value);
            setPage(0);
        }}>
              <option value="">All categories</option>
              {CATEGORIES.map((cat) => (<option key={cat} value={cat}>
                  {CATEGORY_LABELS[cat]}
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

      {loadError && (<AlertBanner variant="error" title="Could not load blocklist" message={loadError}/>)}

      {loading ? (<LoadingState label="Loading blocklist"/>) : entries.length === 0 ? (<EmptyState title="No blocklist entries found" description={hasFilters
                ? 'No blocklist entries match your current search or filter settings.'
                : 'Restricted visitors added here are automatically flagged or denied during visitor check-in.'} action={hasFilters ? (<button type="button" className="btn btn-secondary" onClick={handleClearFilters}>
                Clear filters
              </button>) : (<button type="button" className="btn btn-primary" onClick={openAddModal}>
                Add to blocklist
              </button>)}/>) : (<>
          <ResponsiveTable caption="Rizwill Apartelle visitor blocklist">
            <thead>
              <tr>
                <th scope="col">Person</th>
                <th scope="col">Phone</th>
                <th scope="col">Category and reason</th>
                <th scope="col">Duration</th>
                <th scope="col" className="col-num">
                  Denied attempts
                </th>
                <th scope="col">Status</th>
                <th scope="col" className="col-actions">
                  Actions
                </th>
              </tr>
            </thead>
            <tbody>
              {entries.map((entry) => (<tr key={entry.id}>
                  <th scope="row" data-label="Person">
                    <strong>{entry.fullName}</strong>
                    {entry.createdByName && (<div className="text-sm text-muted">Added by {entry.createdByName}</div>)}
                  </th>
                  <td data-label="Phone" className="col-phone">
                    {entry.contactNumber ? (formatPhPhoneDisplay(entry.contactNumber)) : (<span className="text-muted">No phone on file</span>)}
                  </td>
                  <td data-label="Category and reason">
                    <div>
                      <strong>{CATEGORY_LABELS[entry.reasonCategory] ?? entry.reasonCategory}</strong>
                    </div>
                    <div className="text-sm">{entry.reason}</div>
                    {entry.status === 'LIFTED' && (<div className="text-sm text-muted" style={{ marginBlockStart: '4px' }}>
                        Lifted by {entry.liftedByName ?? 'Landlord'}
                        {entry.liftedAt ? ` on ${formatPhDateTime(entry.liftedAt)}` : ''}
                        {entry.liftReason ? ` — "${entry.liftReason}"` : ''}
                      </div>)}
                  </td>
                  <td data-label="Duration" className="col-date">
                    {entry.permanent ? 'Permanent' : `Until ${formatPhDate(entry.expiresAt)}`}
                  </td>
                  <td data-label="Denied attempts" className="col-num">
                    <strong>{entry.deniedAttemptsCount}</strong>
                  </td>
                  <td data-label="Status">
                    <StatusChip status={entry.status}/>
                  </td>
                  <td data-label="Actions" className="col-actions">
                    <div className="row-actions">
                      {entry.status === 'ACTIVE' && (<>
                          <button type="button" className="btn btn-sm btn-secondary" onClick={() => openEditModal(entry)} aria-label={`Edit blocklist entry for ${entry.fullName}`}>
                            <Pencil size={14} aria-hidden="true"/>
                            <span>Edit</span>
                          </button>
                          {isLandlord && (<button type="button" className="btn btn-sm btn-danger-outline" onClick={() => setLiftTarget(entry)} aria-label={`Lift ban for ${entry.fullName}`}>
                              <ShieldOff size={14} aria-hidden="true"/>
                              <span>Lift ban</span>
                            </button>)}
                        </>)}
                    </div>
                  </td>
                </tr>))}
            </tbody>
          </ResponsiveTable>

          {entriesPage && (<Pagination page={entriesPage.page} totalPages={entriesPage.totalPages} totalElements={entriesPage.totalElements} size={entriesPage.size} onPageChange={setPage}/>)}
        </>)}

      {/* Add / Edit Blocklist Modal */}
      <ModalDialog open={modalMode !== null} onClose={() => !saving && setModalMode(null)} title={modalMode === 'add'
            ? 'Add to blocklist'
            : `Edit blocklist entry — ${editingEntry?.fullName ?? ''}`} description="Active blocklist entries automatically block exact matches and warn staff on near-matches during visitor check-in." lightDismiss={!saving}>
        <form onSubmit={handleSaveEntry} noValidate>
          {formErrors.form && (<div style={{ marginBlockEnd: 'var(--space-3)' }}>
              <AlertBanner variant="error" title="Save denied" message={formErrors.form}/>
            </div>)}

          <FormField id={nameId} label="Full name" hint="Enter at least first and last name (minimum 2 parts)." required error={formErrors.fullName}>
            {(fieldProps) => (<input {...fieldProps} ref={nameRef} type="text" className="form-input" value={form.fullName} onChange={(e) => updateField('fullName', e.target.value)} maxLength={150} required autoFocus disabled={saving}/>)}
          </FormField>

          <div className="form-grid">
            <FormField id={phoneId} label="Mobile number (optional)" hint="PH mobile format (09XXXXXXXXX) if known." error={formErrors.contactNumber}>
              {(fieldProps) => (<input {...fieldProps} ref={phoneRef} type="tel" inputMode="tel" className="form-input tabular-nums" value={form.contactNumber} onChange={(e) => updateField('contactNumber', e.target.value)} placeholder="0917 123 4567" disabled={saving}/>)}
            </FormField>

            <FormField id={formCatId} label="Reason category" required>
              {(fieldProps) => (<select {...fieldProps} className="form-select" value={form.reasonCategory} onChange={(e) => updateField('reasonCategory', e.target.value)} disabled={saving}>
                  {CATEGORIES.map((cat) => (<option key={cat} value={cat}>
                      {CATEGORY_LABELS[cat]}
                    </option>))}
                </select>)}
            </FormField>
          </div>

          <FormField id={reasonId} label="Incident details and reason" required error={formErrors.reason}>
            {(fieldProps) => (<textarea {...fieldProps} ref={reasonRef} className="form-textarea" value={form.reason} onChange={(e) => updateField('reason', e.target.value)} maxLength={1000} required disabled={saving}/>)}
          </FormField>

          <fieldset className="radio-group">
            <legend>Ban duration</legend>
            <div className="radio-options">
              <label className="radio-option" htmlFor={permId}>
                <input id={permId} type="radio" name="banDuration" checked={form.permanent} onChange={() => {
            setForm((prev) => ({ ...prev, permanent: true, expiresAt: '' }));
            setFormErrors((prev) => ({ ...prev, expiresAt: undefined }));
        }} disabled={saving}/>
                <span>Permanent</span>
              </label>

              <label className="radio-option" htmlFor={tempId}>
                <input id={tempId} type="radio" name="banDuration" checked={!form.permanent} onChange={() => setForm((prev) => ({ ...prev, permanent: false }))} disabled={saving}/>
                <span>Temporary (expires on date)</span>
              </label>
            </div>
          </fieldset>

          {!form.permanent && (<FormField id={expiresId} label="Expires on" hint="Today or a future date. Entry switches to Expired after this date." required error={formErrors.expiresAt}>
              {(fieldProps) => (<input {...fieldProps} ref={expiresRef} type="date" className="form-input tabular-nums" value={form.expiresAt} min={getTodayPhIso()} onChange={(e) => updateField('expiresAt', e.target.value)} required disabled={saving}/>)}
            </FormField>)}

          <div className="button-row button-row--end" style={{ marginBlockStart: 'var(--space-4)' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setModalMode(null)} disabled={saving}>
              Cancel
            </button>
            <button type="submit" className="btn btn-primary" disabled={saving}>
              {saving ? 'Saving…' : modalMode === 'add' ? 'Add to blocklist' : 'Save changes'}
            </button>
          </div>
        </form>
      </ModalDialog>

      {/* Lift Ban ConfirmDialog (Landlord only, required reason) */}
      <ConfirmDialog open={Boolean(liftTarget)} onClose={() => setLiftTarget(null)} onConfirm={handleConfirmLift} title="Lift blocklist ban" message={liftTarget
            ? `Lift the active ban for ${liftTarget.fullName}? The entry will remain in the ledger as Lifted and this action will be logged in the audit trail.`
            : ''} confirmLabel="Lift ban" variant="danger" requireReason minReasonLength={5} reasonLabel="Reason for lifting ban" reasonPlaceholder="Explain why this ban is being lifted" loading={lifting}/>
    </AppShell>);
}
