import { Pencil, Trash2 } from 'lucide-react';
import {
    AlertBanner,
    KeyTag,
    LoadingState,
    ModalDialog,
    PesoAmount,
    StatusChip,
} from '../../../shared/components';
import { formatPhDate, formatPhPhoneDisplay } from '../../../shared/utils/format';
import {
    REPAIR_CATEGORY_LABELS,
    formatVarianceText,
    getRoomStatusSafe,
} from '../utils/repairHelpers';

export function RepairDetailModal({
    repair,
    loading,
    error,
    canModify,
    isLandlord,
    onClose,
    onEdit,
    onDelete,
}) {
    const showPendingActions =
        repair && repair.status === 'PENDING_APPROVAL' && (canModify || isLandlord);

    return (
        <ModalDialog
            open={repair !== null}
            onClose={onClose}
            title={
                repair
                    ? `${repair.categoryLabel || REPAIR_CATEGORY_LABELS[repair.category]} — Room ${repair.roomNumber}`
                    : 'Repair request details'
            }
            size="lg"
            footer={
                showPendingActions ? (
                    <div className="button-row button-row--end" style={{ width: '100%' }}>
                        {canModify && (
                            <button
                                type="button"
                                className="btn btn-secondary"
                                onClick={() => onEdit(repair)}
                            >
                                <Pencil size={15} aria-hidden="true" />
                                <span>Edit</span>
                            </button>
                        )}
                        {isLandlord && (
                            <button
                                type="button"
                                className="btn btn-danger-outline"
                                onClick={() => onDelete(repair)}
                            >
                                <Trash2 size={15} aria-hidden="true" />
                                <span>Delete</span>
                            </button>
                        )}
                    </div>
                ) : undefined
            }
        >
            {loading && !repair ? (
                <LoadingState label="Loading repair details" />
            ) : repair ? (
                <div style={{ display: 'flex', flexDirection: 'column', gap: 'var(--space-3)' }}>
                    {error && <AlertBanner variant="error" message={error} />}

                    <div style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: '8px' }}>
                        <KeyTag
                            roomNumber={repair.roomNumber}
                            status={getRoomStatusSafe(repair.roomStatus)}
                            size="sm"
                        />
                        <StatusChip status={repair.status} size="md" />
                        <StatusChip status={repair.priority} size="md" />
                    </div>

                    <div>
                        <div className="audit-meta-label">Description</div>
                        <p className="prose" style={{ marginBlockStart: '4px' }}>
                            {repair.description}
                        </p>
                    </div>

                    {repair.remarks && (
                        <AlertBanner
                            variant={repair.status === 'REJECTED' ? 'error' : 'info'}
                            title={repair.status === 'REJECTED' ? 'Rejection reason' : 'Remarks'}
                            message={repair.remarks}
                        />
                    )}

                    <div className="audit-meta-grid" style={{ marginBlockEnd: 0 }}>
                        <div className="audit-meta-item">
                            <span className="audit-meta-label">Estimated cost</span>
                            <span className="audit-meta-value">
                                <PesoAmount amount={repair.estimatedCost} />
                            </span>
                        </div>
                        <div className="audit-meta-item">
                            <span className="audit-meta-label">Actual cost</span>
                            <span className="audit-meta-value">
                                {repair.actualCost != null ? (
                                    <PesoAmount amount={repair.actualCost} />
                                ) : (
                                    <span className="text-muted">Pending completion</span>
                                )}
                            </span>
                        </div>
                        <div className="audit-meta-item">
                            <span className="audit-meta-label">Cost variance</span>
                            <span
                                className="audit-meta-value tabular-nums"
                                style={{
                                    fontWeight: 600,
                                    color:
                                        repair.costVariance != null && repair.costVariance > 0
                                            ? 'var(--color-stamp-red)'
                                            : repair.costVariance != null &&
                                                repair.costVariance < 0
                                              ? 'var(--color-stamp-green)'
                                              : 'var(--color-ink)',
                                }}
                            >
                                {formatVarianceText(repair.costVariance, repair.costVariancePercent)}
                            </span>
                        </div>
                    </div>

                    <div className="audit-meta-grid" style={{ marginBlockEnd: 0 }}>
                        <div className="audit-meta-item">
                            <span className="audit-meta-label">Reported</span>
                            <span className="audit-meta-value tabular-nums">
                                {formatPhDate(repair.reportedDate)}
                                {repair.reportedByName ? ` · ${repair.reportedByName}` : ''}
                            </span>
                        </div>

                        {repair.repairerName && (
                            <div className="audit-meta-item">
                                <span className="audit-meta-label">Dispatched repairer</span>
                                <span className="audit-meta-value tabular-nums">
                                    {repair.repairerName}
                                    {repair.repairerContact
                                        ? ` · ${formatPhPhoneDisplay(repair.repairerContact)}`
                                        : ''}
                                </span>
                            </div>
                        )}

                        {repair.resolvedDate && (
                            <div className="audit-meta-item">
                                <span className="audit-meta-label">Resolved</span>
                                <span className="audit-meta-value tabular-nums">
                                    {formatPhDate(repair.resolvedDate)}
                                </span>
                            </div>
                        )}
                    </div>
                </div>
            ) : null}
        </ModalDialog>
    );
}
