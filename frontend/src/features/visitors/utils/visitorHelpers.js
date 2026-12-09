export const CATEGORY_LABELS = {
    THEFT: 'Theft',
    HARASSMENT: 'Harassment',
    UNPAID_DEBT: 'Unpaid debt',
    DISTURBANCE: 'Disturbance',
    OTHER: 'Other',
};

export function toDatetimeLocalValue(iso) {
    if (!iso) return '';
    return iso.slice(0, 16);
}

export function normalizeDatetimeLocalForApi(value) {
    const trimmed = (value ?? '').trim();
    if (!trimmed) return null;
    if (trimmed.length === 16) return `${trimmed}:00`;
    return trimmed.slice(0, 19);
}

export function getNowPhDatetimeLocal() {
    const parts = new Intl.DateTimeFormat('en-CA', {
        timeZone: 'Asia/Manila',
        year: 'numeric',
        month: '2-digit',
        day: '2-digit',
        hour: '2-digit',
        minute: '2-digit',
        hour12: false,
    }).formatToParts(new Date());
    const find = (type, fb) => parts.find((p) => p.type === type)?.value ?? fb;
    const hour = find('hour', '00') === '24' ? '00' : find('hour', '00');
    return `${find('year', '2026')}-${find('month', '01')}-${find('day', '01')}T${hour}:${find('minute', '00')}`;
}
