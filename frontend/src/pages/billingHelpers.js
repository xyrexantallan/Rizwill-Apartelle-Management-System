import { ApiError } from '../api/client';
import { formatPeso, formatPhYearMonth, getCurrentPhYearMonth, getTodayPhIso } from '../utils/format';
export { getCurrentPhYearMonth };
export function formatBillingMonth(billingMonth, short = false) {
    return formatPhYearMonth(billingMonth, short);
}
export function getDefaultDueDateForMonth(billingMonth) {
    const match = /^(\d{4})-(\d{2})$/.exec(billingMonth.trim());
    if (!match)
        return getTodayPhIso();
    const year = Number(match[1]);
    const month = Number(match[2]);
    // Default to the 5th of the billing month, or today if the 5th is already in the past for the current month
    const fifth = `${match[1]}-${match[2]}-05`;
    const today = getTodayPhIso();
    if (billingMonth === today.slice(0, 7) && today > fifth) {
        // Use end of month so newly created mid-month bills are not immediately overdue
        const lastDay = new Date(Date.UTC(year, month, 0)).getUTCDate();
        return `${match[1]}-${match[2]}-${String(lastDay).padStart(2, '0')}`;
    }
    return fifth;
}
export function getMaxDueDateForMonth(billingMonth) {
    const match = /^(\d{4})-(0[1-9]|1[0-2])$/.exec((billingMonth ?? '').trim());
    if (!match)
        return null;
    const year = Number(match[1]);
    const month = Number(match[2]);
    // End of (billingMonth + 3 months), handling year rollover via Date.UTC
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
    // All identical characters (e.g., 000000000)
    if (/^(.)\1+$/.test(normalized))
        return true;
    // 6+ consecutive identical characters anywhere (e.g., BPI000000)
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
    // Repeated 2-char or 3-char pattern across entire string (e.g., 1212121212, AB1AB1AB1)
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
    // 6+ strictly ascending or descending sequential digits/letters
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
    const trimmed = (raw ?? '').trim();
    if (!trimmed) {
        return {
            valid: false,
            normalized: '',
            error: `Reference number is required for ${formatPaymentMethod(method)}.`,
        };
    }
    if (trimmed.length > 120) {
        return {
            valid: false,
            normalized: normalizePaymentReference(trimmed),
            error: 'Reference number must not exceed 120 characters.',
        };
    }
    const normalized = normalizePaymentReference(trimmed);
    if (method === 'GCASH') {
        if (!/^[0-9\s-]+$/.test(trimmed)) {
            return {
                valid: false,
                normalized,
                error: 'GCash reference number must contain digits only (9 to 13 digits, e.g., 1028 4931 0742 5).',
            };
        }
        if (!/^\d{9,13}$/.test(normalized)) {
            return {
                valid: false,
                normalized,
                error: 'GCash reference number must be 9 to 13 digits.',
            };
        }
        if (isFakePaymentReference(normalized)) {
            return {
                valid: false,
                normalized,
                error: 'GCash reference number looks like a placeholder or sequential number.',
            };
        }
        return { valid: true, normalized, error: undefined };
    }
    // BANK_TRANSFER
    if (!/^[A-Za-z0-9\s-]+$/.test(trimmed)) {
        return {
            valid: false,
            normalized,
            error: 'Bank transfer reference number may only contain letters, digits, spaces, and hyphens.',
        };
    }
    if (!/^[A-Z0-9]{6,30}$/.test(normalized) || !/\d/.test(normalized)) {
        return {
            valid: false,
            normalized,
            error: 'Bank transfer reference number must be 6 to 30 letters and digits and include at least one digit.',
        };
    }
    if (isFakePaymentReference(normalized)) {
        return {
            valid: false,
            normalized,
            error: 'Bank transfer reference number looks like a placeholder or repeated pattern.',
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
export function safeRoomStatus(status) {
    if (status === 'AVAILABLE' || status === 'OCCUPIED' || status === 'UNAVAILABLE') {
        return status;
    }
    return 'OCCUPIED';
}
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
export function extractApiErrorMessage(err, fallback) {
    if (err instanceof ApiError) {
        return err.message || fallback;
    }
    if (err instanceof Error && err.message) {
        return err.message;
    }
    return fallback;
}
export function extractFieldErrors(err) {
    if (err instanceof ApiError && err.fieldErrors) {
        return err.fieldErrors;
    }
    return {};
}
export function hasUtilityBreakdown(record) {
    if (!record)
        return false;
    return record.electricityAmount != null || record.waterAmount != null;
}
export function formatMeterReadingLine(prev, curr, rate, consumption, unit) {
    if (prev == null || curr == null || rate == null)
        return null;
    const p = Number(prev);
    const c = Number(curr);
    const r = Number(rate);
    const used = consumption != null ? Number(consumption) : Math.round((c - p) * 100) / 100;
    if (!Number.isFinite(p) || !Number.isFinite(c) || !Number.isFinite(r))
        return null;
    return `${p.toFixed(2)} → ${c.toFixed(2)} ${unit} (${used.toFixed(2)} ${unit} × ${formatPeso(r)})`;
}
export function computeMeterAmount(prevStr, currStr, rateStr) {
    const pTrim = (prevStr ?? '').trim();
    const cTrim = (currStr ?? '').trim();
    const rTrim = (rateStr ?? '').trim();
    if (!pTrim && !cTrim && !rTrim) {
        return { filled: false, valid: true, consumption: 0, amount: 0, error: undefined };
    }
    if (!pTrim || !cTrim || !rTrim) {
        return {
            filled: true,
            valid: false,
            consumption: null,
            amount: null,
            error: 'Enter previous reading, current reading, and rate.',
        };
    }
    const prev = Number(pTrim);
    const curr = Number(cTrim);
    const rate = Number(rTrim);
    if (!Number.isFinite(prev) || prev < 0 || !Number.isFinite(curr) || curr < 0 || !Number.isFinite(rate) || rate < 0) {
        return {
            filled: true,
            valid: false,
            consumption: null,
            amount: null,
            error: 'Meter readings and rate must be 0 or higher.',
        };
    }
    if (curr < prev) {
        return {
            filled: true,
            valid: false,
            consumption: null,
            amount: null,
            error: 'Current reading cannot be lower than previous reading.',
        };
    }
    const consumption = Math.round((curr - prev) * 100) / 100;
    const amount = Math.round(consumption * rate * 100) / 100;
    return { filled: true, valid: true, consumption, amount, error: undefined };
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
