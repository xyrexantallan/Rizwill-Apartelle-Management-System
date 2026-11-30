import { useEffect, useId, useRef, useState } from 'react';
import { Calendar, Droplets, RotateCcw, Save, ShieldAlert, Wrench, Zap } from 'lucide-react';
import { apiGet, apiPut, ApiError } from '../api/client';
import { AlertBanner, AppShell, FormField, LoadingState } from '../components';
import { formatPeso, formatPhDateTime } from '../utils/format';

const SETTING_KEYS = [
    'default_electricity_rate',
    'default_water_rate',
    'default_bill_due_day',
    'repair_auto_approve_limit',
    'repair_caretaker_overrun_percent',
];

const INITIAL_FORM = {
    default_electricity_rate: '12.50',
    default_water_rate: '50.00',
    default_bill_due_day: '5',
    repair_auto_approve_limit: '500.00',
    repair_caretaker_overrun_percent: '20.00',
};

function validateSettingsForm(form) {
    const errors = {};

    const elecStr = form.default_electricity_rate.trim();
    const elec = Number(elecStr);
    if (!elecStr || !Number.isFinite(elec) || elec <= 0 || elec > 500) {
        errors.default_electricity_rate = 'Enter a rate between ₱0.01 and ₱500.00.';
    }

    const waterStr = form.default_water_rate.trim();
    const water = Number(waterStr);
    if (!waterStr || !Number.isFinite(water) || water <= 0 || water > 500) {
        errors.default_water_rate = 'Enter a rate between ₱0.01 and ₱500.00.';
    }

    const dueStr = form.default_bill_due_day.trim();
    const due = Number(dueStr);
    if (!dueStr || !Number.isInteger(due) || due < 1 || due > 28) {
        errors.default_bill_due_day = 'Enter a whole day between 1 and 28.';
    }

    const limitStr = form.repair_auto_approve_limit.trim();
    const limit = Number(limitStr);
    if (!limitStr || !Number.isFinite(limit) || limit < 0 || limit > 1000000) {
        errors.repair_auto_approve_limit = 'Enter an amount between ₱0.00 and ₱1,000,000.00.';
    }

    const overrunStr = form.repair_caretaker_overrun_percent.trim();
    const overrun = Number(overrunStr);
    if (!overrunStr || !Number.isFinite(overrun) || overrun < 0 || overrun > 200) {
        errors.repair_caretaker_overrun_percent = 'Enter a percentage between 0 and 200.';
    }

    return errors;
}

export function SettingsPage() {
    const [records, setRecords] = useState({});
    const [form, setForm] = useState(INITIAL_FORM);
    const [savedForm, setSavedForm] = useState(INITIAL_FORM);
    const [fieldErrors, setFieldErrors] = useState({});
    const [loading, setLoading] = useState(true);
    const [loadError, setLoadError] = useState(null);
    const [saving, setSaving] = useState(false);
    const savingRef = useRef(false);
    const [banner, setBanner] = useState(null);
    const [refreshTick, setRefreshTick] = useState(0);

    const elecId = useId();
    const waterId = useId();
    const dueDayId = useId();
    const autoApproveId = useId();
    const overrunId = useId();

    useEffect(() => {
        let cancelled = false;
        apiGet('/settings')
            .then((list) => {
                if (cancelled) return;
                const map = {};
                const nextValues = { ...INITIAL_FORM };
                for (const item of Array.isArray(list) ? list : []) {
                    map[item.settingKey] = item;
                    if (Object.hasOwn(nextValues, item.settingKey) && item.settingValue != null) {
                        nextValues[item.settingKey] = String(item.settingValue);
                    }
                }
                setRecords(map);
                setForm(nextValues);
                setSavedForm(nextValues);
                setFieldErrors({});
                setLoadError(null);
            })
            .catch((err) => {
                if (cancelled) return;
                setLoadError(
                    err instanceof ApiError
                        ? err.message
                        : 'Unable to load system settings right now.'
                );
            })
            .finally(() => {
                if (!cancelled) setLoading(false);
            });
        return () => {
            cancelled = true;
        };
    }, [refreshTick]);

    const reload = () => {
        setLoading(true);
        setLoadError(null);
        setRefreshTick((t) => t + 1);
    };

    const hasChanges = SETTING_KEYS.some(
        (key) => form[key].trim() !== savedForm[key].trim()
    );

    const updateField = (key, value) => {
        const next = { ...form, [key]: value };
        setForm(next);
        const checked = validateSettingsForm(next);
        setFieldErrors((prev) => ({
            ...prev,
            [key]: value.trim() ? checked[key] : undefined,
        }));
    };

    const handleReset = () => {
        setForm(savedForm);
        setFieldErrors({});
        setBanner(null);
    };

    const handleSubmit = async (e) => {
        e.preventDefault();
        if (savingRef.current) return;
        setBanner(null);
        const errors = validateSettingsForm(form);
        setFieldErrors(errors);
        if (Object.keys(errors).length > 0) {
            return;
        }

        const keysToSave = SETTING_KEYS.filter(
            (key) => form[key].trim() !== savedForm[key].trim()
        );
        if (keysToSave.length === 0) {
            setBanner({ variant: 'info', message: 'No changes to save.' });
            return;
        }

        savingRef.current = true;
        setSaving(true);
        try {
            const settled = await Promise.allSettled(
                keysToSave.map((key) =>
                    apiPut(`/settings/${key}`, {
                        settingValue: form[key].trim(),
                    })
                )
            );
            const nextRecords = { ...records };
            const nextSaved = { ...savedForm };
            const nextForm = { ...form };
            let succeededCount = 0;
            const failures = [];
            settled.forEach((outcome, idx) => {
                const key = keysToSave[idx];
                if (outcome.status === 'fulfilled') {
                    const updated = outcome.value;
                    nextRecords[updated.settingKey] = updated;
                    nextSaved[updated.settingKey] = String(updated.settingValue);
                    nextForm[updated.settingKey] = String(updated.settingValue);
                    succeededCount += 1;
                } else {
                    const reason = outcome.reason;
                    failures.push(
                        reason instanceof ApiError
                            ? reason.message
                            : `Unable to update ${key}.`
                    );
                }
            });
            if (succeededCount > 0) {
                setRecords(nextRecords);
                setSavedForm(nextSaved);
                setForm(nextForm);
            }
            if (failures.length === 0) {
                setBanner({
                    variant: 'success',
                    title: 'Settings saved',
                    message: `Updated ${succeededCount} system ${succeededCount === 1 ? 'setting' : 'settings'}.`,
                });
            } else if (succeededCount > 0) {
                setBanner({
                    variant: 'warning',
                    title: 'Settings partially saved',
                    message: `Saved ${succeededCount} ${succeededCount === 1 ? 'setting' : 'settings'}, but ${failures.length} failed: ${failures[0]}`,
                });
            } else {
                setBanner({
                    variant: 'error',
                    title: 'Could not save settings',
                    message: failures[0] ?? 'Unable to save system settings right now.',
                });
            }
        } finally {
            savingRef.current = false;
            setSaving(false);
        }
    };

    const lastUpdatedAt = Object.values(records).reduce((latest, rec) => {
        if (!rec?.updatedAt) return latest;
        if (!latest) return rec.updatedAt;
        return new Date(rec.updatedAt).getTime() > new Date(latest).getTime()
            ? rec.updatedAt
            : latest;
    }, null);

    return (
        <AppShell
            title="System settings"
            subtitle="Configure billing rates, default due day, and repair thresholds"
        >
            {banner && (
                <AlertBanner
                    variant={banner.variant}
                    title={banner.title}
                    message={banner.message}
                    onDismiss={() => setBanner(null)}
                />
            )}

            {loadError && (
                <AlertBanner
                    variant="error"
                    title="Could not load settings"
                    message={loadError}
                    primaryAction={{ label: 'Retry', onClick: reload }}
                />
            )}

            {loading ? (
                <LoadingState label="Loading system settings" />
            ) : loadError ? null : (
                <form onSubmit={handleSubmit} noValidate>
                    <div className="settings-grid">
                        {/* Card 1: Billing & Utility Rates */}
                        <section className="ledger-panel" aria-labelledby="settings-billing-heading">
                            <div
                                style={{
                                    display: 'flex',
                                    alignItems: 'center',
                                    gap: 'var(--space-2)',
                                    marginBlockEnd: 'var(--space-3)',
                                    paddingBlockEnd: 'var(--space-2)',
                                    borderBlockEnd: '1px solid var(--color-ruled-line)',
                                }}
                            >
                                <Zap size={18} aria-hidden="true" />
                                <div>
                                    <h2
                                        id="settings-billing-heading"
                                        style={{ fontSize: 'var(--text-md)', margin: 0 }}
                                    >
                                        Billing &amp; Utility Rates
                                    </h2>
                                    <p className="text-xs text-muted" style={{ margin: 0 }}>
                                        Pre-filled when creating bills or reading submeters
                                    </p>
                                </div>
                            </div>

                            <div className="form-grid">
                                <FormField
                                    id={elecId}
                                    label="Electricity rate (₱/kWh)"
                                    hint="Up to 4 decimals"
                                    required
                                    error={fieldErrors.default_electricity_rate}
                                >
                                    {(fieldProps) => (
                                        <input
                                            {...fieldProps}
                                            type="number"
                                            inputMode="decimal"
                                            step="0.0001"
                                            min="0.01"
                                            max="500"
                                            className="form-input tabular-nums"
                                            value={form.default_electricity_rate}
                                            onChange={(e) =>
                                                updateField(
                                                    'default_electricity_rate',
                                                    e.target.value
                                                )
                                            }
                                            placeholder="12.50"
                                            disabled={saving}
                                            required
                                        />
                                    )}
                                </FormField>

                                <FormField
                                    id={waterId}
                                    label="Water rate (₱/m³)"
                                    hint="Up to 4 decimals"
                                    required
                                    error={fieldErrors.default_water_rate}
                                >
                                    {(fieldProps) => (
                                        <input
                                            {...fieldProps}
                                            type="number"
                                            inputMode="decimal"
                                            step="0.0001"
                                            min="0.01"
                                            max="500"
                                            className="form-input tabular-nums"
                                            value={form.default_water_rate}
                                            onChange={(e) =>
                                                updateField('default_water_rate', e.target.value)
                                            }
                                            placeholder="50.00"
                                            disabled={saving}
                                            required
                                        />
                                    )}
                                </FormField>
                            </div>

                            <div style={{ marginBlockStart: 'var(--space-3)' }}>
                                <FormField
                                    id={dueDayId}
                                    label="Default bill due day (day of month)"
                                    hint="Day 1–28 of the billing month"
                                    required
                                    error={fieldErrors.default_bill_due_day}
                                >
                                    {(fieldProps) => (
                                        <input
                                            {...fieldProps}
                                            type="number"
                                            inputMode="numeric"
                                            step="1"
                                            min="1"
                                            max="28"
                                            className="form-input tabular-nums"
                                            value={form.default_bill_due_day}
                                            onChange={(e) =>
                                                updateField('default_bill_due_day', e.target.value)
                                            }
                                            placeholder="5"
                                            disabled={saving}
                                            required
                                        />
                                    )}
                                </FormField>
                            </div>

                            <div
                                className="text-xs text-muted tabular-nums"
                                style={{
                                    display: 'flex',
                                    flexWrap: 'wrap',
                                    gap: 'var(--space-3)',
                                    marginBlockStart: 'var(--space-3)',
                                    paddingBlockStart: 'var(--space-2)',
                                    borderBlockStart: '1px dashed var(--color-ruled-line)',
                                }}
                            >
                                <span style={{ display: 'inline-flex', alignItems: 'center', gap: '4px' }}>
                                    <Droplets size={13} aria-hidden="true" />
                                    Water: {formatPeso(Number(savedForm.default_water_rate) || 0)}/m³
                                </span>
                                <span style={{ display: 'inline-flex', alignItems: 'center', gap: '4px' }}>
                                    <Calendar size={13} aria-hidden="true" />
                                    Due on day {savedForm.default_bill_due_day}
                                </span>
                            </div>
                        </section>

                        {/* Card 2: Repairs & Approval Thresholds */}
                        <section className="ledger-panel" aria-labelledby="settings-repairs-heading">
                            <div
                                style={{
                                    display: 'flex',
                                    alignItems: 'center',
                                    gap: 'var(--space-2)',
                                    marginBlockEnd: 'var(--space-3)',
                                    paddingBlockEnd: 'var(--space-2)',
                                    borderBlockEnd: '1px solid var(--color-ruled-line)',
                                }}
                            >
                                <Wrench size={18} aria-hidden="true" />
                                <div>
                                    <h2
                                        id="settings-repairs-heading"
                                        style={{ fontSize: 'var(--text-md)', margin: 0 }}
                                    >
                                        Repairs &amp; Approvals
                                    </h2>
                                    <p className="text-xs text-muted" style={{ margin: 0 }}>
                                        Control automatic repair approvals and completion limits
                                    </p>
                                </div>
                            </div>

                            <FormField
                                id={autoApproveId}
                                label="Repair auto-approve limit (₱)"
                                hint="0.00 = require Landlord approval for all"
                                required
                                error={fieldErrors.repair_auto_approve_limit}
                            >
                                {(fieldProps) => (
                                    <input
                                        {...fieldProps}
                                        type="number"
                                        inputMode="decimal"
                                        step="0.01"
                                        min="0"
                                        max="1000000"
                                        className="form-input tabular-nums"
                                        value={form.repair_auto_approve_limit}
                                        onChange={(e) =>
                                            updateField('repair_auto_approve_limit', e.target.value)
                                        }
                                        placeholder="500.00"
                                        disabled={saving}
                                        required
                                    />
                                )}
                            </FormField>

                            <FormField
                                id={overrunId}
                                label="Caretaker cost overrun tolerance (%)"
                                hint="Max % above estimate a Caretaker can complete"
                                required
                                error={fieldErrors.repair_caretaker_overrun_percent}
                            >
                                {(fieldProps) => (
                                    <input
                                        {...fieldProps}
                                        type="number"
                                        inputMode="decimal"
                                        step="0.01"
                                        min="0"
                                        max="200"
                                        className="form-input tabular-nums"
                                        value={form.repair_caretaker_overrun_percent}
                                        onChange={(e) =>
                                            updateField(
                                                'repair_caretaker_overrun_percent',
                                                e.target.value
                                            )
                                        }
                                        placeholder="20"
                                        disabled={saving}
                                        required
                                    />
                                )}
                            </FormField>

                            <div
                                className="text-xs text-muted tabular-nums"
                                style={{
                                    display: 'flex',
                                    alignItems: 'center',
                                    gap: '6px',
                                    marginBlockStart: 'var(--space-3)',
                                    paddingBlockStart: 'var(--space-2)',
                                    borderBlockStart: '1px dashed var(--color-ruled-line)',
                                }}
                            >
                                <ShieldAlert size={13} aria-hidden="true" />
                                <span>
                                    Current limit: {formatPeso(Number(savedForm.repair_auto_approve_limit) || 0)}
                                    {' · '}
                                    Overrun cap: +{Number(savedForm.repair_caretaker_overrun_percent) || 0}%
                                </span>
                            </div>
                        </section>
                    </div>

                    <div
                        className="ledger-panel"
                        style={{
                            marginBlockStart: 'var(--space-4)',
                            display: 'flex',
                            flexWrap: 'wrap',
                            alignItems: 'center',
                            justifyContent: 'space-between',
                            gap: 'var(--space-3)',
                        }}
                    >
                        <div className="text-xs text-muted tabular-nums">
                            {lastUpdatedAt
                                ? `Last updated: ${formatPhDateTime(lastUpdatedAt)}`
                                : 'Landlord access required to modify these defaults.'}
                        </div>

                        <div className="button-row button-row--end">
                            <button
                                type="button"
                                className="btn btn-secondary"
                                onClick={handleReset}
                                disabled={saving || !hasChanges}
                            >
                                <RotateCcw size={15} aria-hidden="true" />
                                <span>Reset changes</span>
                            </button>
                            <button
                                type="submit"
                                className="btn btn-primary"
                                disabled={saving || !hasChanges}
                            >
                                <Save size={15} aria-hidden="true" />
                                <span>{saving ? 'Saving…' : 'Save settings'}</span>
                            </button>
                        </div>
                    </div>
                </form>
            )}
        </AppShell>
    );
}
