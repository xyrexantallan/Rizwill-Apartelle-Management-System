import { useEffect, useId, useState } from 'react';
import { Eye, Lock, RotateCcw, Search } from 'lucide-react';
import { apiGet, ApiError, buildQueryString } from '../api/client';
import { AlertBanner, AppShell, EmptyState, LoadingState, ModalDialog, Pagination, ResponsiveTable, } from '../components';
import { formatPhDateTime } from '../utils/format';
const PAGE_SIZE = 20;
const ENTITY_TYPE_LABELS = {
    BILL: 'Bill',
    PAYMENT: 'Payment',
    REPAIR: 'Repair',
    BLOCKLIST: 'Blocklist',
    VISITOR: 'Visitor',
    USER: 'User account',
};
const ACTION_LABELS = {
    BILL_EDIT: 'Bill edited',
    BILL_VOID: 'Bill voided',
    BILL_DELETE: 'Bill deleted',
    PAYMENT_EDIT: 'Payment edited',
    PAYMENT_DELETE: 'Payment deleted',
    REPAIR_APPROVE: 'Repair approved',
    REPAIR_REJECT: 'Repair rejected',
    REPAIR_DELETE: 'Repair deleted',
    REPAIR_CANCEL: 'Repair cancelled',
    BLOCKLIST_EDIT: 'Blocklist edited',
    BLOCKLIST_LIFT: 'Blocklist lifted',
    VISITOR_EDIT: 'Visitor log edited',
    VISITOR_DELETE: 'Visitor log deleted',
    USER_CREATE: 'Account created',
    USER_EDIT: 'Account edited',
    USER_TEMP_PASSWORD: 'Temporary password set',
    USER_DISABLE: 'Account disabled',
    USER_ENABLE: 'Account re-enabled',
};
const ENTITY_TYPES = Object.keys(ENTITY_TYPE_LABELS);
const AUDIT_ACTIONS = Object.keys(ACTION_LABELS);
function parseJsonObject(raw) {
    if (!raw || !raw.trim())
        return null;
    try {
        const parsed = JSON.parse(raw);
        if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
            return parsed;
        }
        return { value: parsed };
    }
    catch {
        return { raw };
    }
}
function formatFieldLabel(key) {
    const spaced = key.replace(/([a-z0-9])([A-Z])/g, '$1 $2').replace(/_/g, ' ');
    return spaced.charAt(0).toUpperCase() + spaced.slice(1).toLowerCase();
}
function formatDiffValue(value) {
    if (value === undefined)
        return '—';
    if (value === null)
        return 'None';
    if (typeof value === 'boolean')
        return value ? 'Yes' : 'No';
    if (typeof value === 'object')
        return JSON.stringify(value, null, 2);
    return String(value);
}
export function AuditTrailPage() {
    const [logsPage, setLogsPage] = useState(null);
    const [users, setUsers] = useState([]);
    const [loading, setLoading] = useState(true);
    const [loadError, setLoadError] = useState(null);
    // Filters
    const [searchInput, setSearchInput] = useState('');
    const [searchQuery, setSearchQuery] = useState('');
    const [userId, setUserId] = useState('');
    const [entityType, setEntityType] = useState('');
    const [action, setAction] = useState('');
    const [dateFrom, setDateFrom] = useState('');
    const [dateTo, setDateTo] = useState('');
    const [page, setPage] = useState(0);
    // Selected entry for detail diff modal
    const [selectedLog, setSelectedLog] = useState(null);
    const searchId = useId();
    const userFilterId = useId();
    const typeFilterId = useId();
    const actionFilterId = useId();
    const fromFilterId = useId();
    const toFilterId = useId();
    useEffect(() => {
        let cancelled = false;
        apiGet('/users?page=0&size=100')
            .then((res) => {
            if (!cancelled)
                setUsers(res.content);
        })
            .catch(() => {
            // Non-blocking: filter still works without user list
        });
        return () => {
            cancelled = true;
        };
    }, []);
    useEffect(() => {
        let cancelled = false;
        const qs = buildQueryString({
            userId: userId || undefined,
            action: action || undefined,
            entityType: entityType || undefined,
            dateFrom: dateFrom || undefined,
            dateTo: dateTo || undefined,
            search: searchQuery || undefined,
            page,
            size: PAGE_SIZE,
        });
        apiGet(`/audit-logs${qs}`)
            .then((data) => {
            if (cancelled)
                return;
            setLogsPage(data);
            setLoadError(null);
        })
            .catch((err) => {
            if (cancelled)
                return;
            setLoadError(err instanceof ApiError ? err.message : 'Unable to load audit trail right now.');
        })
            .finally(() => {
            if (!cancelled)
                setLoading(false);
        });
        return () => {
            cancelled = true;
        };
    }, [userId, action, entityType, dateFrom, dateTo, searchQuery, page]);
    const handleFilterSubmit = (event) => {
        event.preventDefault();
        setPage(0);
        setSearchQuery(searchInput.trim());
    };
    const hasFilters = Boolean(searchQuery || userId || entityType || action || dateFrom || dateTo);
    const handleClearFilters = () => {
        setSearchInput('');
        setSearchQuery('');
        setUserId('');
        setEntityType('');
        setAction('');
        setDateFrom('');
        setDateTo('');
        setPage(0);
    };
    const entries = logsPage?.content ?? [];
    const totalEntries = logsPage?.totalElements ?? 0;
    const oldMap = selectedLog ? parseJsonObject(selectedLog.oldValues) : null;
    const newMap = selectedLog ? parseJsonObject(selectedLog.newValues) : null;
    const diffKeys = Array.from(new Set([...(oldMap ? Object.keys(oldMap) : []), ...(newMap ? Object.keys(newMap) : [])]));
    return (<AppShell title="Audit trail" subtitle="Read-only record of sensitive account, billing, repair, and security changes">
      <div className="ledger-toolbar-row">
        <p className="ledger-summary-line">
          {!loading && logsPage ? (<>
              <strong>{totalEntries}</strong>{' '}
              {totalEntries === 1 ? 'audit entry' : 'audit entries'}
              {hasFilters ? ' matching current filters' : ' recorded'}
            </>) : ('Audit log')}
        </p>
        <div className="text-sm text-muted" style={{ display: 'inline-flex', alignItems: 'center', gap: '6px' }}>
          <Lock size={14} aria-hidden="true"/>
          <span>Recorded automatically and cannot be edited or deleted.</span>
        </div>
      </div>

      {/* Filters */}
      <search>
        <form className="filter-bar" onSubmit={handleFilterSubmit}>
          <div className="filter-field" style={{ flex: '2 1 220px' }}>
            <label htmlFor={searchId}>Search description or user</label>
            <input id={searchId} type="search" className="form-input" value={searchInput} onChange={(e) => setSearchInput(e.target.value)} placeholder="Keyword, email, or record detail"/>
          </div>

          <div className="filter-field">
            <label htmlFor={userFilterId}>User</label>
            <select id={userFilterId} className="form-select" value={userId} onChange={(e) => {
            setUserId(e.target.value);
            setPage(0);
        }}>
              <option value="">All users</option>
              {users.map((u) => (<option key={u.id} value={String(u.id)}>
                  {u.fullName} ({u.role === 'LANDLORD' ? 'Landlord' : 'Caretaker'})
                </option>))}
            </select>
          </div>

          <div className="filter-field">
            <label htmlFor={typeFilterId}>Record type</label>
            <select id={typeFilterId} className="form-select" value={entityType} onChange={(e) => {
            setEntityType(e.target.value);
            setPage(0);
        }}>
              <option value="">All types</option>
              {ENTITY_TYPES.map((type) => (<option key={type} value={type}>
                  {ENTITY_TYPE_LABELS[type]}
                </option>))}
            </select>
          </div>

          <div className="filter-field">
            <label htmlFor={actionFilterId}>Action</label>
            <select id={actionFilterId} className="form-select" value={action} onChange={(e) => {
            setAction(e.target.value);
            setPage(0);
        }}>
              <option value="">All actions</option>
              {AUDIT_ACTIONS.map((act) => (<option key={act} value={act}>
                  {ACTION_LABELS[act]}
                </option>))}
            </select>
          </div>

          <div className="filter-field">
            <label htmlFor={fromFilterId}>Date from</label>
            <input id={fromFilterId} type="date" className="form-input tabular-nums" value={dateFrom} max={dateTo || undefined} onChange={(e) => {
            setDateFrom(e.target.value);
            setPage(0);
        }}/>
          </div>

          <div className="filter-field">
            <label htmlFor={toFilterId}>Date to</label>
            <input id={toFilterId} type="date" className="form-input tabular-nums" value={dateTo} min={dateFrom || undefined} onChange={(e) => {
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

      {loadError && (<AlertBanner variant="error" title="Could not load audit trail" message={loadError}/>)}

      {loading ? (<LoadingState label="Loading audit entries"/>) : entries.length === 0 ? (<EmptyState title="No audit entries found" description={hasFilters
                ? 'No audit records match your selected filters.'
                : 'Sensitive actions such as account changes, bill voids, repair approvals, and blocklist edits will appear here automatically.'} action={hasFilters ? (<button type="button" className="btn btn-secondary" onClick={handleClearFilters}>
                Clear filters
              </button>) : undefined}/>) : (<>
          <ResponsiveTable caption="Audit trail entries">
            <thead>
              <tr>
                <th scope="col">Date and time</th>
                <th scope="col">Performed by</th>
                <th scope="col">Action</th>
                <th scope="col">Record</th>
                <th scope="col">Description</th>
                <th scope="col" className="col-actions">
                  Details
                </th>
              </tr>
            </thead>
            <tbody>
              {entries.map((entry) => (<tr key={entry.id}>
                  <th scope="row" data-label="Date and time" className="col-date">
                    {formatPhDateTime(entry.createdAt)}
                  </th>
                  <td data-label="Performed by">
                    <div>{entry.performedByName}</div>
                    <div className="text-sm text-muted">
                      {entry.performedByRole === 'LANDLORD' ? 'Landlord' : 'Caretaker'}
                    </div>
                  </td>
                  <td data-label="Action">
                    <strong>{ACTION_LABELS[entry.action] ?? entry.action}</strong>
                  </td>
                  <td data-label="Record" className="tabular-nums">
                    {ENTITY_TYPE_LABELS[entry.entityType] ?? entry.entityType}
                    {entry.entityId != null ? ` #${entry.entityId}` : ''}
                  </td>
                  <td data-label="Description">{entry.description}</td>
                  <td data-label="Details" className="col-actions">
                    <button type="button" className="btn btn-sm btn-secondary" onClick={() => setSelectedLog(entry)} aria-label={`View audit details for entry #${entry.id}`}>
                      <Eye size={14} aria-hidden="true"/>
                      <span>View diff</span>
                    </button>
                  </td>
                </tr>))}
            </tbody>
          </ResponsiveTable>

          {logsPage && (<Pagination page={logsPage.page} totalPages={logsPage.totalPages} totalElements={logsPage.totalElements} size={logsPage.size} onPageChange={setPage}/>)}
        </>)}

      {/* Read-only detail & Old vs New diff modal */}
      <ModalDialog open={Boolean(selectedLog)} onClose={() => setSelectedLog(null)} title={selectedLog
            ? `${ACTION_LABELS[selectedLog.action] ?? selectedLog.action} — Audit #${selectedLog.id}`
            : 'Audit entry details'} size="lg" footer={<button type="button" className="btn btn-secondary" onClick={() => setSelectedLog(null)}>
            Close
          </button>}>
        {selectedLog && (<>
            <div className="audit-meta-grid">
              <div className="audit-meta-item">
                <span className="audit-meta-label">Timestamp (Philippine time)</span>
                <span className="audit-meta-value tabular-nums">
                  {formatPhDateTime(selectedLog.createdAt)}
                </span>
              </div>
              <div className="audit-meta-item">
                <span className="audit-meta-label">Performed by</span>
                <span className="audit-meta-value">
                  {selectedLog.performedByName} (
                  {selectedLog.performedByRole === 'LANDLORD' ? 'Landlord' : 'Caretaker'})
                </span>
              </div>
              <div className="audit-meta-item">
                <span className="audit-meta-label">Record</span>
                <span className="audit-meta-value tabular-nums">
                  {ENTITY_TYPE_LABELS[selectedLog.entityType] ?? selectedLog.entityType}
                  {selectedLog.entityId != null ? ` #${selectedLog.entityId}` : ''}
                </span>
              </div>
            </div>

            <div style={{ marginBlockEnd: 'var(--space-3)' }}>
              <div className="audit-meta-label" style={{ marginBlockEnd: '4px' }}>
                Summary
              </div>
              <p className="prose">{selectedLog.description}</p>
            </div>

            {diffKeys.length > 0 ? (<ResponsiveTable caption="Old values compared with new values" hideCaption={false}>
                <thead>
                  <tr>
                    <th scope="col">Field</th>
                    <th scope="col">Old value</th>
                    <th scope="col">New value</th>
                  </tr>
                </thead>
                <tbody>
                  {diffKeys.map((key) => {
                    const oldVal = formatDiffValue(oldMap?.[key]);
                    const newVal = formatDiffValue(newMap?.[key]);
                    const changed = oldVal !== newVal;
                    return (<tr key={key} className={changed ? 'audit-diff-row--changed' : undefined}>
                        <th scope="row" data-label="Field">
                          {formatFieldLabel(key)}
                        </th>
                        <td data-label="Old value" className="audit-code-value">
                          {oldVal}
                        </td>
                        <td data-label="New value" className="audit-code-value">
                          {newVal}
                        </td>
                      </tr>);
                })}
                </tbody>
              </ResponsiveTable>) : (<p className="text-muted text-sm">
                No structured field values were recorded for this entry.
              </p>)}
          </>)}
      </ModalDialog>
    </AppShell>);
}
