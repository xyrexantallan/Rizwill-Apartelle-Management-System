import { ApiError } from '../api/client';

export function safeRoomStatus(status, fallback = 'OCCUPIED') {
    if (status === 'AVAILABLE' || status === 'OCCUPIED' || status === 'UNAVAILABLE') {
        return status;
    }
    return fallback;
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
