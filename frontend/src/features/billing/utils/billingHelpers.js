import { formatPeso, formatPhYearMonth, getCurrentPhYearMonth, getTodayPhIso } from '../../../shared/utils/format';
export { getCurrentPhYearMonth };
export function formatBillingMonth(billingMonth, short = false) {
    return formatPhYearMonth(billingMonth, short);
}
export function getDefaultDueDateForMonth(billingMonth, defaultDueDay = 5) {
    const match = /^(\d{4})-(\d{2})$/.exec(billingMonth.trim());
    if (!match)
        return getTodayPhIso();
    const year = Number(match[1]);
    const month = Number(match[2]);
    const lastDay = new Date(Date.UTC(year, month, 0)).getUTCDate();
    const rawDay = Math.trunc(Number(defaultDueDay) || 5);
    const clampedDay = Math.min(Math.max(1, rawDay), lastDay);
    const targetDate = `${match[1]}-${match[2]}-${String(clampedDay).padStart(2, '0')}`;
    const today = getTodayPhIso();
    if (billingMonth === today.slice(0, 7) && today > targetDate) {
        return `${match[1]}-${match[2]}-${String(lastDay).padStart(2, '0')}`;
    }
    return targetDate;
}
export function getMaxDueDateForMonth(billingMonth) {
    const match = /^(\d{4})-(0[1-9]|1[0-2])$/.exec((billingMonth ?? '').trim());
    if (!match)
        return null;
    const year = Number(match[1]);
    const month = Number(match[2]);
    const lastDayDate = new Date(Date.UTC(year, month + 3, 0));
    const maxY = lastDayDate.getUTCFullYear();
    const maxM = String(lastDayDate.getUTCMonth() + 1).padStart(2, '0');
    const maxD = String(lastDayDate.getUTCDate()).padStart(2, '0');
    return `${maxY}-${maxM}-${maxD}`;
}
export function normalizePaymentReference(raw) {
    if (raw == null)
        return '';
    return String(raw).replace(/[\s-]+/g, '').toUpperCase();
}
export function isFakePaymentReference(normalized) {
    if (!normalized)
        return true;
    if (/^(.)\1+$/.test(normalized))
        return true;
    let run = 1;
    for (let i = 1; i < normalized.length; i++) {
        if (normalized[i] === normalized[i - 1]) {
            run += 1;
            if (run >= 6)
                return true;
        }
        else {
            run = 1;
        }
    }
    for (const period of [2, 3]) {
        if (normalized.length >= period * 2) {
            let matches = true;
            for (let i = period; i < normalized.length; i++) {
                if (normalized[i] !== normalized[i % period]) {
                    matches = false;
                    break;
                }
            }
            if (matches)
                return true;
        }
    }
    let asc = 1;
    let desc = 1;
    for (let i = 1; i < normalized.length; i++) {
        const prev = normalized[i - 1];
        const curr = normalized[i];
        const prevIsDigit = prev >= '0' && prev <= '9';
        const currIsDigit = curr >= '0' && curr <= '9';
        const prevIsLetter = prev >= 'A' && prev <= 'Z';
        const currIsLetter = curr >= 'A' && curr <= 'Z';
        const sameCategory = (prevIsDigit && currIsDigit) || (prevIsLetter && currIsLetter);
        const diff = curr.charCodeAt(0) - prev.charCodeAt(0);
        if (sameCategory && diff === 1) {
            asc += 1;
            desc = 1;
        }
        else if (sameCategory && diff === -1) {
            desc += 1;
            asc = 1;
        }
        else {
            asc = 1;
            desc = 1;
        }
        if (asc >= 6 || desc >= 6)
            return true;
    }
    return false;
}
export function validatePaymentReference(method, raw) {
    if (method === 'CASH') {
        return { valid: true, normalized: '', error: undefined };
    }
    const compact = (raw ?? '').replace(/\s+/g, '');
    if (!compact) {
        return {
            valid: false,
            normalized: '',
            error: `Reference number is required for ${formatPaymentMethod(method)}.`,
        };
    }
    if ((raw ?? '').trim().length > 120) {
        return {
            valid: false,
            normalized: normalizePaymentReference(compact),
            error: 'Reference number must not exceed 120 characters.',
        };
    }
    const normalized = normalizePaymentReference(compact);
    const methodLabel = formatPaymentMethod(method);
    if (!/^[A-Za-z0-9-]+$/.test(compact)) {
        return {
            valid: false,
            normalized,
            error: `${methodLabel} reference number may only contain letters, digits, and hyphens.`,
        };
    }
    if (!/^[A-Z0-9]{9,35}$/.test(normalized) || !/\d/.test(normalized)) {
        return {
            valid: false,
            normalized,
            error: `${methodLabel} reference or InstaPay/PESONet trace number must be 9 to 35 letters and digits with at least one digit.`,
        };
    }
    if (isFakePaymentReference(normalized)) {
        return {
            valid: false,
            normalized,
            error: `${methodLabel} reference number looks like a placeholder or repeated pattern.`,
        };
    }
    return { valid: true, normalized, error: undefined };
}
export function formatPaymentMethod(method) {
    switch (method) {
        case 'CASH':
            return 'Cash';
        case 'GCASH':
            return 'GCash';
        case 'BANK_TRANSFER':
            return 'Bank transfer';
        default:
            return method ?? '—';
    }
}
import {
    extractApiErrorMessage,
    extractFieldErrors,
    safeRoomStatus,
} from '../../../shared/utils/apiHelpers';

export { extractApiErrorMessage, extractFieldErrors, safeRoomStatus };

export function formatRoleLabel(role) {
    if (role === 'LANDLORD')
        return 'Landlord';
    if (role === 'CARETAKER')
        return 'Caretaker';
    return role ?? '';
}
export function toMoneyInput(value) {
    if (value == null || !Number.isFinite(Number(value)))
        return '0.00';
    return Number(value).toFixed(2);
}
export function parseMoney(raw) {
    const trimmed = raw.trim();
    if (trimmed === '')
        return 0;
    const num = Number(trimmed);
    if (!Number.isFinite(num))
        return null;
    return Math.round(num * 100) / 100;
}
export function parseRequiredMoney(raw) {
    const trimmed = raw.trim();
    if (trimmed === '')
        return null;
    const num = Number(trimmed);
    if (!Number.isFinite(num))
        return null;
    return Math.round(num * 100) / 100;
}
export function getPhMonthDateRange() {
    const today = getTodayPhIso();
    return {
        dateFrom: `${today.slice(0, 7)}-01`,
        dateTo: today,
    };
}
export function buildOverdueReminderText(group) {
    const roomPart = group.roomNumber ? ` (Room ${group.roomNumber})` : '';
    const months = (group.bills ?? []).map((b) => formatBillingMonth(b.billingMonth, true));
    const monthsLabel = months.length > 0 ? months.join(', ') : 'your balance';
    const billCount = group.bills?.length ?? 1;
    const days = group.oldestDaysOverdue;
    const daysText = days === 1 ? '1 day' : `${days} days`;
    return (
        `Hi ${group.tenantName}${roomPart}, friendly reminder from Rizwill Apartelle regarding your ` +
        `${billCount === 1 ? 'unpaid bill' : `${billCount} unpaid bills`} for ${monthsLabel} ` +
        `(${daysText} past due). Remaining balance is ${formatPeso(group.totalUnpaidAmount)}. ` +
        `Please settle via Cash, GCash, or Bank transfer and send your reference number once paid. Thank you!`
    );
}
