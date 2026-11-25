export const PH_TIMEZONE = 'Asia/Manila';
function toValidDate(value) {
    if (value == null || value === '')
        return null;
    if (value instanceof Date) {
        return Number.isNaN(value.getTime()) ? null : value;
    }
    // Treat pure ISO date YYYY-MM-DD as local Manila date without UTC drift
    if (typeof value === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(value)) {
        const [y, m, d] = value.split('-').map(Number);
        return new Date(Date.UTC(y, m - 1, d, 4, 0, 0));
    }
    // Treat timezone-naive LocalDateTime from backend as Asia/Manila (+08:00)
    if (typeof value === 'string' &&
        /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}/.test(value) &&
        !/[zZ]|[+-]\d{2}:?\d{2}$/.test(value)) {
        const date = new Date(`${value}+08:00`);
        return Number.isNaN(date.getTime()) ? null : date;
    }
    const date = new Date(value);
    return Number.isNaN(date.getTime()) ? null : date;
}
export function formatElapsedMinutes(minutes) {
    if (minutes == null || !Number.isFinite(minutes) || minutes < 0)
        return 'Just arrived';
    if (minutes < 1)
        return 'Just arrived';
    const hrs = Math.floor(minutes / 60);
    const mins = Math.round(minutes % 60);
    if (hrs === 0)
        return `${mins}m inside`;
    if (mins === 0)
        return `${hrs}h inside`;
    return `${hrs}h ${mins}m inside`;
}
const phDateFormatter = new Intl.DateTimeFormat('en-PH', {
    timeZone: PH_TIMEZONE,
    month: 'short',
    day: 'numeric',
    year: 'numeric',
});
const phDateLongFormatter = new Intl.DateTimeFormat('en-PH', {
    timeZone: PH_TIMEZONE,
    weekday: 'long',
    month: 'long',
    day: 'numeric',
    year: 'numeric',
});
const phDateTimeFormatter = new Intl.DateTimeFormat('en-PH', {
    timeZone: PH_TIMEZONE,
    month: 'short',
    day: 'numeric',
    year: 'numeric',
    hour: 'numeric',
    minute: '2-digit',
    hour12: true,
});
const phTimeFormatter = new Intl.DateTimeFormat('en-PH', {
    timeZone: PH_TIMEZONE,
    hour: 'numeric',
    minute: '2-digit',
    hour12: true,
});
const phMonthFormatter = new Intl.DateTimeFormat('en-PH', {
    timeZone: PH_TIMEZONE,
    month: 'long',
    year: 'numeric',
});
const phMonthShortFormatter = new Intl.DateTimeFormat('en-PH', {
    timeZone: PH_TIMEZONE,
    month: 'short',
    year: 'numeric',
});
const pesoNumberFormatter = new Intl.NumberFormat('en-PH', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
});
export function formatPhDate(value, fallback = '—') {
    const date = toValidDate(value);
    return date ? phDateFormatter.format(date) : fallback;
}
export function formatPhDateLong(value, fallback = '—') {
    const date = toValidDate(value);
    return date ? phDateLongFormatter.format(date) : fallback;
}
export function formatPhDateTime(value, fallback = '—') {
    const date = toValidDate(value);
    return date ? phDateTimeFormatter.format(date) : fallback;
}
export function formatPhTime(value, fallback = '—') {
    const date = toValidDate(value);
    return date ? phTimeFormatter.format(date) : fallback;
}
export function getTodayPhDisplay(now = new Date()) {
    return phDateLongFormatter.format(now);
}
export function getTodayPhIso(now = new Date()) {
    const parts = new Intl.DateTimeFormat('en-CA', {
        timeZone: PH_TIMEZONE,
        year: 'numeric',
        month: '2-digit',
        day: '2-digit',
    }).formatToParts(now);
    const year = parts.find((p) => p.type === 'year')?.value ?? '2026';
    const month = parts.find((p) => p.type === 'month')?.value ?? '01';
    const day = parts.find((p) => p.type === 'day')?.value ?? '01';
    return `${year}-${month}-${day}`;
}
export function getCurrentPhYearMonth(now = new Date()) {
    return getTodayPhIso(now).slice(0, 7);
}
export function formatPhYearMonth(yearMonth, short = false) {
    if (!yearMonth)
        return '—';
    const trimmed = String(yearMonth).trim();
    const match = /^(\d{4})-(\d{2})$/.exec(trimmed);
    if (!match)
        return yearMonth;
    const year = Number(match[1]);
    const month = Number(match[2]);
    if (month < 1 || month > 12)
        return yearMonth;
    const date = new Date(Date.UTC(year, month - 1, 15, 4, 0, 0));
    if (Number.isNaN(date.getTime()))
        return yearMonth;
    return short ? phMonthShortFormatter.format(date) : phMonthFormatter.format(date);
}
export function getDatePlusYearsPhIso(years, now = new Date()) {
    const todayIso = getTodayPhIso(now);
    const [y, m, d] = todayIso.split('-').map(Number);
    const targetYear = y + years;
    const maxDay = new Date(Date.UTC(targetYear, m, 0)).getUTCDate();
    const clampedDay = Math.min(d, maxDay);
    return `${targetYear}-${String(m).padStart(2, '0')}-${String(clampedDay).padStart(2, '0')}`;
}
export function formatPesoNumber(amount) {
    const numeric = typeof amount === 'string' ? Number(amount) : amount;
    if (numeric == null || !Number.isFinite(numeric)) {
        return '0.00';
    }
    return pesoNumberFormatter.format(Math.abs(numeric));
}
export function formatPeso(amount) {
    const numeric = typeof amount === 'string' ? Number(amount) : amount;
    if (numeric == null || !Number.isFinite(numeric)) {
        return '₱0.00';
    }
    const prefix = numeric < 0 ? '-₱' : '₱';
    return `${prefix}${pesoNumberFormatter.format(Math.abs(numeric))}`;
}
/**
 * Normalizes Philippine mobile numbers (`09...`, `+639...`, `639...`,
 * with spaces, dashes, or parentheses) into `09XXXXXXXXX`.
 */
export function normalizePhPhone(raw) {
    const cleaned = raw.trim().replace(/[\s\-().]/g, '');
    if (cleaned.startsWith('+639') && cleaned.length === 13) {
        return `0${cleaned.slice(3)}`;
    }
    if (cleaned.startsWith('639') && cleaned.length === 12) {
        return `0${cleaned.slice(2)}`;
    }
    if (cleaned.startsWith('+6309') && cleaned.length === 14) {
        return cleaned.slice(3);
    }
    return cleaned;
}
/**
 * Detects obviously fake Philippine mobile numbers (matching backend PhoneNormalizer):
 * - All identical digits after 09 (e.g., 09111111111)
 * - 7+ consecutive identical digits anywhere in tail (e.g., 09170000000)
 * - Repeated 2-digit or 3-digit patterns after 09 (e.g., 09121212121, 09123123123)
 * - Ascending or descending 6+ digit runs (e.g., 09123456789, 09987654321)
 */
export function isFakePhPhone(normalized) {
    if (!/^09\d{9}$/.test(normalized))
        return false;
    const tail = normalized.slice(2); // 9 digits after "09"
    // All identical digits after 09
    if (/^(\d)\1{8}$/.test(tail)) {
        return true;
    }
    // 7+ consecutive identical digits anywhere in tail
    let sameRun = 1;
    for (let i = 1; i < tail.length; i++) {
        if (tail[i] === tail[i - 1]) {
            sameRun += 1;
            if (sameRun >= 7)
                return true;
        }
        else {
            sameRun = 1;
        }
    }
    // Repeated 2-digit or 3-digit pattern across tail
    for (const period of [2, 3]) {
        let matches = true;
        for (let i = period; i < tail.length; i++) {
            if (tail[i] !== tail[i % period]) {
                matches = false;
                break;
            }
        }
        if (matches)
            return true;
    }
    // Ascending or descending run of 6+ consecutive digits anywhere in the 11-digit number
    let ascRun = 1;
    let descRun = 1;
    for (let i = 1; i < normalized.length; i++) {
        const prev = normalized.charCodeAt(i - 1);
        const curr = normalized.charCodeAt(i);
        if (curr === prev + 1) {
            ascRun += 1;
            descRun = 1;
        }
        else if (curr === prev - 1) {
            descRun += 1;
            ascRun = 1;
        }
        else {
            ascRun = 1;
            descRun = 1;
        }
        if (ascRun >= 6 || descRun >= 6) {
            return true;
        }
    }
    return false;
}
export const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
export function validateEmail(raw, label = 'Email address') {
    const trimmed = (raw ?? '').trim();
    if (!trimmed) {
        return { valid: false, normalized: '', error: `${label} is required.` };
    }
    if (!EMAIL_PATTERN.test(trimmed)) {
        return { valid: false, normalized: trimmed, error: 'Enter a valid email address.' };
    }
    return { valid: true, normalized: trimmed, error: undefined };
}
const PERSON_NAME_SUFFIXES = new Set(['jr', 'sr', 'ii', 'iii', 'iv', 'v']);
export function validatePersonName(raw, { requireTwoParts = false, minLength = 1, label = 'Full name' } = {}) {
    const trimmed = (raw ?? '').trim().replace(/\s+/g, ' ');
    if (!trimmed) {
        return { valid: false, error: `${label} is required.` };
    }
    if (minLength > 1 && trimmed.length < minLength) {
        return { valid: false, error: `${label} must be at least ${minLength} characters.` };
    }
    if (trimmed.length > 150) {
        return { valid: false, error: `${label} must not exceed 150 characters.` };
    }
    if (!/^[\p{L}\s'’.,-]+$/u.test(trimmed) || !/\p{L}/u.test(trimmed)) {
        return {
            valid: false,
            error: `${label} may only contain letters, spaces, hyphens, apostrophes, periods, and commas.`,
        };
    }
    if (requireTwoParts) {
        const stripped = trimmed
            .normalize('NFD')
            .replace(/[\u0300-\u036f]/g, '')
            .toLowerCase()
            .replace(/[^a-z0-9\s]/g, ' ')
            .trim()
            .split(/\s+/)
            .filter((part) => part && !PERSON_NAME_SUFFIXES.has(part));
        if (stripped.length < 2) {
            return {
                valid: false,
                error: `${label} must include both first and last name.`,
            };
        }
    }
    return { valid: true, normalized: trimmed };
}
export function validatePhPhone(input, required = true) {
    const trimmed = input.trim();
    if (!trimmed) {
        return required
            ? { valid: false, normalized: '', error: 'Mobile number is required.' }
            : { valid: true, normalized: '' };
    }
    const normalized = normalizePhPhone(trimmed);
    if (!/^09\d{9}$/.test(normalized)) {
        return {
            valid: false,
            normalized,
            error: 'Enter a valid Philippine mobile number (09XXXXXXXXX or +639XXXXXXXXX).',
        };
    }
    if (isFakePhPhone(normalized)) {
        return {
            valid: false,
            normalized,
            error: 'Please enter a real mobile number (placeholder or sequential numbers are not allowed).',
        };
    }
    return { valid: true, normalized };
}
export function maskPhPhone(phone) {
    if (!phone)
        return '—';
    const normalized = normalizePhPhone(phone);
    if (!/^09\d{9}$/.test(normalized)) {
        return phone;
    }
    return `${normalized.slice(0, 4)} ••• ${normalized.slice(7)}`;
}
export function formatPhPhoneDisplay(phone) {
    if (!phone)
        return '—';
    const normalized = normalizePhPhone(phone);
    if (!/^09\d{9}$/.test(normalized)) {
        return phone;
    }
    return `${normalized.slice(0, 4)} ${normalized.slice(4, 7)} ${normalized.slice(7)}`;
}
export function validatePasswordStrength(password) {
    const withinMaxBytes = new TextEncoder().encode(password).length <= 72;
    const checks = {
        minLength: password.length >= 8,
        hasUpper: /[A-Z]/.test(password),
        hasLower: /[a-z]/.test(password),
        hasDigit: /\d/.test(password),
        hasSpecial: /[^A-Za-z0-9\s]/.test(password),
    };
    const meetsRules = checks.minLength &&
        checks.hasUpper &&
        checks.hasLower &&
        checks.hasDigit &&
        checks.hasSpecial;
    const valid = meetsRules && withinMaxBytes;
    let error;
    if (!withinMaxBytes) {
        error = 'Password must not exceed 72 characters.';
    }
    else if (!meetsRules) {
        error = 'Password must be at least 8 characters and include uppercase, lowercase, a number, and a special character.';
    }
    return {
        valid,
        checks,
        error,
    };
}
