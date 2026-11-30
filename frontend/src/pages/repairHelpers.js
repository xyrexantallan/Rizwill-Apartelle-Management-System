import { formatPeso, formatPhYearMonth, getCurrentPhYearMonth } from '../utils/format';
export const REPAIR_CATEGORY_LABELS = {
    PLUMBING: 'Plumbing',
    ELECTRICAL: 'Electrical',
    CARPENTRY: 'Carpentry',
    APPLIANCE: 'Appliance',
    LOCK_KEY: 'Lock & Key',
    PAINTING_WALLS: 'Painting & Walls',
    PEST_CONTROL: 'Pest Control',
    CLEANING: 'Cleaning',
    OTHER: 'Other',
};
export const REPAIR_CATEGORIES = Object.keys(REPAIR_CATEGORY_LABELS);
export const REPAIR_PRIORITY_LABELS = {
    URGENT: 'Urgent',
    HIGH: 'High',
    MEDIUM: 'Medium',
    LOW: 'Low',
};
export const REPAIR_PRIORITIES = ['URGENT', 'HIGH', 'MEDIUM', 'LOW'];
export const REPAIR_STATUS_LABELS = {
    PENDING_APPROVAL: 'Pending approval',
    APPROVED: 'Approved',
    REJECTED: 'Rejected',
    IN_PROGRESS: 'In progress',
    DONE: 'Done',
    CANCELLED: 'Cancelled',
};
export const REPAIR_STATUSES = [
    'PENDING_APPROVAL',
    'APPROVED',
    'IN_PROGRESS',
    'DONE',
    'REJECTED',
    'CANCELLED',
];
export const ROOM_STATUS_LABELS = {
    AVAILABLE: 'Vacant',
    OCCUPIED: 'Occupied',
    UNAVAILABLE: 'Unavailable',
};
const HISTORY_EVENT_LABELS = {
    CREATED: 'Request submitted',
    AUTO_APPROVED: 'Approved automatically',
    EDITED: 'Request edited',
    RESUBMITTED: 'Resubmitted',
    APPROVED: 'Approved by Landlord',
    REJECTED: 'Rejected by Landlord',
    DISPATCHED: 'Repairer dispatched',
    COMPLETED: 'Marked done',
    CANCELLED: 'Cancelled by Landlord',
};
export function getHistoryEventLabel(event) {
    return HISTORY_EVENT_LABELS[event] ?? event;
}
export function getRoomStatusSafe(status) {
    if (status === 'OCCUPIED' || status === 'UNAVAILABLE' || status === 'AVAILABLE') {
        return status;
    }
    return 'AVAILABLE';
}
export function getCurrentPhMonth() {
    return getCurrentPhYearMonth();
}
export function formatMonthLabel(yearMonth) {
    return formatPhYearMonth(yearMonth);
}
export function computeCostVariance(estimated, actual, overrunPercent = 20) {
    const safePct = Number.isFinite(Number(overrunPercent)) && Number(overrunPercent) >= 0
        ? Number(overrunPercent)
        : 20;
    const variance = Math.round((actual - estimated) * 100) / 100;
    const percent = estimated > 0 ? Math.round(((actual - estimated) / estimated) * 10000) / 100 : null;
    const multiplier = 1 + safePct / 100;
    const caretakerMaxCost = Math.round(estimated * multiplier * 100) / 100;
    const exceedsCaretakerCap = Math.round(actual * 100) > Math.round(estimated * multiplier * 100);
    return {
        variance,
        percent,
        overrunPercent: safePct,
        exceedsCaretakerCap,
        caretakerMaxCost,
    };
}
export function formatVarianceText(variance, percent) {
    if (variance == null || !Number.isFinite(variance)) {
        return '—';
    }
    const sign = variance > 0 ? '+' : '';
    const pesoText = `${sign}${formatPeso(variance)}`;
    if (percent == null || !Number.isFinite(percent)) {
        return pesoText;
    }
    const pctSign = percent > 0 ? '+' : '';
    return `${pesoText} (${pctSign}${percent.toFixed(1)}%)`;
}
export function pluralize(count, singular, plural) {
    return `${count} ${count === 1 ? singular : (plural ?? `${singular}s`)}`;
}
