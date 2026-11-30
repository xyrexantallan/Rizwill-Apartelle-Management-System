const TOKEN_STORAGE_KEY = 'rizwill_auth_token';
const API_BASE = '/api';
const unauthorizedListeners = new Set();
export function onUnauthorized(listener) {
    unauthorizedListeners.add(listener);
    return () => {
        unauthorizedListeners.delete(listener);
    };
}
function notifyUnauthorized() {
    clearAuthToken();
    for (const listener of unauthorizedListeners) {
        listener();
    }
}
export function getAuthToken() {
    try {
        return window.localStorage.getItem(TOKEN_STORAGE_KEY);
    }
    catch {
        return null;
    }
}
export function setAuthToken(token) {
    try {
        window.localStorage.setItem(TOKEN_STORAGE_KEY, token);
    }
    catch {
        // Storage unavailable (e.g. private browsing restrictions)
    }
}
export function clearAuthToken() {
    try {
        window.localStorage.removeItem(TOKEN_STORAGE_KEY);
    }
    catch {
        // Ignore storage errors
    }
}
export class ApiError extends Error {
    status;
    code;
    fieldErrors;
    details;
    timestamp;
    constructor(payload) {
        super(payload.message || 'An unexpected error occurred.');
        this.name = 'ApiError';
        this.status = payload.status;
        this.code = payload.code || 'ERROR';
        this.fieldErrors = payload.fieldErrors ?? null;
        this.details = payload.details ?? null;
        this.timestamp = payload.timestamp;
    }
}
export function buildQueryString(params) {
    const search = new URLSearchParams();
    for (const [key, value] of Object.entries(params)) {
        if (value !== undefined && value !== null && value !== '') {
            search.set(key, String(value));
        }
    }
    const qs = search.toString();
    return qs ? `?${qs}` : '';
}
function normalizePath(path) {
    if (path.startsWith('http://') || path.startsWith('https://')) {
        return path;
    }
    if (path.startsWith('/api/')) {
        return path;
    }
    return path.startsWith('/') ? `${API_BASE}${path}` : `${API_BASE}/${path}`;
}
function stripApiPrefix(urlOrPath) {
    let pathname = urlOrPath;
    if (pathname.startsWith('http://') || pathname.startsWith('https://')) {
        try {
            pathname = new URL(pathname).pathname;
        }
        catch {
            // Keep original value if URL parsing fails
        }
    }
    return pathname.startsWith('/api/') ? pathname.slice(4) : pathname;
}
export async function apiRequest(path, options = {}) {
    const { body, skipAuth = false, skipUnauthorizedRedirect = false, headers: customHeaders, ...rest } = options;
    const headers = new Headers(customHeaders);
    if (!headers.has('Accept')) {
        headers.set('Accept', 'application/json');
    }
    let serializedBody;
    if (body !== undefined && body !== null) {
        if (body instanceof FormData || body instanceof Blob || typeof body === 'string') {
            serializedBody = body;
        }
        else {
            headers.set('Content-Type', 'application/json');
            serializedBody = JSON.stringify(body);
        }
    }
    if (!skipAuth) {
        const token = getAuthToken();
        if (token) {
            headers.set('Authorization', `Bearer ${token}`);
        }
    }
    const url = normalizePath(path);
    let response;
    try {
        response = await fetch(url, {
            ...rest,
            headers,
            body: serializedBody,
        });
    }
    catch {
        throw new ApiError({
            status: 0,
            code: 'NETWORK_ERROR',
            message: 'Unable to reach the server. Check your connection and try again.',
        });
    }
    const contentType = response.headers.get('content-type') ?? '';
    const isJson = contentType.includes('application/json');
    if (!response.ok) {
        let payload = {
            status: response.status,
            code: response.status === 401 ? 'UNAUTHORIZED' : response.status === 403 ? 'FORBIDDEN' : 'API_ERROR',
            message: response.statusText || 'Request failed.',
        };
        if (isJson) {
            try {
                const parsed = (await response.json());
                payload = {
                    status: parsed.status ?? response.status,
                    code: parsed.code ?? payload.code,
                    message: parsed.message ?? payload.message,
                    fieldErrors: parsed.fieldErrors ?? null,
                    details: parsed.details ?? null,
                    timestamp: parsed.timestamp,
                };
            }
            catch {
                // Keep fallback payload
            }
        }
        const normalizedPath = stripApiPrefix(url);
        const isPublicAuthPath = normalizedPath.startsWith('/auth/login') ||
            normalizedPath.startsWith('/auth/forgot-password') ||
            normalizedPath.startsWith('/auth/reset-password') ||
            normalizedPath.startsWith('/auth/validate-reset-token');
        if (response.status === 401 && !skipUnauthorizedRedirect && !isPublicAuthPath) {
            notifyUnauthorized();
        }
        throw new ApiError(payload);
    }
    if (response.status === 204) {
        return undefined;
    }
    if (isJson) {
        return (await response.json());
    }
    return (await response.text());
}
export function apiGet(path, options) {
    return apiRequest(path, { ...options, method: 'GET' });
}
export function apiPost(path, body, options) {
    return apiRequest(path, { ...options, method: 'POST', body });
}
export function apiPut(path, body, options) {
    return apiRequest(path, { ...options, method: 'PUT', body });
}
export function apiPatch(path, body, options) {
    return apiRequest(path, { ...options, method: 'PATCH', body });
}
export function apiDelete(path, options) {
    return apiRequest(path, { ...options, method: 'DELETE' });
}
export function createIdempotencyKey() {
    if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
        return crypto.randomUUID();
    }
    return `idem-${Date.now()}-${Math.random().toString(36).slice(2, 11)}`;
}
function parseFilenameFromDisposition(header, fallback) {
    if (!header)
        return fallback;
    const utf8Match = /filename\*=UTF-8''([^;\n]+)/i.exec(header);
    if (utf8Match && utf8Match[1]) {
        try {
            return decodeURIComponent(utf8Match[1].trim());
        }
        catch {
            // Fall through to plain filename match
        }
    }
    const plainMatch = /filename="?([^";\n]+)"?/i.exec(header);
    return plainMatch && plainMatch[1] ? plainMatch[1].trim() : fallback;
}
export async function apiDownloadCsv(path, fallbackFilename = 'export.csv') {
    const headers = new Headers({ Accept: 'text/csv, */*' });
    const token = getAuthToken();
    if (token) {
        headers.set('Authorization', `Bearer ${token}`);
    }
    const url = normalizePath(path);
    let response;
    try {
        response = await fetch(url, { method: 'GET', headers });
    }
    catch {
        throw new ApiError({
            status: 0,
            code: 'NETWORK_ERROR',
            message: 'Unable to reach the server. Check your connection and try again.',
        });
    }
    if (!response.ok) {
        let payload = {
            status: response.status,
            code: response.status === 401 ? 'UNAUTHORIZED' : response.status === 403 ? 'FORBIDDEN' : 'EXPORT_ERROR',
            message: response.statusText || 'Unable to export CSV.',
        };
        const contentType = response.headers.get('content-type') ?? '';
        if (contentType.includes('application/json')) {
            try {
                const parsed = await response.json();
                payload = {
                    status: parsed.status ?? response.status,
                    code: parsed.code ?? payload.code,
                    message: parsed.message ?? payload.message,
                    fieldErrors: parsed.fieldErrors ?? null,
                    details: parsed.details ?? null,
                    timestamp: parsed.timestamp,
                };
            }
            catch {
                // Keep fallback payload
            }
        }
        if (response.status === 401) {
            notifyUnauthorized();
        }
        throw new ApiError(payload);
    }
    const blob = await response.blob();
    const filename = parseFilenameFromDisposition(response.headers.get('content-disposition'), fallbackFilename);
    const objectUrl = window.URL.createObjectURL(blob);
    try {
        const anchor = document.createElement('a');
        anchor.href = objectUrl;
        anchor.download = filename;
        document.body.appendChild(anchor);
        anchor.click();
        anchor.remove();
    }
    finally {
        window.setTimeout(() => {
            window.URL.revokeObjectURL(objectUrl);
        }, 1000);
    }
    return filename;
}
