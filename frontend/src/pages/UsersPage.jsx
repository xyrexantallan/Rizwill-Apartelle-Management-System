import { useEffect, useId, useRef, useState } from 'react';
import { Eye, EyeOff, KeyRound, Pencil, RotateCcw, Search, UserCheck, UserPlus, UserX, } from 'lucide-react';
import { apiGet, apiPost, apiPut, ApiError, buildQueryString } from '../api/client';
import { AlertBanner, AppShell, ConfirmDialog, EmptyState, FormField, LoadingState, ModalDialog, Pagination, PasswordChecklist, ResponsiveTable, StatusChip, } from '../components';
import { useAuth } from '../context/useAuth';
import { formatPhDate, validateEmail, validatePasswordStrength, validatePersonName } from '../utils/format';
const PAGE_SIZE = 15;
export function UsersPage() {
    const { user: currentUser, updateLocalUser } = useAuth();
    const [usersPage, setUsersPage] = useState(null);
    const [loading, setLoading] = useState(true);
    const [loadError, setLoadError] = useState(null);
    const [banner, setBanner] = useState(null);
    // Filters
    const [searchInput, setSearchInput] = useState('');
    const [searchQuery, setSearchQuery] = useState('');
    const [roleFilter, setRoleFilter] = useState('');
    const [statusFilter, setStatusFilter] = useState('');
    const [page, setPage] = useState(0);
    const [refreshTick, setRefreshTick] = useState(0);
    // Create caretaker modal state
    const [createOpen, setCreateOpen] = useState(false);
    const [createName, setCreateName] = useState('');
    const [createEmail, setCreateEmail] = useState('');
    const [createTempPwd, setCreateTempPwd] = useState('');
    const [showCreatePwd, setShowCreatePwd] = useState(false);
    const [createErrors, setCreateErrors] = useState({});
    const [creating, setCreating] = useState(false);
    // Edit account modal state
    const [editTarget, setEditTarget] = useState(null);
    const [editName, setEditName] = useState('');
    const [editEmail, setEditEmail] = useState('');
    const [editErrors, setEditErrors] = useState({});
    const [editing, setEditing] = useState(false);
    // Temporary password modal state
    const [tempPwdTarget, setTempPwdTarget] = useState(null);
    const [tempPwdValue, setTempPwdValue] = useState('');
    const [showTempPwd, setShowTempPwd] = useState(false);
    const [tempPwdError, setTempPwdError] = useState(null);
    const [tempPwdFormError, setTempPwdFormError] = useState(null);
    const [issuingTempPwd, setIssuingTempPwd] = useState(false);
    // Disable / Enable confirm state
    const [disableTarget, setDisableTarget] = useState(null);
    const [enableTarget, setEnableTarget] = useState(null);
    const [togglingStatus, setTogglingStatus] = useState(false);
    const searchId = useId();
    const roleId = useId();
    const statusId = useId();
    const createNameId = useId();
    const createEmailId = useId();
    const createPwdId = useId();
    const createPwdRulesId = useId();
    const editNameId = useId();
    const editEmailId = useId();
    const tempPwdId = useId();
    const tempPwdRulesId = useId();
    const createNameRef = useRef(null);
    const createEmailRef = useRef(null);
    const createPwdRef = useRef(null);
    const editNameRef = useRef(null);
    const editEmailRef = useRef(null);
    const tempPwdRef = useRef(null);
    useEffect(() => {
        let cancelled = false;
        const qs = buildQueryString({
            search: searchQuery || undefined,
            role: roleFilter || undefined,
            active: statusFilter === '' ? undefined : statusFilter === 'true',
            page,
            size: PAGE_SIZE,
        });
        apiGet(`/users${qs}`)
            .then((data) => {
            if (cancelled)
                return;
            setUsersPage(data);
            setLoadError(null);
        })
            .catch((err) => {
            if (cancelled)
                return;
            setLoadError(err instanceof ApiError ? err.message : 'Unable to load user accounts right now.');
        })
            .finally(() => {
            if (!cancelled)
                setLoading(false);
        });
        return () => {
            cancelled = true;
        };
    }, [searchQuery, roleFilter, statusFilter, page, refreshTick]);
    const reloadUsers = () => {
        setLoading(true);
        setRefreshTick((t) => t + 1);
    };
    const handleFilterSubmit = (event) => {
        event.preventDefault();
        setPage(0);
        setSearchQuery(searchInput.trim());
    };
    const hasFilters = Boolean(searchQuery || roleFilter || statusFilter);
    const handleClearFilters = () => {
        setSearchInput('');
        setSearchQuery('');
        setRoleFilter('');
        setStatusFilter('');
        setPage(0);
    };
    // --- Create caretaker ---
    const openCreateModal = () => {
        setCreateName('');
        setCreateEmail('');
        setCreateTempPwd('');
        setShowCreatePwd(false);
        setCreateErrors({});
        setCreateOpen(true);
    };
    const handleCreateSubmit = async (event) => {
        event.preventDefault();
        const errs = {};
        const nameCheck = validatePersonName(createName, { requireTwoParts: false, minLength: 2, label: 'Full name' });
        const emailCheck = validateEmail(createEmail);
        if (!nameCheck.valid)
            errs.fullName = nameCheck.error;
        if (!emailCheck.valid)
            errs.email = emailCheck.error;
        const pwdCheck = validatePasswordStrength(createTempPwd);
        if (!createTempPwd)
            errs.temporaryPassword = 'Temporary password is required.';
        else if (!pwdCheck.valid)
            errs.temporaryPassword = pwdCheck.error;
        setCreateErrors(errs);
        if (errs.fullName) {
            createNameRef.current?.focus();
            return;
        }
        if (errs.email) {
            createEmailRef.current?.focus();
            return;
        }
        if (errs.temporaryPassword) {
            createPwdRef.current?.focus();
            return;
        }
        setCreating(true);
        try {
            await apiPost('/users', {
                fullName: nameCheck.normalized,
                email: emailCheck.normalized,
                temporaryPassword: createTempPwd,
            });
            setCreateOpen(false);
            setBanner({
                variant: 'success',
                message: `Account created for ${nameCheck.normalized}. They will be prompted to set a new password on first sign-in.`,
            });
            setPage(0);
            reloadUsers();
        }
        catch (err) {
            if (err instanceof ApiError) {
                const nextErrs = { form: err.message };
                if (err.code === 'DUPLICATE_EMAIL' || err.fieldErrors?.email) {
                    nextErrs.email = err.fieldErrors?.email ?? err.message;
                }
                if (err.code === 'INVALID_USER_NAME' || err.fieldErrors?.fullName)
                    nextErrs.fullName = err.fieldErrors?.fullName ?? err.message;
                if (err.code === 'WEAK_PASSWORD' || err.code === 'PASSWORD_TOO_LONG' || err.fieldErrors?.temporaryPassword) {
                    nextErrs.temporaryPassword = err.fieldErrors?.temporaryPassword ?? err.message;
                }
                setCreateErrors(nextErrs);
            }
            else {
                setCreateErrors({ form: 'Unable to create account right now.' });
            }
        }
        finally {
            setCreating(false);
        }
    };
    // --- Edit account ---
    const openEditModal = (account) => {
        setEditTarget(account);
        setEditName(account.fullName);
        setEditEmail(account.email);
        setEditErrors({});
    };
    const handleEditSubmit = async (event) => {
        event.preventDefault();
        if (!editTarget)
            return;
        const errs = {};
        const nameCheck = validatePersonName(editName, { requireTwoParts: false, minLength: 2, label: 'Full name' });
        const emailCheck = validateEmail(editEmail);
        if (!nameCheck.valid)
            errs.fullName = nameCheck.error;
        if (!emailCheck.valid)
            errs.email = emailCheck.error;
        setEditErrors(errs);
        if (errs.fullName) {
            editNameRef.current?.focus();
            return;
        }
        if (errs.email) {
            editEmailRef.current?.focus();
            return;
        }
        setEditing(true);
        try {
            const updated = await apiPut(`/users/${editTarget.id}`, {
                fullName: nameCheck.normalized,
                email: emailCheck.normalized,
            });
            if (currentUser && updated.id === currentUser.id) {
                updateLocalUser(updated);
            }
            setEditTarget(null);
            setBanner({ variant: 'success', message: `Account updated for ${nameCheck.normalized}.` });
            reloadUsers();
        }
        catch (err) {
            if (err instanceof ApiError) {
                const nextErrs = { form: err.message };
                if (err.code === 'DUPLICATE_EMAIL' || err.fieldErrors?.email) {
                    nextErrs.email = err.fieldErrors?.email ?? err.message;
                }
                if (err.code === 'INVALID_USER_NAME' || err.fieldErrors?.fullName)
                    nextErrs.fullName = err.fieldErrors?.fullName ?? err.message;
                setEditErrors(nextErrs);
            }
            else {
                setEditErrors({ form: 'Unable to update account right now.' });
            }
        }
        finally {
            setEditing(false);
        }
    };
    // --- Issue temporary password ---
    const openTempPwdModal = (account) => {
        setTempPwdTarget(account);
        setTempPwdValue('');
        setShowTempPwd(false);
        setTempPwdError(null);
        setTempPwdFormError(null);
    };
    const handleTempPwdSubmit = async (event) => {
        event.preventDefault();
        if (!tempPwdTarget)
            return;
        const check = validatePasswordStrength(tempPwdValue);
        if (!tempPwdValue) {
            setTempPwdError('Temporary password is required.');
            tempPwdRef.current?.focus();
            return;
        }
        if (!check.valid) {
            setTempPwdError(check.error ?? 'Password does not meet requirements.');
            tempPwdRef.current?.focus();
            return;
        }
        setIssuingTempPwd(true);
        setTempPwdFormError(null);
        try {
            await apiPost(`/users/${tempPwdTarget.id}/temp-password`, {
                temporaryPassword: tempPwdValue,
            });
            const targetName = tempPwdTarget.fullName;
            setTempPwdTarget(null);
            setBanner({
                variant: 'success',
                message: `Temporary password issued for ${targetName}. Existing sessions were signed out and a password change will be required on next sign-in.`,
            });
            reloadUsers();
        }
        catch (err) {
            if (err instanceof ApiError) {
                setTempPwdFormError(err.message);
                if (err.code === 'WEAK_PASSWORD' || err.code === 'PASSWORD_TOO_LONG' || err.fieldErrors?.temporaryPassword) {
                    setTempPwdError(err.fieldErrors?.temporaryPassword ?? err.message);
                    tempPwdRef.current?.focus();
                }
            }
            else {
                setTempPwdFormError('Unable to issue temporary password right now.');
            }
        }
        finally {
            setIssuingTempPwd(false);
        }
    };
    // --- Disable / Re-enable ---
    const handleConfirmDisable = async () => {
        if (!disableTarget)
            return;
        setTogglingStatus(true);
        try {
            await apiPost(`/users/${disableTarget.id}/disable`);
            const name = disableTarget.fullName;
            setDisableTarget(null);
            setBanner({
                variant: 'success',
                message: `Account disabled for ${name}. Any active session has been signed out immediately.`,
            });
            reloadUsers();
        }
        catch (err) {
            setDisableTarget(null);
            setBanner({
                variant: 'error',
                message: err instanceof ApiError ? err.message : 'Unable to disable account right now.',
            });
        }
        finally {
            setTogglingStatus(false);
        }
    };
    const handleConfirmEnable = async () => {
        if (!enableTarget)
            return;
        setTogglingStatus(true);
        try {
            await apiPost(`/users/${enableTarget.id}/enable`);
            const name = enableTarget.fullName;
            setEnableTarget(null);
            setBanner({ variant: 'success', message: `Account re-enabled for ${name}.` });
            reloadUsers();
        }
        catch (err) {
            setEnableTarget(null);
            setBanner({
                variant: 'error',
                message: err instanceof ApiError ? err.message : 'Unable to re-enable account right now.',
            });
        }
        finally {
            setTogglingStatus(false);
        }
    };
    const accounts = usersPage?.content ?? [];
    const totalAccounts = usersPage?.totalElements ?? 0;
    return (<AppShell title="User management" subtitle="Manage staff accounts, issue temporary passwords, and control access" headerActions={<button type="button" className="btn btn-sm btn-primary" onClick={openCreateModal}>
          <UserPlus size={15} aria-hidden="true"/>
          <span>Create account</span>
        </button>}>
      {banner && (<AlertBanner variant={banner.variant} title={banner.variant === 'error' ? 'Action denied' : undefined} message={banner.message} onDismiss={() => setBanner(null)}/>)}

      {!loading && usersPage && (<p className="ledger-summary-line">
          <strong>{totalAccounts}</strong> {totalAccounts === 1 ? 'account' : 'accounts'}
          {hasFilters ? ' matching current filters' : ' total'}
        </p>)}

      {/* Search & filter controls */}
      <search>
        <form className="filter-bar" onSubmit={handleFilterSubmit}>
          <div className="filter-field" style={{ flex: '2 1 240px' }}>
            <label htmlFor={searchId}>Search name or email</label>
            <input id={searchId} type="search" className="form-input" value={searchInput} onChange={(e) => setSearchInput(e.target.value)} placeholder="e.g. Maria Santos or caretaker@…"/>
          </div>

          <div className="filter-field">
            <label htmlFor={roleId}>Role</label>
            <select id={roleId} className="form-select" value={roleFilter} onChange={(e) => {
            setRoleFilter(e.target.value);
            setPage(0);
        }}>
              <option value="">All roles</option>
              <option value="LANDLORD">Landlord</option>
              <option value="CARETAKER">Caretaker</option>
            </select>
          </div>

          <div className="filter-field">
            <label htmlFor={statusId}>Status</label>
            <select id={statusId} className="form-select" value={statusFilter} onChange={(e) => {
            setStatusFilter(e.target.value);
            setPage(0);
        }}>
              <option value="">All statuses</option>
              <option value="true">Active</option>
              <option value="false">Disabled</option>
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

      {loadError && <AlertBanner variant="error" title="Could not load accounts" message={loadError}/>}

      {loading ? (<LoadingState label="Loading user accounts"/>) : accounts.length === 0 ? (<EmptyState title="No accounts found" description={hasFilters
                ? 'No accounts match your current search or filter settings.'
                : 'Create a caretaker account so staff can log visitors, payments, and repairs.'} action={hasFilters ? (<button type="button" className="btn btn-secondary" onClick={handleClearFilters}>
                Clear filters
              </button>) : (<button type="button" className="btn btn-primary" onClick={openCreateModal}>
                Create account
              </button>)}/>) : (<>
          <ResponsiveTable caption="Rizwill Apartelle staff accounts">
            <thead>
              <tr>
                <th scope="col">Name</th>
                <th scope="col">Email</th>
                <th scope="col">Role</th>
                <th scope="col">Status</th>
                <th scope="col">Created</th>
                <th scope="col" className="col-actions">
                  Actions
                </th>
              </tr>
            </thead>
            <tbody>
              {accounts.map((account) => (<tr key={account.id}>
                  <th scope="row" data-label="Name">
                    <div>
                      <strong>{account.fullName}</strong>
                      {account.mustChangePassword && (<div className="text-sm text-muted">Temporary password active</div>)}
                    </div>
                  </th>
                  <td data-label="Email">{account.email}</td>
                  <td data-label="Role">
                    {account.role === 'LANDLORD' ? 'Landlord' : 'Caretaker'}
                  </td>
                  <td data-label="Status">
                    <StatusChip status={account.active ? 'ACTIVE' : 'DISABLED'}/>
                  </td>
                  <td data-label="Created" className="col-date">
                    {formatPhDate(account.createdAt)}
                  </td>
                  <td data-label="Actions" className="col-actions">
                    <div className="row-actions">
                      <button type="button" className="btn btn-sm btn-secondary" onClick={() => openEditModal(account)} aria-label={`Edit ${account.fullName}`}>
                        <Pencil size={14} aria-hidden="true"/>
                        <span>Edit</span>
                      </button>

                      {account.role !== 'LANDLORD' && (<>
                          {account.active ? (<>
                              <button type="button" className="btn btn-sm btn-secondary" onClick={() => openTempPwdModal(account)} aria-label={`Issue temporary password for ${account.fullName}`}>
                                <KeyRound size={14} aria-hidden="true"/>
                                <span>Temp password</span>
                              </button>
                              <button type="button" className="btn btn-sm btn-danger-outline" onClick={() => setDisableTarget(account)} aria-label={`Disable ${account.fullName}`}>
                                <UserX size={14} aria-hidden="true"/>
                                <span>Disable</span>
                              </button>
                            </>) : (<button type="button" className="btn btn-sm btn-secondary" onClick={() => setEnableTarget(account)} aria-label={`Re-enable ${account.fullName}`}>
                              <UserCheck size={14} aria-hidden="true"/>
                              <span>Re-enable</span>
                            </button>)}
                        </>)}
                    </div>
                  </td>
                </tr>))}
            </tbody>
          </ResponsiveTable>

          {usersPage && (<Pagination page={usersPage.page} totalPages={usersPage.totalPages} totalElements={usersPage.totalElements} size={usersPage.size} onPageChange={setPage}/>)}
        </>)}

      {/* Create caretaker modal */}
      <ModalDialog open={createOpen} onClose={() => !creating && setCreateOpen(false)} title="Create caretaker account" description="Accounts are created with Caretaker permissions and require a password change on first sign-in." lightDismiss={!creating}>
        <form onSubmit={handleCreateSubmit} noValidate>
          {createErrors.form && (<div style={{ marginBlockEnd: 'var(--space-3)' }}>
              <AlertBanner variant="error" title="Could not create account" message={createErrors.form}/>
            </div>)}

          <FormField id={createNameId} label="Full name" required error={createErrors.fullName}>
            {(fieldProps) => (<input {...fieldProps} ref={createNameRef} type="text" className="form-input" value={createName} onChange={(e) => {
                setCreateName(e.target.value);
                if (createErrors.fullName)
                    setCreateErrors((p) => ({ ...p, fullName: undefined }));
            }} maxLength={150} required autoFocus disabled={creating}/>)}
          </FormField>

          <FormField id={createEmailId} label="Email address" required error={createErrors.email}>
            {(fieldProps) => (<input {...fieldProps} ref={createEmailRef} type="email" className="form-input" value={createEmail} onChange={(e) => {
                setCreateEmail(e.target.value);
                if (createErrors.email)
                    setCreateErrors((p) => ({ ...p, email: undefined }));
            }} inputMode="email" autoCapitalize="none" autoCorrect="off" spellCheck={false} maxLength={190} required disabled={creating}/>)}
          </FormField>

          <FormField id={createPwdId} label="Temporary password" required error={createErrors.temporaryPassword}>
            {(fieldProps) => (<>
                <PasswordChecklist id={createPwdRulesId} password={createTempPwd}/>
                <div className="password-input-wrap">
                  <input {...fieldProps} ref={createPwdRef} type={showCreatePwd ? 'text' : 'password'} className="form-input" value={createTempPwd} aria-describedby={[createPwdRulesId, fieldProps['aria-describedby']]
                .filter(Boolean)
                .join(' ')} onChange={(e) => {
                setCreateTempPwd(e.target.value);
                if (createErrors.temporaryPassword) {
                    setCreateErrors((p) => ({ ...p, temporaryPassword: undefined }));
                }
            }} autoComplete="new-password" maxLength={72} required disabled={creating}/>
                  <button type="button" className="btn btn-secondary btn-icon" onClick={() => setShowCreatePwd((p) => !p)} aria-pressed={showCreatePwd} aria-label={showCreatePwd ? 'Hide temporary password' : 'Show temporary password'} disabled={creating}>
                    {showCreatePwd ? <EyeOff size={18} aria-hidden="true"/> : <Eye size={18} aria-hidden="true"/>}
                  </button>
                </div>
              </>)}
          </FormField>

          <div className="button-row button-row--end" style={{ marginBlockStart: 'var(--space-4)' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setCreateOpen(false)} disabled={creating}>
              Cancel
            </button>
            <button type="submit" className="btn btn-primary" disabled={creating}>
              {creating ? 'Creating…' : 'Create account'}
            </button>
          </div>
        </form>
      </ModalDialog>

      {/* Edit account modal */}
      <ModalDialog open={Boolean(editTarget)} onClose={() => !editing && setEditTarget(null)} title="Edit account" description={editTarget ? `Updating details for ${editTarget.fullName}` : undefined} size="sm" lightDismiss={!editing}>
        <form onSubmit={handleEditSubmit} noValidate>
          {editErrors.form && (<div style={{ marginBlockEnd: 'var(--space-3)' }}>
              <AlertBanner variant="error" title="Update denied" message={editErrors.form}/>
            </div>)}

          <FormField id={editNameId} label="Full name" required error={editErrors.fullName}>
            {(fieldProps) => (<input {...fieldProps} ref={editNameRef} type="text" className="form-input" value={editName} onChange={(e) => {
                setEditName(e.target.value);
                if (editErrors.fullName)
                    setEditErrors((p) => ({ ...p, fullName: undefined }));
            }} maxLength={150} required autoFocus disabled={editing}/>)}
          </FormField>

          <FormField id={editEmailId} label="Email address" required error={editErrors.email}>
            {(fieldProps) => (<input {...fieldProps} ref={editEmailRef} type="email" className="form-input" value={editEmail} onChange={(e) => {
                setEditEmail(e.target.value);
                if (editErrors.email)
                    setEditErrors((p) => ({ ...p, email: undefined }));
            }} inputMode="email" autoCapitalize="none" autoCorrect="off" spellCheck={false} maxLength={190} required disabled={editing}/>)}
          </FormField>

          <div className="button-row button-row--end" style={{ marginBlockStart: 'var(--space-4)' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setEditTarget(null)} disabled={editing}>
              Cancel
            </button>
            <button type="submit" className="btn btn-primary" disabled={editing}>
              {editing ? 'Updating…' : 'Update account'}
            </button>
          </div>
        </form>
      </ModalDialog>

      {/* Issue temporary password modal */}
      <ModalDialog open={Boolean(tempPwdTarget)} onClose={() => !issuingTempPwd && setTempPwdTarget(null)} title="Issue temporary password" description={tempPwdTarget
            ? `Sets a new temporary password for ${tempPwdTarget.fullName} and signs out active sessions.`
            : undefined} size="sm" lightDismiss={!issuingTempPwd}>
        <form onSubmit={handleTempPwdSubmit} noValidate>
          {tempPwdFormError && (<div style={{ marginBlockEnd: 'var(--space-3)' }}>
              <AlertBanner variant="error" title="Action denied" message={tempPwdFormError}/>
            </div>)}

          <FormField id={tempPwdId} label="New temporary password" required error={tempPwdError}>
            {(fieldProps) => (<>
                <PasswordChecklist id={tempPwdRulesId} password={tempPwdValue}/>
                <div className="password-input-wrap">
                  <input {...fieldProps} ref={tempPwdRef} type={showTempPwd ? 'text' : 'password'} className="form-input" value={tempPwdValue} aria-describedby={[tempPwdRulesId, fieldProps['aria-describedby']]
                .filter(Boolean)
                .join(' ')} onChange={(e) => {
                setTempPwdValue(e.target.value);
                if (tempPwdError)
                    setTempPwdError(null);
            }} autoComplete="new-password" maxLength={72} required autoFocus disabled={issuingTempPwd}/>
                  <button type="button" className="btn btn-secondary btn-icon" onClick={() => setShowTempPwd((p) => !p)} aria-pressed={showTempPwd} aria-label={showTempPwd ? 'Hide temporary password' : 'Show temporary password'} disabled={issuingTempPwd}>
                    {showTempPwd ? <EyeOff size={18} aria-hidden="true"/> : <Eye size={18} aria-hidden="true"/>}
                  </button>
                </div>
              </>)}
          </FormField>

          <div className="button-row button-row--end" style={{ marginBlockStart: 'var(--space-4)' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setTempPwdTarget(null)} disabled={issuingTempPwd}>
              Cancel
            </button>
            <button type="submit" className="btn btn-primary" disabled={issuingTempPwd}>
              {issuingTempPwd ? 'Issuing…' : 'Issue temporary password'}
            </button>
          </div>
        </form>
      </ModalDialog>

      {/* Disable confirm */}
      <ConfirmDialog open={Boolean(disableTarget)} onClose={() => setDisableTarget(null)} onConfirm={handleConfirmDisable} title="Disable caretaker account" message={disableTarget
            ? `Disable ${disableTarget.fullName} (${disableTarget.email})? They will be signed out immediately and unable to log in until re-enabled. Historical records remain preserved.`
            : ''} confirmLabel="Disable account" variant="danger" loading={togglingStatus}/>

      {/* Re-enable confirm */}
      <ConfirmDialog open={Boolean(enableTarget)} onClose={() => setEnableTarget(null)} onConfirm={handleConfirmEnable} title="Re-enable caretaker account" message={enableTarget
            ? `Restore access for ${enableTarget.fullName} (${enableTarget.email})? They will be able to sign in again immediately.`
            : ''} confirmLabel="Re-enable account" variant="primary" loading={togglingStatus}/>
    </AppShell>);
}
