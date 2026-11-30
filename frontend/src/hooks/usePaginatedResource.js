import { useCallback, useEffect, useState } from 'react';
import { apiGet, buildQueryString } from '../api/client';
import { extractApiErrorMessage } from '../utils/apiHelpers';

export function usePaginatedResource(path, params, errorFallback = 'Unable to load records.') {
    const [refreshTick, setRefreshTick] = useState(0);
    const queryString = buildQueryString(params);
    const requestKey = `${path}${queryString}|${refreshTick}`;

    const [state, setState] = useState({
        settledKey: null,
        data: null,
        error: null,
    });

    useEffect(() => {
        let cancelled = false;
        apiGet(`${path}${queryString}`)
            .then((res) => {
                if (!cancelled) {
                    setState({
                        settledKey: requestKey,
                        data: res,
                        error: null,
                    });
                }
            })
            .catch((err) => {
                if (!cancelled) {
                    setState((prev) => ({
                        settledKey: requestKey,
                        data: prev.data,
                        error: extractApiErrorMessage(err, errorFallback),
                    }));
                }
            });
        return () => {
            cancelled = true;
        };
    }, [path, queryString, errorFallback, requestKey]);

    const reload = useCallback(() => {
        setRefreshTick((t) => t + 1);
    }, []);

    const loading = state.settledKey !== requestKey;
    const error = loading ? null : state.error;

    return { data: state.data, loading, error, refreshTick, reload };
}
