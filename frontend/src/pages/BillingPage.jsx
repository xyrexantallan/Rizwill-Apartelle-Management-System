import { useCallback, useEffect, useId, useMemo, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import {
    AlertCircle,
    Ban,
    CalendarPlus,
    CreditCard,
    Download,
    Eye,
    FileText,
    Pencil,
    Plus,
    Receipt,
    RotateCcw,
    Search,
    Trash2,
} from 'lucide-react';
import '../styles/pages-money.css';
import {
    apiDelete,
    apiDownloadCsv,
    apiGet,
    apiPost,
    apiPut,
    buildQueryString,
    createIdempotencyKey,
} from '../api/client';
import {
    AlertBanner,
    AppShell,
    ConfirmDialog,
    EmptyState,
    FormField,
    KeyTag,
    LoadingState,
    ModalDialog,
    Pagination,
    PaymentReferenceField,
    PesoAmount,
    ResponsiveTable,
    RubberStamp,
    StatusChip,
} from '../components';
import { useAuth } from '../context/useAuth';
import { formatPeso, formatPhDate, formatPhDateTime, getTodayPhIso } from '../utils/format';
import {
    computeMeterAmount,
    extractApiErrorMessage,
    extractFieldErrors,
    formatBillingMonth,
    formatMeterReadingLine,
    formatPaymentMethod,
    getCurrentPhYearMonth,
    getDefaultDueDateForMonth,
    getMaxDueDateForMonth,
    hasUtilityBreakdown,
    parseMoney,
    parseRequiredMoney,
    safeRoomStatus,
    toMoneyInput,
    validatePaymentReference,
} from './billingHelpers';

const PAGE_SIZE = 15;

function defaultBillForm(defaults) {
    const month = getCurrentPhYearMonth();
    return {
        tenantId: '',
        billingMonth: month,
        rentAmount: '',
        legacyUtilitiesOnly: false,
        utilitiesAmount: '0.00',
        electricityAmount: '0.00',
        useElectricityMeter: false,
        electricityPrevReading: '',
        electricityCurrReading: '',
        electricityRate: defaults?.electricityRate ?? '12.50',
        waterAmount: '0.00',
        useWaterMeter: false,
        waterPrevReading: '',
        waterCurrReading: '',
        waterRate: defaults?.waterRate ?? '50.00',
        otherChargesAmount: '0.00',
        otherChargesDescription: '',
        dueDate: getDefaultDueDateForMonth(month, defaults?.billDueDay ?? 5),
        notes: '',
    };
}

function computeBulkUtilityCell({ mode, fixedStr, prevStr, currStr, lastReading, rateStr }) {
    if (mode !== 'meter') {
        const amt = parseMoney(fixedStr);
        return {
            valid: amt !== null && amt >= 0,
            amount: amt,
            hasMeter: false,
            consumption: null,
            prevNum: null,
            currNum: null,
            rateNum: null,
            error: amt === null || amt < 0 ? 'Amount must be ₱0.00 or higher.' : undefined,
        };
    }
    const pTrim = (prevStr ?? '').trim();
    const cTrim = (currStr ?? '').trim();
    const rTrim = (rateStr ?? '').trim();
    const lastStr = lastReading != null ? String(lastReading) : '';

    if (!cTrim && (!pTrim || pTrim === lastStr)) {
        return {
            valid: true,
            amount: 0,
            hasMeter: false,
            consumption: null,
            prevNum: null,
            currNum: null,
            rateNum: null,
            error: undefined,
        };
    }
    if (!cTrim) {
        return {
            valid: false,
            amount: null,
            hasMeter: true,
            consumption: null,
            prevNum: null,
            currNum: null,
            rateNum: null,
            error: 'Enter current reading.',
        };
    }
    const calc = computeMeterAmount(pTrim, cTrim, rTrim);
    if (!calc.valid) {
        return {
            valid: false,
            amount: null,
            hasMeter: true,
            consumption: null,
            prevNum: null,
            currNum: null,
            rateNum: null,
            error: calc.error,
        };
    }
    return {
        valid: true,
        amount: calc.amount,
        hasMeter: true,
        consumption: calc.consumption,
        prevNum: Number(pTrim),
        currNum: Number(cTrim),
        rateNum: Number(rTrim),
        error: undefined,
    };
}

function getEffectiveUtilityValues(form) {
    if (form.legacyUtilitiesOnly) {
        const legacy = parseMoney(form.utilitiesAmount);
        return {
            electricity: 0,
            water: 0,
            utilitiesTotal: legacy,
            elecMeter: null,
            waterMeter: null,
        };
    }

    const elecMeter = form.useElectricityMeter
        ? computeMeterAmount(
              form.electricityPrevReading,
              form.electricityCurrReading,
              form.electricityRate
          )
        : null;
    const waterMeter = form.useWaterMeter
        ? computeMeterAmount(form.waterPrevReading, form.waterCurrReading, form.waterRate)
        : null;

    const electricity = form.useElectricityMeter
        ? elecMeter.valid
            ? elecMeter.amount
            : null
        : parseMoney(form.electricityAmount);

    const water = form.useWaterMeter
        ? waterMeter.valid
            ? waterMeter.amount
            : null
        : parseMoney(form.waterAmount);

    const utilitiesTotal =
        electricity !== null && water !== null
            ? Math.round((electricity + water) * 100) / 100
            : null;

    return { electricity, water, utilitiesTotal, elecMeter, waterMeter };
}

function validateBillForm(form, mode, minPaidAmount = 0) {
    const errors = {};
    if (mode === 'create') {
        if (!form.tenantId) {
            errors.tenantId = 'Select a tenant.';
        }
        if (!/^\d{4}-(0[1-9]|1[0-2])$/.test(form.billingMonth.trim())) {
            errors.billingMonth = 'Select a valid billing month (YYYY-MM).';
        }
    }

    const rent = parseMoney(form.rentAmount);
    if (rent === null || rent < 0) {
        errors.rentAmount = 'Rent amount must be ₱0.00 or higher.';
    }

    const { electricity, water, utilitiesTotal, elecMeter, waterMeter } =
        getEffectiveUtilityValues(form);

    if (form.legacyUtilitiesOnly) {
        if (utilitiesTotal === null || utilitiesTotal < 0) {
            errors.utilitiesAmount = 'Utilities amount must be ₱0.00 or higher.';
        }
    } else {
        if (form.useElectricityMeter) {
            if (elecMeter && !elecMeter.valid) {
                errors.electricityMeter = elecMeter.error;
            }
        } else if (electricity === null || electricity < 0) {
            errors.electricityAmount = 'Electricity amount must be ₱0.00 or higher.';
        }

        if (form.useWaterMeter) {
            if (waterMeter && !waterMeter.valid) {
                errors.waterMeter = waterMeter.error;
            }
        } else if (water === null || water < 0) {
            errors.waterAmount = 'Water amount must be ₱0.00 or higher.';
        }
    }

    const other = parseMoney(form.otherChargesAmount);
    if (other === null || other < 0) {
        errors.otherChargesAmount = 'Other charges must be ₱0.00 or higher.';
    }
    if (other !== null && other > 0 && !form.otherChargesDescription.trim()) {
        errors.otherChargesDescription =
            'Description is required when other charges are greater than ₱0.00.';
    } else if (form.otherChargesDescription.trim().length > 500) {
        errors.otherChargesDescription = 'Description must not exceed 500 characters.';
    }

    if (!form.dueDate) {
        errors.dueDate = 'Due date is required.';
    } else if (/^\d{4}-(0[1-9]|1[0-2])$/.test(form.billingMonth.trim())) {
        const minDue = `${form.billingMonth.trim()}-01`;
        const maxDue = getMaxDueDateForMonth(form.billingMonth.trim());
        if (form.dueDate < minDue) {
            errors.dueDate = `Due date cannot be earlier than ${minDue}.`;
        } else if (maxDue && form.dueDate > maxDue) {
            errors.dueDate = 'Due date cannot be more than 3 months after the billing month.';
        }
    }

    if (form.notes.trim().length > 1000) {
        errors.notes = 'Notes must not exceed 1000 characters.';
    }

    if (rent !== null && utilitiesTotal !== null && other !== null) {
        const total = Math.round((rent + utilitiesTotal + other) * 100) / 100;
        if (total <= 0) {
            errors.total = 'Total bill amount must be greater than ₱0.00.';
        } else if (mode === 'edit' && total < minPaidAmount) {
            errors.total = `Total cannot be less than the amount already paid (${formatPeso(minPaidAmount)}).`;
        }
    }
    return errors;
}

function validateQuickPayment(form, maxBalance) {
    const errors = {};
    const amount = parseRequiredMoney(form.amount);
    if (amount === null || amount <= 0) {
        errors.amount = 'Enter a payment amount greater than ₱0.00.';
    } else if (amount > maxBalance + 0.0001) {
        errors.amount = `Amount cannot exceed the remaining balance of ${formatPeso(maxBalance)}.`;
    }
    const refCheck = validatePaymentReference(form.method, form.referenceNumber);
    if (!refCheck.valid) {
        errors.referenceNumber = refCheck.error;
    }
    const todayPh = getTodayPhIso();
    if (!form.paymentDate) {
        errors.paymentDate = 'Payment date is required.';
    } else if (form.paymentDate > todayPh) {
        errors.paymentDate = 'Payment date cannot be in the future.';
    }
    return errors;
}

export function BillingPage() {
    const { isLandlord } = useAuth();
    const navigate = useNavigate();

    // List state
    const [billsPage, setBillsPage] = useState(null);
    const [tenants, setTenants] = useState([]);
    const [loading, setLoading] = useState(true);
    const [loadError, setLoadError] = useState(null);
    const [banner, setBanner] = useState(null);
    const [exportingCsv, setExportingCsv] = useState(false);

    // Stamp pulse feedback when a bill's status changes
    const [pulsedBillId, setPulsedBillId] = useState(null);
    const pulseTimerRef = useRef(null);

    // Filters
    const [searchInput, setSearchInput] = useState('');
    const [searchQuery, setSearchQuery] = useState('');
    const [tenantFilter, setTenantFilter] = useState('');
    const [statusFilter, setStatusFilter] = useState('');
    const [monthFilter, setMonthFilter] = useState('');
    const [page, setPage] = useState(0);
    const [refreshTick, setRefreshTick] = useState(0);

    // Create / Edit modal state
    const [billModalMode, setBillModalMode] = useState(null);
    const [editingBill, setEditingBill] = useState(null);
    const [billForm, setBillForm] = useState(defaultBillForm);
    const [billTouched, setBillTouched] = useState({});
    const [billSubmitted, setBillSubmitted] = useState(false);
    const [billServerError, setBillServerError] = useState(null);
    const [billServerFieldErrors, setBillServerFieldErrors] = useState({});
    const [savingBill, setSavingBill] = useState(false);
    const savingBillRef = useRef(false);

    // Rent suggestion state (Create bill)
    const [rentSuggestion, setRentSuggestion] = useState(null);
    const [rentSuggestionLoading, setRentSuggestionLoading] = useState(false);
    const [rentSuggestionError, setRentSuggestionError] = useState(null);
    const suggestRequestRef = useRef(0);

    // Bulk monthly bill generation modal state
    const [billingDefaults, setBillingDefaults] = useState({
        electricityRate: '12.50',
        waterRate: '50.00',
        billDueDay: 5,
    });
    const [bulkOpen, setBulkOpen] = useState(false);
    const [bulkMonth, setBulkMonth] = useState(() => getCurrentPhYearMonth());
    const [bulkDueDate, setBulkDueDate] = useState(() =>
        getDefaultDueDateForMonth(getCurrentPhYearMonth())
    );
    const [bulkUtilityMode, setBulkUtilityMode] = useState('fixed');
    const [bulkElecRate, setBulkElecRate] = useState('12.50');
    const [bulkWaterRate, setBulkWaterRate] = useState('50.00');
    const [bulkPreview, setBulkPreview] = useState(null);
    const [bulkLoading, setBulkLoading] = useState(false);
    const [bulkLoadError, setBulkLoadError] = useState(null);
    const [bulkRows, setBulkRows] = useState({});
    const [bulkSubmitError, setBulkSubmitError] = useState(null);
    const [savingBulk, setSavingBulk] = useState(false);
    const savingBulkRef = useRef(false);
    const bulkPreviewReqRef = useRef(0);

    // Detail modal state
    const [detailBillId, setDetailBillId] = useState(null);
    const [detailData, setDetailData] = useState(null);
    const [detailLoading, setDetailLoading] = useState(false);
    const [detailError, setDetailError] = useState(null);

    // Void bill modal state
    const [voidTarget, setVoidTarget] = useState(null);
    const [voidReason, setVoidReason] = useState('');
    const [voidHandlingNote, setVoidHandlingNote] = useState('');
    const [voidTouched, setVoidTouched] = useState({});
    const [voidSubmitted, setVoidSubmitted] = useState(false);
    const [voidServerError, setVoidServerError] = useState(null);
    const [voiding, setVoiding] = useState(false);
    const voidingRef = useRef(false);

    // Delete bill ConfirmDialog state
    const [deleteTarget, setDeleteTarget] = useState(null);
    const [deleting, setDeleting] = useState(false);

    // Quick Record Payment modal state
    const [quickPayTarget, setQuickPayTarget] = useState(null);
    const [quickPayForm, setQuickPayForm] = useState({
        amount: '',
        method: 'CASH',
        referenceNumber: '',
        paymentDate: getTodayPhIso(),
        notes: '',
    });
    const [quickPayTouched, setQuickPayTouched] = useState({});
    const [quickPaySubmitted, setQuickPaySubmitted] = useState(false);
    const [quickPayServerError, setQuickPayServerError] = useState(null);
    const [quickPayFieldErrors, setQuickPayFieldErrors] = useState({});
    const [quickPayRefVerify, setQuickPayRefVerify] = useState({
        checking: false,
        duplicate: false,
    });
    const [savingQuickPay, setSavingQuickPay] = useState(false);
    const savingQuickPayRef = useRef(false);
    const quickPayIdemKeyRef = useRef(null);

    // Stable IDs for labels
    const searchId = useId();
    const filterTenantId = useId();
    const filterStatusId = useId();
    const filterMonthId = useId();
    const formTenantId = useId();
    const formMonthId = useId();
    const formRentId = useId();
    const formUtilitiesId = useId();
    const formElecId = useId();
    const formElecPrevId = useId();
    const formElecCurrId = useId();
    const formElecRateId = useId();
    const formWaterId = useId();
    const formWaterPrevId = useId();
    const formWaterCurrId = useId();
    const formWaterRateId = useId();
    const formOtherId = useId();
    const formOtherDescId = useId();
    const formDueDateId = useId();
    const formNotesId = useId();
    const bulkMonthId = useId();
    const bulkDueDateId = useId();
    const bulkElecRateId = useId();
    const bulkWaterRateId = useId();
    const voidReasonId = useId();
    const voidHandlingId = useId();
    const qpAmountId = useId();
    const qpRefId = useId();
    const qpDateId = useId();
    const qpNotesId = useId();

    const triggerStampPulse = useCallback((billId) => {
        if (pulseTimerRef.current !== null) {
            window.clearTimeout(pulseTimerRef.current);
        }
        setPulsedBillId(null);
        window.requestAnimationFrame(() => {
            setPulsedBillId(billId);
            pulseTimerRef.current = window.setTimeout(() => {
                setPulsedBillId(null);
            }, 900);
        });
    }, []);

    useEffect(() => {
        return () => {
            if (pulseTimerRef.current !== null) {
                window.clearTimeout(pulseTimerRef.current);
            }
        };
    }, []);

    // Load uncapped tenants list and centralized billing settings
    useEffect(() => {
        let cancelled = false;
        apiGet('/tenants/options')
            .then((res) => {
                if (!cancelled) {
                    setTenants(Array.isArray(res) ? res : []);
                }
            })
            .catch(() => {
                // Non-blocking fallback
            });
        apiGet('/settings')
            .then((list) => {
                if (cancelled || !Array.isArray(list)) return;
                const map = Object.fromEntries(list.map((s) => [s.settingKey, s.settingValue]));
                setBillingDefaults({
                    electricityRate: map.default_electricity_rate ?? '12.50',
                    waterRate: map.default_water_rate ?? '50.00',
                    billDueDay: Number(map.default_bill_due_day) || 5,
                });
            })
            .catch(() => {
                // Non-blocking fallback
            });
        return () => {
            cancelled = true;
        };
    }, []);

    // Load paginated bills
    useEffect(() => {
        let cancelled = false;
        const qs = buildQueryString({
            tenantId: tenantFilter || undefined,
            status: statusFilter || undefined,
            billingMonth: monthFilter || undefined,
            search: searchQuery.trim() || undefined,
            page,
            size: PAGE_SIZE,
        });
        apiGet(`/bills${qs}`)
            .then((res) => {
                if (!cancelled) {
                    setBillsPage(res);
                    setLoadError(null);
                }
            })
            .catch((err) => {
                if (!cancelled) {
                    setLoadError(extractApiErrorMessage(err, 'Unable to load bills.'));
                }
            })
            .finally(() => {
                if (!cancelled) {
                    setLoading(false);
                }
            });
        return () => {
            cancelled = true;
        };
    }, [tenantFilter, statusFilter, monthFilter, searchQuery, page, refreshTick]);

    // Export CSV with current filters
    const handleExportCsv = async () => {
        if (exportingCsv) return;
        setExportingCsv(true);
        try {
            const qs = buildQueryString({
                tenantId: tenantFilter || undefined,
                status: statusFilter || undefined,
                billingMonth: monthFilter || undefined,
                search: searchQuery.trim() || undefined,
            });
            await apiDownloadCsv(`/bills/export.csv${qs}`, 'rizwill-bills.csv');
        } catch (err) {
            setBanner({
                variant: 'error',
                title: 'Could not export bills',
                message: extractApiErrorMessage(err, 'Unable to download bills CSV.'),
            });
        } finally {
            setExportingCsv(false);
        }
    };

    // Load bill detail when detail modal opens
    const loadBillDetail = useCallback(async (id) => {
        setDetailLoading(true);
        setDetailError(null);
        try {
            const detail = await apiGet(`/bills/${id}`);
            setDetailData(detail);
        } catch (err) {
            setDetailError(extractApiErrorMessage(err, 'Unable to load bill details.'));
        } finally {
            setDetailLoading(false);
        }
    }, []);

    const openBillDetail = (id) => {
        setDetailBillId(id);
        setDetailData(null);
        void loadBillDetail(id);
    };

    const closeBillDetail = () => {
        setDetailBillId(null);
        setDetailData(null);
        setDetailError(null);
    };

    // Search form submit
    const handleSearchSubmit = (e) => {
        e.preventDefault();
        setPage(0);
        setSearchQuery(searchInput);
    };

    const hasActiveFilters = Boolean(
        searchQuery || searchInput || tenantFilter || statusFilter || monthFilter
    );

    const clearFilters = () => {
        setSearchInput('');
        setSearchQuery('');
        setTenantFilter('');
        setStatusFilter('');
        setMonthFilter('');
        setPage(0);
    };

    // Tenant select + automatic rent suggestion
    const fetchRentSuggestion = useCallback(async (tenantIdStr) => {
        const reqId = ++suggestRequestRef.current;
        setRentSuggestion(null);
        setRentSuggestionError(null);
        if (!tenantIdStr) {
            setRentSuggestionLoading(false);
            return;
        }
        setRentSuggestionLoading(true);
        try {
            const suggestion = await apiGet(
                `/bills/suggest-rent${buildQueryString({ tenantId: tenantIdStr })}`
            );
            if (suggestRequestRef.current !== reqId) return;
            setRentSuggestion(suggestion);
            setBillForm((prev) => ({
                ...prev,
                rentAmount: toMoneyInput(suggestion.suggestedRent),
            }));
        } catch (err) {
            if (suggestRequestRef.current !== reqId) return;
            setRentSuggestionError(
                extractApiErrorMessage(err, 'Could not suggest rent for this tenant.')
            );
        } finally {
            if (suggestRequestRef.current === reqId) {
                setRentSuggestionLoading(false);
            }
        }
    }, []);

    const openCreateModal = () => {
        setBillModalMode('create');
        setEditingBill(null);
        setBillForm(defaultBillForm(billingDefaults));
        setBillTouched({});
        setBillSubmitted(false);
        setBillServerError(null);
        setBillServerFieldErrors({});
        setRentSuggestion(null);
        setRentSuggestionError(null);
        setRentSuggestionLoading(false);
    };

    const openEditModal = (bill) => {
        const hasBreakdown = hasUtilityBreakdown(bill);
        const isLegacy = !hasBreakdown && Number(bill.utilitiesAmount) > 0;
        const hasElecMeter =
            bill.electricityPrevReading != null &&
            bill.electricityCurrReading != null &&
            bill.electricityRate != null;
        const hasWaterMeter =
            bill.waterPrevReading != null &&
            bill.waterCurrReading != null &&
            bill.waterRate != null;

        setBillModalMode('edit');
        setEditingBill(bill);
        setBillForm({
            tenantId: String(bill.tenantId),
            billingMonth: bill.billingMonth,
            rentAmount: toMoneyInput(bill.rentAmount),
            legacyUtilitiesOnly: isLegacy,
            utilitiesAmount: toMoneyInput(bill.utilitiesAmount),
            electricityAmount: hasBreakdown ? toMoneyInput(bill.electricityAmount) : '0.00',
            useElectricityMeter: hasElecMeter,
            electricityPrevReading: hasElecMeter ? String(bill.electricityPrevReading) : '',
            electricityCurrReading: hasElecMeter ? String(bill.electricityCurrReading) : '',
            electricityRate: hasElecMeter ? String(bill.electricityRate) : '',
            waterAmount: hasBreakdown ? toMoneyInput(bill.waterAmount) : '0.00',
            useWaterMeter: hasWaterMeter,
            waterPrevReading: hasWaterMeter ? String(bill.waterPrevReading) : '',
            waterCurrReading: hasWaterMeter ? String(bill.waterCurrReading) : '',
            waterRate: hasWaterMeter ? String(bill.waterRate) : '',
            otherChargesAmount: toMoneyInput(bill.otherChargesAmount),
            otherChargesDescription: bill.otherChargesDescription ?? '',
            dueDate: bill.dueDate,
            notes: bill.notes ?? '',
        });
        setBillTouched({});
        setBillSubmitted(false);
        setBillServerError(null);
        setBillServerFieldErrors({});
        setRentSuggestion(null);
        setRentSuggestionError(null);
    };

    const closeBillModal = () => {
        if (savingBill || savingBillRef.current) return;
        setBillModalMode(null);
        setEditingBill(null);
    };

    const utilitySummary = useMemo(() => getEffectiveUtilityValues(billForm), [billForm]);

    const computedBillTotal = useMemo(() => {
        const r = parseMoney(billForm.rentAmount) ?? 0;
        const u = utilitySummary.utilitiesTotal ?? 0;
        const o = parseMoney(billForm.otherChargesAmount) ?? 0;
        return Math.max(0, Math.round((r + u + o) * 100) / 100);
    }, [billForm.rentAmount, utilitySummary.utilitiesTotal, billForm.otherChargesAmount]);

    const liveBillErrors = useMemo(
        () =>
            billModalMode
                ? validateBillForm(billForm, billModalMode, Number(editingBill?.paidAmount ?? 0))
                : {},
        [billForm, billModalMode, editingBill]
    );

    const visibleBillError = (field) => {
        if (billServerFieldErrors[field]) return billServerFieldErrors[field];
        if (billSubmitted || billTouched[field]) return liveBillErrors[field];
        return undefined;
    };

    const handleBillSubmit = async (e) => {
        e.preventDefault();
        if (!billModalMode || savingBillRef.current) return;
        setBillSubmitted(true);
        setBillServerError(null);
        setBillServerFieldErrors({});

        const errs = validateBillForm(
            billForm,
            billModalMode,
            Number(editingBill?.paidAmount ?? 0)
        );
        if (Object.keys(errs).length > 0) {
            return;
        }

        const rentAmount = parseMoney(billForm.rentAmount) ?? 0;
        const otherChargesAmount = parseMoney(billForm.otherChargesAmount) ?? 0;
        const otherChargesDescription =
            otherChargesAmount > 0 ? billForm.otherChargesDescription.trim() || null : null;
        const notes = billForm.notes.trim() || null;
        const eff = getEffectiveUtilityValues(billForm);

        const utilityPayload = billForm.legacyUtilitiesOnly
            ? { utilitiesAmount: eff.utilitiesTotal ?? 0 }
            : {
                  electricityAmount: eff.electricity ?? 0,
                  electricityPrevReading:
                      billForm.useElectricityMeter && eff.elecMeter?.filled
                          ? Number(billForm.electricityPrevReading)
                          : null,
                  electricityCurrReading:
                      billForm.useElectricityMeter && eff.elecMeter?.filled
                          ? Number(billForm.electricityCurrReading)
                          : null,
                  electricityRate:
                      billForm.useElectricityMeter && eff.elecMeter?.filled
                          ? Number(billForm.electricityRate)
                          : null,
                  waterAmount: eff.water ?? 0,
                  waterPrevReading:
                      billForm.useWaterMeter && eff.waterMeter?.filled
                          ? Number(billForm.waterPrevReading)
                          : null,
                  waterCurrReading:
                      billForm.useWaterMeter && eff.waterMeter?.filled
                          ? Number(billForm.waterCurrReading)
                          : null,
                  waterRate:
                      billForm.useWaterMeter && eff.waterMeter?.filled
                          ? Number(billForm.waterRate)
                          : null,
              };

        savingBillRef.current = true;
        setSavingBill(true);
        try {
            if (billModalMode === 'create') {
                const payload = {
                    tenantId: Number(billForm.tenantId),
                    billingMonth: billForm.billingMonth.trim(),
                    rentAmount,
                    ...utilityPayload,
                    otherChargesAmount,
                    otherChargesDescription,
                    dueDate: billForm.dueDate,
                    notes,
                };
                const created = await apiPost('/bills', payload);
                setBillModalMode(null);
                setBanner({
                    variant: 'success',
                    title: 'Bill created',
                    message: `Bill for ${created.tenantName} (${formatBillingMonth(created.billingMonth)}) — ${formatPeso(created.totalAmount)}.`,
                });
                setPage(0);
                setRefreshTick((t) => t + 1);
            } else if (editingBill) {
                const payload = {
                    rentAmount,
                    ...utilityPayload,
                    otherChargesAmount,
                    otherChargesDescription,
                    dueDate: billForm.dueDate,
                    notes,
                };
                const updated = await apiPut(`/bills/${editingBill.id}`, payload);
                setBillModalMode(null);
                setEditingBill(null);
                setBanner({
                    variant: 'success',
                    title: 'Bill updated',
                    message: `Updated ${updated.tenantName}'s ${formatBillingMonth(updated.billingMonth)} bill (${formatPeso(updated.totalAmount)}).`,
                });
                triggerStampPulse(updated.id);
                setRefreshTick((t) => t + 1);
                if (detailBillId === updated.id) {
                    void loadBillDetail(updated.id);
                }
            }
        } catch (err) {
            setBillServerError(extractApiErrorMessage(err, 'Could not save bill.'));
            setBillServerFieldErrors(extractFieldErrors(err));
        } finally {
            savingBillRef.current = false;
            setSavingBill(false);
        }
    };

    // Bulk monthly bill generation handlers
    const fetchBulkPreview = useCallback(
        async (monthStr, dueDateStr) => {
            if (!/^\d{4}-(0[1-9]|1[0-2])$/.test(monthStr)) return;
            const reqId = ++bulkPreviewReqRef.current;
            setBulkLoading(true);
            setBulkLoadError(null);
            setBulkSubmitError(null);
            try {
                const qs = buildQueryString({
                    billingMonth: monthStr,
                    dueDate: dueDateStr || undefined,
                });
                const preview = await apiGet(`/bills/bulk-preview${qs}`);
                if (bulkPreviewReqRef.current !== reqId) return;
                setBulkPreview(preview);
                setBulkElecRate(
                    preview.defaultElectricityRate != null
                        ? String(preview.defaultElectricityRate)
                        : billingDefaults.electricityRate
                );
                setBulkWaterRate(
                    preview.defaultWaterRate != null
                        ? String(preview.defaultWaterRate)
                        : billingDefaults.waterRate
                );
                const initialRows = {};
                for (const item of preview.items ?? []) {
                    initialRows[item.tenantId] = {
                        selected: Boolean(item.eligible),
                        rentAmount: toMoneyInput(item.suggestedRent ?? 0),
                        electricityAmount: '0.00',
                        electricityPrevReading:
                            item.lastElectricityReading != null
                                ? String(item.lastElectricityReading)
                                : '',
                        electricityCurrReading: '',
                        waterAmount: '0.00',
                        waterPrevReading:
                            item.lastWaterReading != null ? String(item.lastWaterReading) : '',
                        waterCurrReading: '',
                        otherChargesAmount: '0.00',
                        otherChargesDescription: '',
                    };
                }
                setBulkRows(initialRows);
            } catch (err) {
                if (bulkPreviewReqRef.current !== reqId) return;
                setBulkPreview(null);
                setBulkRows({});
                setBulkLoadError(
                    extractApiErrorMessage(err, 'Unable to load monthly billing preview.')
                );
            } finally {
                if (bulkPreviewReqRef.current === reqId) {
                    setBulkLoading(false);
                }
            }
        },
        [billingDefaults.electricityRate, billingDefaults.waterRate]
    );

    const openBulkModal = () => {
        const month = monthFilter || getCurrentPhYearMonth();
        const due = getDefaultDueDateForMonth(month, billingDefaults.billDueDay);
        setBulkMonth(month);
        setBulkDueDate(due);
        setBulkUtilityMode('fixed');
        setBulkElecRate(billingDefaults.electricityRate);
        setBulkWaterRate(billingDefaults.waterRate);
        setBulkSubmitError(null);
        setBulkOpen(true);
        void fetchBulkPreview(month, due);
    };

    const closeBulkModal = () => {
        if (savingBulk || savingBulkRef.current) return;
        setBulkOpen(false);
    };

    const updateBulkRow = (tenantId, patch) => {
        setBulkRows((prev) => ({
            ...prev,
            [tenantId]: {
                ...prev[tenantId],
                ...patch,
            },
        }));
        setBulkSubmitError(null);
    };

    const eligibleBulkItems = useMemo(
        () => (bulkPreview?.items ?? []).filter((item) => item.eligible),
        [bulkPreview]
    );

    const allEligibleSelected = useMemo(
        () =>
            eligibleBulkItems.length > 0 &&
            eligibleBulkItems.every((item) => bulkRows[item.tenantId]?.selected),
        [eligibleBulkItems, bulkRows]
    );

    const toggleSelectAllBulk = (checked) => {
        setBulkRows((prev) => {
            const next = { ...prev };
            for (const item of eligibleBulkItems) {
                if (next[item.tenantId]) {
                    next[item.tenantId] = { ...next[item.tenantId], selected: checked };
                }
            }
            return next;
        });
        setBulkSubmitError(null);
    };

    const bulkTotals = useMemo(() => {
        let selectedCount = 0;
        let grandTotal = 0;
        for (const item of eligibleBulkItems) {
            const row = bulkRows[item.tenantId];
            if (!row?.selected) continue;
            selectedCount += 1;
            const r = parseMoney(row.rentAmount) ?? 0;
            const elCell = computeBulkUtilityCell({
                mode: bulkUtilityMode,
                fixedStr: row.electricityAmount,
                prevStr: row.electricityPrevReading,
                currStr: row.electricityCurrReading,
                lastReading: item.lastElectricityReading,
                rateStr: bulkElecRate,
            });
            const wCell = computeBulkUtilityCell({
                mode: bulkUtilityMode,
                fixedStr: row.waterAmount,
                prevStr: row.waterPrevReading,
                currStr: row.waterCurrReading,
                lastReading: item.lastWaterReading,
                rateStr: bulkWaterRate,
            });
            const el = elCell.amount ?? 0;
            const w = wCell.amount ?? 0;
            const o = parseMoney(row.otherChargesAmount) ?? 0;
            grandTotal += Math.max(0, r) + Math.max(0, el) + Math.max(0, w) + Math.max(0, o);
        }
        return {
            selectedCount,
            grandTotal: Math.round(grandTotal * 100) / 100,
        };
    }, [eligibleBulkItems, bulkRows, bulkUtilityMode, bulkElecRate, bulkWaterRate]);

    const handleBulkSubmit = async (e) => {
        e.preventDefault();
        if (savingBulkRef.current || !bulkPreview) return;
        setBulkSubmitError(null);

        if (!/^\d{4}-(0[1-9]|1[0-2])$/.test(bulkMonth.trim())) {
            setBulkSubmitError('Select a valid billing month.');
            return;
        }
        if (!bulkDueDate) {
            setBulkSubmitError('Select a due date.');
            return;
        }
        if (bulkDueDate < `${bulkMonth.trim()}-01`) {
            setBulkSubmitError(`Due date cannot be earlier than ${bulkMonth.trim()}-01.`);
            return;
        }
        const maxBulkDueDate = getMaxDueDateForMonth(bulkMonth.trim());
        if (maxBulkDueDate && bulkDueDate > maxBulkDueDate) {
            setBulkSubmitError('Due date cannot be more than 3 months after the billing month.');
            return;
        }

        const itemsToSubmit = [];
        for (const item of eligibleBulkItems) {
            const row = bulkRows[item.tenantId];
            if (!row?.selected) continue;
            const rentAmount = parseMoney(row.rentAmount);
            const elCell = computeBulkUtilityCell({
                mode: bulkUtilityMode,
                fixedStr: row.electricityAmount,
                prevStr: row.electricityPrevReading,
                currStr: row.electricityCurrReading,
                lastReading: item.lastElectricityReading,
                rateStr: bulkElecRate,
            });
            const wCell = computeBulkUtilityCell({
                mode: bulkUtilityMode,
                fixedStr: row.waterAmount,
                prevStr: row.waterPrevReading,
                currStr: row.waterCurrReading,
                lastReading: item.lastWaterReading,
                rateStr: bulkWaterRate,
            });
            const otherChargesAmount = parseMoney(row.otherChargesAmount);

            if (rentAmount === null || rentAmount < 0 || otherChargesAmount === null || otherChargesAmount < 0) {
                setBulkSubmitError(
                    `Check amounts for ${item.tenantName} — all charges must be ₱0.00 or higher.`
                );
                return;
            }
            if (!elCell.valid) {
                setBulkSubmitError(`Check electricity for ${item.tenantName}: ${elCell.error}`);
                return;
            }
            if (!wCell.valid) {
                setBulkSubmitError(`Check water for ${item.tenantName}: ${wCell.error}`);
                return;
            }
            const electricityAmount = elCell.amount ?? 0;
            const waterAmount = wCell.amount ?? 0;
            const rowTotal =
                Math.round((rentAmount + electricityAmount + waterAmount + otherChargesAmount) * 100) /
                100;
            if (rowTotal <= 0) {
                setBulkSubmitError(
                    `${item.tenantName}'s total bill must be greater than ₱0.00 (or uncheck the row).`
                );
                return;
            }
            if (otherChargesAmount > 0 && !row.otherChargesDescription.trim()) {
                setBulkSubmitError(
                    `Enter an other-charges description for ${item.tenantName}.`
                );
                return;
            }
            itemsToSubmit.push({
                tenantId: item.tenantId,
                rentAmount,
                electricityAmount,
                electricityPrevReading: elCell.hasMeter ? elCell.prevNum : null,
                electricityCurrReading: elCell.hasMeter ? elCell.currNum : null,
                electricityRate: elCell.hasMeter ? elCell.rateNum : null,
                waterAmount,
                waterPrevReading: wCell.hasMeter ? wCell.prevNum : null,
                waterCurrReading: wCell.hasMeter ? wCell.currNum : null,
                waterRate: wCell.hasMeter ? wCell.rateNum : null,
                otherChargesAmount,
                otherChargesDescription:
                    otherChargesAmount > 0 ? row.otherChargesDescription.trim() : null,
            });
        }

        if (itemsToSubmit.length === 0) {
            setBulkSubmitError('Select at least one eligible tenant to generate bills.');
            return;
        }

        savingBulkRef.current = true;
        setSavingBulk(true);
        try {
            const res = await apiPost('/bills/bulk', {
                billingMonth: bulkMonth.trim(),
                dueDate: bulkDueDate,
                items: itemsToSubmit,
            });
            setBulkOpen(false);
            const count = res.createdCount ?? itemsToSubmit.length;
            setBanner({
                variant: 'success',
                title: `${count} ${count === 1 ? 'bill' : 'bills'} generated`,
                message: `Monthly bills for ${formatBillingMonth(res.billingMonth ?? bulkMonth)} created totaling ${formatPeso(res.totalBilledAmount)}.`,
            });
            setPage(0);
            setRefreshTick((t) => t + 1);
        } catch (err) {
            setBulkSubmitError(
                extractApiErrorMessage(err, 'Could not generate monthly bills.')
            );
        } finally {
            savingBulkRef.current = false;
            setSavingBulk(false);
        }
    };

    // Void bill handlers
    const openVoidModal = (bill) => {
        setVoidTarget(bill);
        setVoidReason('');
        setVoidHandlingNote('');
        setVoidTouched({});
        setVoidSubmitted(false);
        setVoidServerError(null);
    };

    const closeVoidModal = () => {
        if (voiding || voidingRef.current) return;
        setVoidTarget(null);
    };

    const voidNeedsHandlingNote = Boolean(voidTarget && Number(voidTarget.paidAmount) > 0);
    const voidReasonError =
        (voidSubmitted || voidTouched.reason) && !voidReason.trim()
            ? 'Void reason is required.'
            : undefined;
    const voidNoteError =
        voidNeedsHandlingNote && (voidSubmitted || voidTouched.note) && !voidHandlingNote.trim()
            ? 'Explain how the already-paid amount was handled.'
            : undefined;

    const handleVoidSubmit = async (e) => {
        e.preventDefault();
        if (!voidTarget || voidingRef.current) return;
        setVoidSubmitted(true);
        setVoidServerError(null);
        if (!voidReason.trim()) return;
        if (voidNeedsHandlingNote && !voidHandlingNote.trim()) return;

        const payload = {
            reason: voidReason.trim(),
            paymentHandlingNote: voidNeedsHandlingNote ? voidHandlingNote.trim() : null,
        };
        voidingRef.current = true;
        setVoiding(true);
        try {
            const voided = await apiPost(`/bills/${voidTarget.id}/void`, payload);
            setVoidTarget(null);
            setBanner({
                variant: 'success',
                title: 'Bill voided',
                message: `${voided.tenantName}'s ${formatBillingMonth(voided.billingMonth)} bill has been voided.`,
            });
            triggerStampPulse(voided.id);
            setRefreshTick((t) => t + 1);
            if (detailBillId === voided.id) {
                void loadBillDetail(voided.id);
            }
        } catch (err) {
            setVoidServerError(extractApiErrorMessage(err, 'Could not void bill.'));
        } finally {
            voidingRef.current = false;
            setVoiding(false);
        }
    };

    // Delete bill handler
    const handleConfirmDelete = async () => {
        if (!deleteTarget) return;
        setDeleting(true);
        try {
            await apiDelete(`/bills/${deleteTarget.id}`);
            const deletedId = deleteTarget.id;
            const label = `${deleteTarget.tenantName} (${formatBillingMonth(deleteTarget.billingMonth)})`;
            setDeleteTarget(null);
            if (detailBillId === deletedId) {
                closeBillDetail();
            }
            setBanner({
                variant: 'success',
                title: 'Bill deleted',
                message: `Removed unpaid bill for ${label}.`,
            });
            setRefreshTick((t) => t + 1);
        } catch (err) {
            setDeleteTarget(null);
            setBanner({
                variant: 'error',
                title: 'Cannot delete bill',
                message: extractApiErrorMessage(err, 'Could not delete bill.'),
            });
        } finally {
            setDeleting(false);
        }
    };

    // Quick Record Payment modal handlers
    const openQuickPayModal = (bill) => {
        quickPayIdemKeyRef.current = createIdempotencyKey();
        setQuickPayTarget(bill);
        setQuickPayForm({
            amount: toMoneyInput(bill.balanceAmount),
            method: 'CASH',
            referenceNumber: '',
            paymentDate: getTodayPhIso(),
            notes: '',
        });
        setQuickPayTouched({});
        setQuickPaySubmitted(false);
        setQuickPayServerError(null);
        setQuickPayFieldErrors({});
        setQuickPayRefVerify({ checking: false, duplicate: false });
    };

    const closeQuickPayModal = () => {
        if (savingQuickPay || savingQuickPayRef.current) return;
        setQuickPayTarget(null);
    };

    const liveQuickPayErrors = useMemo(
        () =>
            quickPayTarget
                ? validateQuickPayment(quickPayForm, Number(quickPayTarget.balanceAmount))
                : {},
        [quickPayForm, quickPayTarget]
    );

    const handleQuickPaySubmit = async (e) => {
        e.preventDefault();
        if (!quickPayTarget || savingQuickPayRef.current) return;
        setQuickPaySubmitted(true);
        setQuickPayServerError(null);
        setQuickPayFieldErrors({});
        const errs = validateQuickPayment(quickPayForm, Number(quickPayTarget.balanceAmount));
        if (Object.keys(errs).length > 0) return;
        if (quickPayForm.method !== 'CASH' && quickPayRefVerify.duplicate) return;

        const amount = parseRequiredMoney(quickPayForm.amount);
        const payload = {
            billId: quickPayTarget.id,
            amount,
            method: quickPayForm.method,
            referenceNumber:
                quickPayForm.method === 'CASH' ? null : quickPayForm.referenceNumber.trim() || null,
            paymentDate: quickPayForm.paymentDate,
            notes: quickPayForm.notes.trim() || null,
        };
        const idemKey = quickPayIdemKeyRef.current || createIdempotencyKey();
        quickPayIdemKeyRef.current = idemKey;

        savingQuickPayRef.current = true;
        setSavingQuickPay(true);
        try {
            const created = await apiPost('/payments', payload, {
                headers: { 'Idempotency-Key': idemKey },
            });
            const targetId = quickPayTarget.id;
            setQuickPayTarget(null);
            setBanner({
                variant: 'success',
                title: 'Payment recorded',
                message: `Receipt ${created.receiptNumber} · ${formatPeso(created.amount)} received from ${created.tenantName}.`,
                receiptId: created.id,
            });
            triggerStampPulse(targetId);
            setRefreshTick((t) => t + 1);
            if (detailBillId === targetId) {
                void loadBillDetail(targetId);
            }
        } catch (err) {
            setQuickPayServerError(extractApiErrorMessage(err, 'Could not record payment.'));
            setQuickPayFieldErrors(extractFieldErrors(err));
        } finally {
            savingQuickPayRef.current = false;
            setSavingQuickPay(false);
        }
    };

    const activeTenants = useMemo(() => tenants.filter((t) => t.status === 'ACTIVE'), [tenants]);
    const movedOutTenants = useMemo(() => tenants.filter((t) => t.status !== 'ACTIVE'), [tenants]);
    const bills = billsPage?.content ?? [];
    const otherAmountNumeric = parseMoney(billForm.otherChargesAmount) ?? 0;

    const detailElecMeterLine = detailData
        ? formatMeterReadingLine(
              detailData.electricityPrevReading,
              detailData.electricityCurrReading,
              detailData.electricityRate,
              detailData.electricityConsumption,
              'kWh'
          )
        : null;
    const detailWaterMeterLine = detailData
        ? formatMeterReadingLine(
              detailData.waterPrevReading,
              detailData.waterCurrReading,
              detailData.waterRate,
              detailData.waterConsumption,
              'm³'
          )
        : null;

    return (
        <AppShell
            title="Billing"
            subtitle="Monthly rent and utility bills for every tenant"
            headerActions={
                <div className="button-row">
                    <button
                        type="button"
                        className="btn btn-sm btn-secondary money-touch-target"
                        onClick={handleExportCsv}
                        disabled={exportingCsv}
                    >
                        <Download size={15} aria-hidden="true" />
                        <span>{exportingCsv ? 'Exporting…' : 'Export CSV'}</span>
                    </button>
                    <button
                        type="button"
                        className="btn btn-sm btn-secondary money-touch-target"
                        onClick={openBulkModal}
                    >
                        <CalendarPlus size={15} aria-hidden="true" />
                        <span>Generate monthly bills</span>
                    </button>
                    <button
                        type="button"
                        className="btn btn-sm btn-primary money-touch-target"
                        onClick={openCreateModal}
                    >
                        <Plus size={15} aria-hidden="true" />
                        <span>Create bill</span>
                    </button>
                </div>
            }
        >
            {banner && (
                <AlertBanner
                    variant={banner.variant}
                    title={banner.title}
                    message={banner.message}
                    primaryAction={
                        banner.receiptId
                            ? {
                                  label: 'View receipt',
                                  onClick: () => navigate(`/payments/${banner.receiptId}/receipt`),
                              }
                            : undefined
                    }
                    onDismiss={() => setBanner(null)}
                />
            )}

            {loadError && (
                <AlertBanner
                    variant="error"
                    title="Could not load bills"
                    message={loadError}
                    primaryAction={{
                        label: 'Try again',
                        onClick: () => setRefreshTick((t) => t + 1),
                    }}
                />
            )}

            {/* Search & Filters */}
            <form className="filter-bar" onSubmit={handleSearchSubmit}>
                <div className="filter-field" style={{ flex: '2 1 220px' }}>
                    <label htmlFor={searchId}>Search</label>
                    <div style={{ display: 'flex', gap: 'var(--space-2)' }}>
                        <input
                            id={searchId}
                            type="search"
                            className="form-input"
                            placeholder="Tenant, room, month, or notes"
                            value={searchInput}
                            onChange={(e) => setSearchInput(e.target.value)}
                        />
                        <button type="submit" className="btn btn-secondary" aria-label="Search bills">
                            <Search size={16} aria-hidden="true" />
                        </button>
                    </div>
                </div>

                <div className="filter-field">
                    <label htmlFor={filterTenantId}>Tenant</label>
                    <select
                        id={filterTenantId}
                        className="form-select"
                        value={tenantFilter}
                        onChange={(e) => {
                            setTenantFilter(e.target.value);
                            setPage(0);
                        }}
                    >
                        <option value="">All tenants</option>
                        {tenants.map((t) => (
                            <option key={t.id} value={t.id}>
                                {t.fullName}
                                {t.roomNumber ? ` (Room ${t.roomNumber})` : ''}
                            </option>
                        ))}
                    </select>
                </div>

                <div className="filter-field">
                    <label htmlFor={filterStatusId}>Status</label>
                    <select
                        id={filterStatusId}
                        className="form-select"
                        value={statusFilter}
                        onChange={(e) => {
                            setStatusFilter(e.target.value);
                            setPage(0);
                        }}
                    >
                        <option value="">All statuses</option>
                        <option value="UNPAID">Unpaid</option>
                        <option value="PARTIAL">Partial</option>
                        <option value="PAID">Paid</option>
                        <option value="VOIDED">Voided</option>
                    </select>
                </div>

                <div className="filter-field">
                    <label htmlFor={filterMonthId}>Billing month</label>
                    <input
                        id={filterMonthId}
                        type="month"
                        className="form-input"
                        value={monthFilter}
                        onChange={(e) => {
                            setMonthFilter(e.target.value);
                            setPage(0);
                        }}
                    />
                </div>

                {hasActiveFilters && (
                    <div style={{ display: 'flex', alignItems: 'flex-end' }}>
                        <button type="button" className="btn btn-secondary" onClick={clearFilters}>
                            <RotateCcw size={15} aria-hidden="true" />
                            <span>Clear</span>
                        </button>
                    </div>
                )}
            </form>

            {billsPage && (
                <div className="ledger-toolbar-row">
                    <p className="ledger-summary-line">
                        <strong>{billsPage.totalElements}</strong>{' '}
                        {billsPage.totalElements === 1 ? 'bill' : 'bills'} found
                        {monthFilter ? ` for ${formatBillingMonth(monthFilter)}` : ''}
                    </p>
                </div>
            )}

            {loading && !billsPage ? (
                <LoadingState label="Loading billing ledger" />
            ) : bills.length === 0 ? (
                loadError ? null : (
                    <EmptyState
                        title={hasActiveFilters ? 'No matching bills' : 'No bills yet'}
                        description={
                            hasActiveFilters
                                ? 'Try a different name or clear the filters.'
                                : 'Bills you create for tenants will be listed here.'
                        }
                        action={
                            hasActiveFilters ? (
                                <button
                                    type="button"
                                    className="btn btn-secondary"
                                    onClick={clearFilters}
                                >
                                    Clear filters
                                </button>
                            ) : undefined
                        }
                    />
                )
            ) : (
                <>
                    <ResponsiveTable caption="Monthly tenant bills">
                        <thead>
                            <tr>
                                <th scope="col">Tenant</th>
                                <th scope="col">Room</th>
                                <th scope="col">Billing month</th>
                                <th scope="col">Due date</th>
                                <th scope="col" className="col-num">
                                    Total
                                </th>
                                <th scope="col" className="col-num">
                                    Paid
                                </th>
                                <th scope="col" className="col-num">
                                    Balance
                                </th>
                                <th scope="col">Status</th>
                                <th scope="col" className="col-actions">
                                    Actions
                                </th>
                            </tr>
                        </thead>
                        <tbody>
                            {bills.map((bill) => {
                                const canRecordPayment =
                                    bill.status === 'UNPAID' || bill.status === 'PARTIAL';
                                const canEditOrVoid = isLandlord && bill.status !== 'VOIDED';
                                const canDelete =
                                    isLandlord &&
                                    bill.status === 'UNPAID' &&
                                    bill.paymentCount === 0;
                                return (
                                    <tr key={bill.id}>
                                        <td data-label="Tenant">
                                            <strong>{bill.tenantName}</strong>
                                        </td>
                                        <td data-label="Room">
                                            {bill.roomNumber ? (
                                                <KeyTag
                                                    roomNumber={bill.roomNumber}
                                                    status={safeRoomStatus(bill.roomStatus)}
                                                    size="sm"
                                                />
                                            ) : (
                                                <span className="text-muted">—</span>
                                            )}
                                        </td>
                                        <td data-label="Billing month">
                                            <strong>
                                                {formatBillingMonth(bill.billingMonth, true)}
                                            </strong>
                                        </td>
                                        <td data-label="Due date" className="col-date">
                                            <div>{formatPhDate(bill.dueDate)}</div>
                                            {bill.overdue && (
                                                <div
                                                    className="text-sm tabular-nums"
                                                    style={{
                                                        color: 'var(--color-stamp-red)',
                                                        fontWeight: 600,
                                                    }}
                                                >
                                                    {bill.daysOverdue}d overdue
                                                </div>
                                            )}
                                        </td>
                                        <td data-label="Total" className="col-num">
                                            <PesoAmount amount={bill.totalAmount} />
                                        </td>
                                        <td data-label="Paid" className="col-num">
                                            <PesoAmount amount={bill.paidAmount} />
                                        </td>
                                        <td data-label="Balance" className="col-num">
                                            <PesoAmount amount={bill.balanceAmount} />
                                        </td>
                                        <td data-label="Status">
                                            <div
                                                style={{
                                                    display: 'inline-flex',
                                                    flexWrap: 'wrap',
                                                    gap: '4px',
                                                    alignItems: 'center',
                                                }}
                                            >
                                                <StatusChip
                                                    status={bill.status}
                                                    stampPulse={pulsedBillId === bill.id}
                                                />
                                                {bill.overdue && <StatusChip status="OVERDUE" />}
                                            </div>
                                        </td>
                                        <td data-label="Actions" className="col-actions">
                                            <div className="row-actions">
                                                <button
                                                    type="button"
                                                    className="btn btn-sm btn-secondary"
                                                    onClick={() => openBillDetail(bill.id)}
                                                >
                                                    <Eye size={14} aria-hidden="true" />
                                                    <span>View</span>
                                                </button>
                                                {canRecordPayment && (
                                                    <button
                                                        type="button"
                                                        className="btn btn-sm btn-primary"
                                                        onClick={() => openQuickPayModal(bill)}
                                                    >
                                                        <CreditCard size={14} aria-hidden="true" />
                                                        <span>Record payment</span>
                                                    </button>
                                                )}
                                                {canEditOrVoid && (
                                                    <>
                                                        <button
                                                            type="button"
                                                            className="btn btn-sm btn-secondary"
                                                            onClick={() => openEditModal(bill)}
                                                            aria-label={`Edit bill for ${bill.tenantName}`}
                                                        >
                                                            <Pencil size={14} aria-hidden="true" />
                                                            <span>Edit</span>
                                                        </button>
                                                        <button
                                                            type="button"
                                                            className="btn btn-sm btn-danger-outline"
                                                            onClick={() => openVoidModal(bill)}
                                                            aria-label={`Void bill for ${bill.tenantName}`}
                                                        >
                                                            <Ban size={14} aria-hidden="true" />
                                                            <span>Void</span>
                                                        </button>
                                                    </>
                                                )}
                                                {canDelete && (
                                                    <button
                                                        type="button"
                                                        className="btn btn-sm btn-danger-outline"
                                                        onClick={() => setDeleteTarget(bill)}
                                                        aria-label={`Delete bill for ${bill.tenantName}`}
                                                    >
                                                        <Trash2 size={14} aria-hidden="true" />
                                                        <span>Delete</span>
                                                    </button>
                                                )}
                                            </div>
                                        </td>
                                    </tr>
                                );
                            })}
                        </tbody>
                    </ResponsiveTable>

                    {billsPage && (
                        <Pagination
                            page={billsPage.page}
                            totalPages={billsPage.totalPages}
                            totalElements={billsPage.totalElements}
                            size={billsPage.size}
                            onPageChange={(nextPage) => setPage(nextPage)}
                        />
                    )}
                </>
            )}

            {/* Generate Monthly Bills Modal */}
            <ModalDialog
                open={bulkOpen}
                onClose={closeBulkModal}
                title="Generate monthly bills"
                description="Review active tenants, enter electricity or water shares, and create bills together."
                size="lg"
                className="modal-dialog--bulk"
                lightDismiss={!savingBulk}
                busy={savingBulk}
            >
                <form onSubmit={handleBulkSubmit} noValidate>
                    {bulkSubmitError && (
                        <div style={{ marginBlockEnd: 'var(--space-3)' }}>
                            <AlertBanner
                                variant="error"
                                title="Could not generate bills"
                                message={bulkSubmitError}
                            />
                        </div>
                    )}

                    <div className="form-grid" style={{ marginBlockEnd: 'var(--space-3)' }}>
                        <FormField id={bulkMonthId} label="Billing month" required>
                            {(fieldProps) => (
                                <input
                                    {...fieldProps}
                                    type="month"
                                    className="form-input tabular-nums"
                                    value={bulkMonth}
                                    onChange={(e) => {
                                        const nextMonth = e.target.value;
                                        setBulkMonth(nextMonth);
                                        const nextDue = /^\d{4}-(0[1-9]|1[0-2])$/.test(nextMonth)
                                            ? getDefaultDueDateForMonth(
                                                  nextMonth,
                                                  billingDefaults.billDueDay
                                              )
                                            : bulkDueDate;
                                        setBulkDueDate(nextDue);
                                        if (/^\d{4}-(0[1-9]|1[0-2])$/.test(nextMonth)) {
                                            void fetchBulkPreview(nextMonth, nextDue);
                                        }
                                    }}
                                    disabled={savingBulk}
                                    required
                                />
                            )}
                        </FormField>

                        <FormField id={bulkDueDateId} label="Due date" required>
                            {(fieldProps) => (
                                <input
                                    {...fieldProps}
                                    type="date"
                                    className="form-input tabular-nums"
                                    value={bulkDueDate}
                                    onChange={(e) => {
                                        setBulkDueDate(e.target.value);
                                        setBulkSubmitError(null);
                                    }}
                                    disabled={savingBulk}
                                    required
                                />
                            )}
                        </FormField>
                    </div>

                    {bulkLoadError && (
                        <div style={{ marginBlockEnd: 'var(--space-3)' }}>
                            <AlertBanner
                                variant="error"
                                title="Preview unavailable"
                                message={bulkLoadError}
                                primaryAction={{
                                    label: 'Try again',
                                    onClick: () => void fetchBulkPreview(bulkMonth, bulkDueDate),
                                }}
                            />
                        </div>
                    )}

                    {bulkLoading ? (
                        <LoadingState label="Checking active tenants for this month" />
                    ) : bulkPreview ? (
                        <div style={{ display: 'flex', flexDirection: 'column', gap: 'var(--space-3)' }}>
                            <div
                                style={{
                                    display: 'flex',
                                    flexWrap: 'wrap',
                                    alignItems: 'center',
                                    justifyContent: 'space-between',
                                    gap: 'var(--space-2)',
                                }}
                            >
                                <p className="text-sm text-muted" style={{ margin: 0 }}>
                                    <strong>{bulkPreview.eligibleCount}</strong> eligible ·{' '}
                                    <strong>{bulkPreview.skippedCount}</strong> skipped for{' '}
                                    {formatBillingMonth(bulkPreview.billingMonth)}
                                </p>
                                {isLandlord && (
                                    <Link to="/settings" className="text-xs">
                                        Configure default rates in Settings
                                    </Link>
                                )}
                            </div>

                            {(bulkPreview.items ?? []).length > 0 && (
                                <div className="bulk-mode-bar">
                                    <div>
                                        <div
                                            className="text-xs text-muted"
                                            style={{ fontWeight: 600, marginBlockEnd: '4px' }}
                                        >
                                            Utilities calculation
                                        </div>
                                        <div
                                            className="bulk-mode-toggle"
                                            role="group"
                                            aria-label="Utilities calculation mode"
                                        >
                                            <button
                                                type="button"
                                                className={`btn btn-sm ${
                                                    bulkUtilityMode === 'fixed'
                                                        ? 'btn-primary'
                                                        : 'btn-secondary'
                                                }`}
                                                aria-pressed={bulkUtilityMode === 'fixed'}
                                                onClick={() => {
                                                    setBulkUtilityMode('fixed');
                                                    setBulkSubmitError(null);
                                                }}
                                                disabled={savingBulk}
                                            >
                                                Fixed amounts
                                            </button>
                                            <button
                                                type="button"
                                                className={`btn btn-sm ${
                                                    bulkUtilityMode === 'meter'
                                                        ? 'btn-primary'
                                                        : 'btn-secondary'
                                                }`}
                                                aria-pressed={bulkUtilityMode === 'meter'}
                                                onClick={() => {
                                                    setBulkUtilityMode('meter');
                                                    setBulkSubmitError(null);
                                                }}
                                                disabled={savingBulk}
                                            >
                                                Meter readings
                                            </button>
                                        </div>
                                    </div>

                                    {bulkUtilityMode === 'meter' && (
                                        <div className="bulk-rates-bar">
                                            <div className="bulk-rate-field">
                                                <label htmlFor={bulkElecRateId}>
                                                    Electric rate (₱/kWh)
                                                </label>
                                                <input
                                                    id={bulkElecRateId}
                                                    type="number"
                                                    inputMode="decimal"
                                                    step="0.0001"
                                                    min="0.01"
                                                    className="bulk-bill-input"
                                                    value={bulkElecRate}
                                                    onChange={(e) => {
                                                        setBulkElecRate(e.target.value);
                                                        setBulkSubmitError(null);
                                                    }}
                                                    disabled={savingBulk}
                                                />
                                            </div>
                                            <div className="bulk-rate-field">
                                                <label htmlFor={bulkWaterRateId}>
                                                    Water rate (₱/m³)
                                                </label>
                                                <input
                                                    id={bulkWaterRateId}
                                                    type="number"
                                                    inputMode="decimal"
                                                    step="0.0001"
                                                    min="0.01"
                                                    className="bulk-bill-input"
                                                    value={bulkWaterRate}
                                                    onChange={(e) => {
                                                        setBulkWaterRate(e.target.value);
                                                        setBulkSubmitError(null);
                                                    }}
                                                    disabled={savingBulk}
                                                />
                                            </div>
                                        </div>
                                    )}
                                </div>
                            )}

                            {(bulkPreview.items ?? []).length === 0 ? (
                                <EmptyState
                                    title="No active tenants found"
                                    description="Assign active tenants to rooms before generating monthly bills."
                                />
                            ) : (
                                <ResponsiveTable
                                    caption="Monthly bill generation preview"
                                    className="bulk-bill-table"
                                >
                                    <thead>
                                        <tr>
                                            <th scope="col" style={{ width: '40px' }}>
                                                <input
                                                    type="checkbox"
                                                    className="bulk-check"
                                                    aria-label="Select all eligible tenants"
                                                    checked={allEligibleSelected}
                                                    onChange={(e) =>
                                                        toggleSelectAllBulk(e.target.checked)
                                                    }
                                                    disabled={
                                                        savingBulk || eligibleBulkItems.length === 0
                                                    }
                                                />
                                            </th>
                                            <th scope="col">Tenant</th>
                                            <th scope="col">Room</th>
                                            <th scope="col" className="col-num">
                                                Rent (₱)
                                            </th>
                                            <th scope="col" className="col-num">
                                                {bulkUtilityMode === 'meter'
                                                    ? 'Electricity (kWh)'
                                                    : 'Electric (₱)'}
                                            </th>
                                            <th scope="col" className="col-num">
                                                {bulkUtilityMode === 'meter'
                                                    ? 'Water (m³)'
                                                    : 'Water (₱)'}
                                            </th>
                                            <th scope="col" className="col-num">
                                                Other (₱)
                                            </th>
                                            <th scope="col" className="col-num">
                                                Total
                                            </th>
                                        </tr>
                                    </thead>
                                    <tbody>
                                        {bulkPreview.items.map((item) => {
                                            const row = bulkRows[item.tenantId] ?? {
                                                selected: false,
                                                rentAmount: toMoneyInput(item.suggestedRent ?? 0),
                                                electricityAmount: '0.00',
                                                electricityPrevReading: '',
                                                electricityCurrReading: '',
                                                waterAmount: '0.00',
                                                waterPrevReading: '',
                                                waterCurrReading: '',
                                                otherChargesAmount: '0.00',
                                                otherChargesDescription: '',
                                            };
                                            const elCell = computeBulkUtilityCell({
                                                mode: bulkUtilityMode,
                                                fixedStr: row.electricityAmount,
                                                prevStr: row.electricityPrevReading,
                                                currStr: row.electricityCurrReading,
                                                lastReading: item.lastElectricityReading,
                                                rateStr: bulkElecRate,
                                            });
                                            const wCell = computeBulkUtilityCell({
                                                mode: bulkUtilityMode,
                                                fixedStr: row.waterAmount,
                                                prevStr: row.waterPrevReading,
                                                currStr: row.waterCurrReading,
                                                lastReading: item.lastWaterReading,
                                                rateStr: bulkWaterRate,
                                            });
                                            const rowOther =
                                                parseMoney(row.otherChargesAmount) ?? 0;
                                            const rowTotal = item.eligible
                                                ? Math.max(
                                                      0,
                                                      Math.round(
                                                          ((parseMoney(row.rentAmount) ?? 0) +
                                                              (elCell.amount ?? 0) +
                                                              (wCell.amount ?? 0) +
                                                              rowOther) *
                                                              100
                                                      ) / 100
                                                  )
                                                : 0;
                                            const rowDisabled =
                                                savingBulk || !item.eligible || !row.selected;

                                            return (
                                                <tr
                                                    key={item.tenantId}
                                                    className={
                                                        item.eligible ? undefined : 'bulk-row-skipped'
                                                    }
                                                >
                                                    <td data-label="Select">
                                                        <input
                                                            type="checkbox"
                                                            className="bulk-check"
                                                            aria-label={`Include ${item.tenantName}`}
                                                            checked={Boolean(
                                                                item.eligible && row.selected
                                                            )}
                                                            onChange={(e) =>
                                                                updateBulkRow(item.tenantId, {
                                                                    selected: e.target.checked,
                                                                })
                                                            }
                                                            disabled={savingBulk || !item.eligible}
                                                        />
                                                    </td>
                                                    <td data-label="Tenant">
                                                        <div className="bulk-tenant-cell">
                                                            <strong>{item.tenantName}</strong>
                                                            {item.eligible && item.formula ? (
                                                                <span className="text-xs text-muted tabular-nums">
                                                                    {item.formula}
                                                                </span>
                                                            ) : null}
                                                            {!item.eligible && item.skipReason ? (
                                                                <StatusChip
                                                                    status="WARNING"
                                                                    label={item.skipReason}
                                                                />
                                                            ) : null}
                                                        </div>
                                                    </td>
                                                    <td data-label="Room">
                                                        {item.roomNumber ? (
                                                            <KeyTag
                                                                roomNumber={item.roomNumber}
                                                                status={safeRoomStatus(
                                                                    item.roomStatus
                                                                )}
                                                                size="sm"
                                                            />
                                                        ) : (
                                                            <span className="text-muted">—</span>
                                                        )}
                                                    </td>
                                                    <td data-label="Rent (₱)" className="col-num">
                                                        {item.eligible ? (
                                                            <input
                                                                type="number"
                                                                inputMode="decimal"
                                                                step="0.01"
                                                                min="0"
                                                                className="bulk-bill-input"
                                                                aria-label={`Rent for ${item.tenantName}`}
                                                                value={row.rentAmount}
                                                                onChange={(e) =>
                                                                    updateBulkRow(item.tenantId, {
                                                                        rentAmount: e.target.value,
                                                                    })
                                                                }
                                                                disabled={rowDisabled}
                                                            />
                                                        ) : (
                                                            <span className="text-muted">—</span>
                                                        )}
                                                    </td>
                                                    <td
                                                        data-label={
                                                            bulkUtilityMode === 'meter'
                                                                ? 'Electricity (kWh)'
                                                                : 'Electric (₱)'
                                                        }
                                                        className="col-num"
                                                    >
                                                        {!item.eligible ? (
                                                            <span className="text-muted">—</span>
                                                        ) : bulkUtilityMode === 'fixed' ? (
                                                            <input
                                                                type="number"
                                                                inputMode="decimal"
                                                                step="0.01"
                                                                min="0"
                                                                className="bulk-bill-input"
                                                                aria-label={`Electricity for ${item.tenantName}`}
                                                                value={row.electricityAmount}
                                                                onChange={(e) =>
                                                                    updateBulkRow(item.tenantId, {
                                                                        electricityAmount:
                                                                            e.target.value,
                                                                    })
                                                                }
                                                                disabled={rowDisabled}
                                                            />
                                                        ) : (
                                                            <div className="bulk-meter-cell">
                                                                <div className="bulk-meter-inputs">
                                                                    <div className="bulk-meter-pair">
                                                                        <span className="bulk-meter-pair-label">
                                                                            Prev
                                                                        </span>
                                                                        <input
                                                                            type="number"
                                                                            inputMode="decimal"
                                                                            step="0.01"
                                                                            min="0"
                                                                            className="bulk-bill-input bulk-meter-input"
                                                                            placeholder="0.00"
                                                                            aria-label={`Previous electricity reading for ${item.tenantName}`}
                                                                            value={
                                                                                row.electricityPrevReading
                                                                            }
                                                                            onChange={(e) =>
                                                                                updateBulkRow(
                                                                                    item.tenantId,
                                                                                    {
                                                                                        electricityPrevReading:
                                                                                            e.target
                                                                                                .value,
                                                                                    }
                                                                                )
                                                                            }
                                                                            disabled={rowDisabled}
                                                                        />
                                                                    </div>
                                                                    <div className="bulk-meter-pair">
                                                                        <span className="bulk-meter-pair-label">
                                                                            Curr
                                                                        </span>
                                                                        <input
                                                                            type="number"
                                                                            inputMode="decimal"
                                                                            step="0.01"
                                                                            min="0"
                                                                            className="bulk-bill-input bulk-meter-input"
                                                                            placeholder="Curr"
                                                                            aria-label={`Current electricity reading for ${item.tenantName}`}
                                                                            value={
                                                                                row.electricityCurrReading
                                                                            }
                                                                            onChange={(e) =>
                                                                                updateBulkRow(
                                                                                    item.tenantId,
                                                                                    {
                                                                                        electricityCurrReading:
                                                                                            e.target
                                                                                                .value,
                                                                                    }
                                                                                )
                                                                            }
                                                                            disabled={rowDisabled}
                                                                        />
                                                                    </div>
                                                                </div>
                                                                {!elCell.valid ? (
                                                                    <span className="bulk-meter-calc bulk-meter-calc--error">
                                                                        {elCell.error}
                                                                    </span>
                                                                ) : elCell.hasMeter ? (
                                                                    <span className="bulk-meter-calc">
                                                                        {elCell.consumption.toFixed(
                                                                            2
                                                                        )}{' '}
                                                                        kWh ·{' '}
                                                                        <strong>
                                                                            <PesoAmount
                                                                                amount={
                                                                                    elCell.amount
                                                                                }
                                                                            />
                                                                        </strong>
                                                                    </span>
                                                                ) : (
                                                                    <span className="bulk-meter-calc">
                                                                        ₱0.00
                                                                    </span>
                                                                )}
                                                            </div>
                                                        )}
                                                    </td>
                                                    <td
                                                        data-label={
                                                            bulkUtilityMode === 'meter'
                                                                ? 'Water (m³)'
                                                                : 'Water (₱)'
                                                        }
                                                        className="col-num"
                                                    >
                                                        {!item.eligible ? (
                                                            <span className="text-muted">—</span>
                                                        ) : bulkUtilityMode === 'fixed' ? (
                                                            <input
                                                                type="number"
                                                                inputMode="decimal"
                                                                step="0.01"
                                                                min="0"
                                                                className="bulk-bill-input"
                                                                aria-label={`Water for ${item.tenantName}`}
                                                                value={row.waterAmount}
                                                                onChange={(e) =>
                                                                    updateBulkRow(item.tenantId, {
                                                                        waterAmount: e.target.value,
                                                                    })
                                                                }
                                                                disabled={rowDisabled}
                                                            />
                                                        ) : (
                                                            <div className="bulk-meter-cell">
                                                                <div className="bulk-meter-inputs">
                                                                    <div className="bulk-meter-pair">
                                                                        <span className="bulk-meter-pair-label">
                                                                            Prev
                                                                        </span>
                                                                        <input
                                                                            type="number"
                                                                            inputMode="decimal"
                                                                            step="0.01"
                                                                            min="0"
                                                                            className="bulk-bill-input bulk-meter-input"
                                                                            placeholder="0.00"
                                                                            aria-label={`Previous water reading for ${item.tenantName}`}
                                                                            value={
                                                                                row.waterPrevReading
                                                                            }
                                                                            onChange={(e) =>
                                                                                updateBulkRow(
                                                                                    item.tenantId,
                                                                                    {
                                                                                        waterPrevReading:
                                                                                            e.target
                                                                                                .value,
                                                                                    }
                                                                                )
                                                                            }
                                                                            disabled={rowDisabled}
                                                                        />
                                                                    </div>
                                                                    <div className="bulk-meter-pair">
                                                                        <span className="bulk-meter-pair-label">
                                                                            Curr
                                                                        </span>
                                                                        <input
                                                                            type="number"
                                                                            inputMode="decimal"
                                                                            step="0.01"
                                                                            min="0"
                                                                            className="bulk-bill-input bulk-meter-input"
                                                                            placeholder="Curr"
                                                                            aria-label={`Current water reading for ${item.tenantName}`}
                                                                            value={
                                                                                row.waterCurrReading
                                                                            }
                                                                            onChange={(e) =>
                                                                                updateBulkRow(
                                                                                    item.tenantId,
                                                                                    {
                                                                                        waterCurrReading:
                                                                                            e.target
                                                                                                .value,
                                                                                    }
                                                                                )
                                                                            }
                                                                            disabled={rowDisabled}
                                                                        />
                                                                    </div>
                                                                </div>
                                                                {!wCell.valid ? (
                                                                    <span className="bulk-meter-calc bulk-meter-calc--error">
                                                                        {wCell.error}
                                                                    </span>
                                                                ) : wCell.hasMeter ? (
                                                                    <span className="bulk-meter-calc">
                                                                        {wCell.consumption.toFixed(
                                                                            2
                                                                        )}{' '}
                                                                        m³ ·{' '}
                                                                        <strong>
                                                                            <PesoAmount
                                                                                amount={
                                                                                    wCell.amount
                                                                                }
                                                                            />
                                                                        </strong>
                                                                    </span>
                                                                ) : (
                                                                    <span className="bulk-meter-calc">
                                                                        ₱0.00
                                                                    </span>
                                                                )}
                                                            </div>
                                                        )}
                                                    </td>
                                                    <td data-label="Other (₱)" className="col-num">
                                                        {item.eligible ? (
                                                            <div
                                                                style={{
                                                                    display: 'flex',
                                                                    flexDirection: 'column',
                                                                    alignItems: 'flex-end',
                                                                    gap: '4px',
                                                                }}
                                                            >
                                                                <input
                                                                    type="number"
                                                                    inputMode="decimal"
                                                                    step="0.01"
                                                                    min="0"
                                                                    className="bulk-bill-input"
                                                                    aria-label={`Other charges for ${item.tenantName}`}
                                                                    value={row.otherChargesAmount}
                                                                    onChange={(e) =>
                                                                        updateBulkRow(
                                                                            item.tenantId,
                                                                            {
                                                                                otherChargesAmount:
                                                                                    e.target.value,
                                                                            }
                                                                        )
                                                                    }
                                                                    disabled={rowDisabled}
                                                                />
                                                                {rowOther > 0 && row.selected && (
                                                                    <input
                                                                        type="text"
                                                                        className="form-input"
                                                                        style={{
                                                                            minHeight: '32px',
                                                                            padding: '4px 8px',
                                                                            fontSize:
                                                                                'var(--text-xs)',
                                                                            maxWidth: '140px',
                                                                        }}
                                                                        placeholder="Description"
                                                                        aria-label={`Other charges description for ${item.tenantName}`}
                                                                        value={
                                                                            row.otherChargesDescription
                                                                        }
                                                                        onChange={(e) =>
                                                                            updateBulkRow(
                                                                                item.tenantId,
                                                                                {
                                                                                    otherChargesDescription:
                                                                                        e.target
                                                                                            .value,
                                                                                }
                                                                            )
                                                                        }
                                                                        disabled={rowDisabled}
                                                                    />
                                                                )}
                                                            </div>
                                                        ) : (
                                                            <span className="text-muted">—</span>
                                                        )}
                                                    </td>
                                                    <td data-label="Total" className="col-num">
                                                        {item.eligible ? (
                                                            <strong>
                                                                <PesoAmount amount={rowTotal} />
                                                            </strong>
                                                        ) : (
                                                            <span className="text-muted">—</span>
                                                        )}
                                                    </td>
                                                </tr>
                                            );
                                        })}
                                    </tbody>
                                </ResponsiveTable>
                            )}

                            <div className="bulk-grand-total">
                                <span>
                                    Selected:{' '}
                                    <strong>
                                        {bulkTotals.selectedCount}{' '}
                                        {bulkTotals.selectedCount === 1 ? 'bill' : 'bills'}
                                    </strong>
                                </span>
                                <span style={{ fontSize: 'var(--text-md)', fontWeight: 700 }}>
                                    Grand total:{' '}
                                    <PesoAmount amount={bulkTotals.grandTotal} />
                                </span>
                            </div>
                        </div>
                    ) : null}

                    <div
                        className="button-row button-row--end"
                        style={{ marginBlockStart: 'var(--space-4)' }}
                    >
                        <button
                            type="button"
                            className="btn btn-secondary"
                            onClick={closeBulkModal}
                            disabled={savingBulk}
                        >
                            Cancel
                        </button>
                        <button
                            type="submit"
                            className="btn btn-primary"
                            disabled={
                                savingBulk || bulkLoading || bulkTotals.selectedCount === 0
                            }
                        >
                            <CalendarPlus size={15} aria-hidden="true" />
                            <span>
                                {savingBulk
                                    ? 'Generating…'
                                    : `Generate ${bulkTotals.selectedCount} ${
                                          bulkTotals.selectedCount === 1 ? 'bill' : 'bills'
                                      }`}
                            </span>
                        </button>
                    </div>
                </form>
            </ModalDialog>

            {/* Create / Edit Bill Modal */}
            <ModalDialog
                open={billModalMode !== null}
                onClose={closeBillModal}
                title={billModalMode === 'edit' ? 'Edit bill' : 'Create bill'}
                description={
                    billModalMode === 'edit' && editingBill
                        ? `${editingBill.tenantName} · ${formatBillingMonth(editingBill.billingMonth)}`
                        : 'Select a tenant to calculate suggested room rent, then adjust charges as needed.'
                }
                size="md"
                lightDismiss={!savingBill}
                busy={savingBill}
            >
                <form onSubmit={handleBillSubmit} noValidate>
                    {billServerError && (
                        <div style={{ marginBlockEnd: 'var(--space-3)' }}>
                            <AlertBanner
                                variant="error"
                                title="Action denied"
                                message={billServerError}
                            />
                        </div>
                    )}

                    {billModalMode === 'edit' && editingBill && (
                        <div className="audit-meta-grid">
                            <div className="audit-meta-item">
                                <span className="audit-meta-label">Tenant</span>
                                <span className="audit-meta-value">
                                    <strong>{editingBill.tenantName}</strong>
                                </span>
                            </div>
                            <div className="audit-meta-item">
                                <span className="audit-meta-label">Room</span>
                                <span className="audit-meta-value">
                                    {editingBill.roomNumber ? (
                                        <KeyTag
                                            roomNumber={editingBill.roomNumber}
                                            status={safeRoomStatus(editingBill.roomStatus)}
                                            size="sm"
                                        />
                                    ) : (
                                        '—'
                                    )}
                                </span>
                            </div>
                            <div className="audit-meta-item">
                                <span className="audit-meta-label">Billing month</span>
                                <span className="audit-meta-value">
                                    {formatBillingMonth(editingBill.billingMonth)}
                                </span>
                            </div>
                            {Number(editingBill.paidAmount) > 0 && (
                                <div className="audit-meta-item">
                                    <span className="audit-meta-label">Already paid</span>
                                    <span className="audit-meta-value">
                                        <PesoAmount amount={editingBill.paidAmount} />
                                    </span>
                                </div>
                            )}
                        </div>
                    )}

                    {billModalMode === 'create' && (
                        <div className="form-grid" style={{ marginBlockEnd: 'var(--space-3)' }}>
                            <FormField
                                id={formTenantId}
                                label="Tenant"
                                required
                                error={visibleBillError('tenantId')}
                            >
                                {(fieldProps) => (
                                    <select
                                        {...fieldProps}
                                        className="form-select"
                                        value={billForm.tenantId}
                                        onChange={(e) => {
                                            const nextId = e.target.value;
                                            setBillForm((prev) => ({ ...prev, tenantId: nextId }));
                                            setBillTouched((t) => ({ ...t, tenantId: true }));
                                            setBillServerError(null);
                                            void fetchRentSuggestion(nextId);
                                        }}
                                        disabled={savingBill}
                                        required
                                    >
                                        <option value="">Select tenant…</option>
                                        {activeTenants.length > 0 && (
                                            <optgroup label="Active tenants">
                                                {activeTenants.map((t) => (
                                                    <option key={t.id} value={t.id}>
                                                        {t.fullName}
                                                        {t.roomNumber
                                                            ? ` — Room ${t.roomNumber}`
                                                            : ' — No room'}
                                                    </option>
                                                ))}
                                            </optgroup>
                                        )}
                                        {movedOutTenants.length > 0 && (
                                            <optgroup label="Moved-out tenants">
                                                {movedOutTenants.map((t) => (
                                                    <option key={t.id} value={t.id}>
                                                        {t.fullName}
                                                        {t.roomNumber
                                                            ? ` — Room ${t.roomNumber}`
                                                            : ' — No room'}
                                                    </option>
                                                ))}
                                            </optgroup>
                                        )}
                                    </select>
                                )}
                            </FormField>

                            <FormField
                                id={formMonthId}
                                label="Billing month"
                                required
                                error={visibleBillError('billingMonth')}
                            >
                                {(fieldProps) => (
                                    <input
                                        {...fieldProps}
                                        type="month"
                                        className="form-input"
                                        value={billForm.billingMonth}
                                        onChange={(e) => {
                                            const nextMonth = e.target.value;
                                            setBillForm((prev) => ({
                                                ...prev,
                                                billingMonth: nextMonth,
                                                dueDate: /^\d{4}-(0[1-9]|1[0-2])$/.test(nextMonth)
                                                    ? getDefaultDueDateForMonth(
                                                          nextMonth,
                                                          billingDefaults.billDueDay
                                                      )
                                                    : prev.dueDate,
                                            }));
                                            setBillTouched((t) => ({ ...t, billingMonth: true }));
                                        }}
                                        disabled={savingBill}
                                        required
                                    />
                                )}
                            </FormField>
                        </div>
                    )}

                    {/* Rent Suggestion Formula Banner or DENIED Error */}
                    {billModalMode === 'create' && rentSuggestionLoading && (
                        <p
                            className="text-sm text-muted"
                            style={{ marginBlockEnd: 'var(--space-3)' }}
                        >
                            Calculating suggested room rent…
                        </p>
                    )}

                    {billModalMode === 'create' && rentSuggestionError && (
                        <div style={{ marginBlockEnd: 'var(--space-3)' }}>
                            <AlertBanner
                                variant="error"
                                title="Rent suggestion unavailable"
                                message={rentSuggestionError}
                            />
                        </div>
                    )}

                    {billModalMode === 'create' && rentSuggestion && (
                        <div
                            style={{
                                display: 'flex',
                                flexWrap: 'wrap',
                                alignItems: 'center',
                                justifyContent: 'space-between',
                                gap: 'var(--space-2)',
                                padding: 'var(--space-2) var(--space-3)',
                                marginBlockEnd: 'var(--space-3)',
                                border: '1px solid var(--color-ruled-line)',
                                borderInlineStart: '3px solid var(--color-wall-teal)',
                                borderRadius: 'var(--radius-sheet)',
                                backgroundColor: 'var(--surface-mint-subtle)',
                            }}
                        >
                            <div
                                style={{
                                    display: 'flex',
                                    flexWrap: 'wrap',
                                    alignItems: 'center',
                                    gap: 'var(--space-2)',
                                }}
                            >
                                <KeyTag
                                    roomNumber={rentSuggestion.roomNumber}
                                    status={safeRoomStatus(rentSuggestion.roomStatus)}
                                    size="sm"
                                />
                                <span className="text-sm tabular-nums">
                                    Suggested rent: <strong>{rentSuggestion.formula}</strong>
                                </span>
                            </div>
                            {billForm.rentAmount !== toMoneyInput(rentSuggestion.suggestedRent) && (
                                <button
                                    type="button"
                                    className="btn btn-sm btn-ghost"
                                    onClick={() =>
                                        setBillForm((prev) => ({
                                            ...prev,
                                            rentAmount: toMoneyInput(rentSuggestion.suggestedRent),
                                        }))
                                    }
                                >
                                    Use suggested
                                </button>
                            )}
                        </div>
                    )}

                    <div className="form-grid" style={{ marginBlockEnd: 'var(--space-3)' }}>
                        <FormField
                            id={formRentId}
                            label="Rent (₱)"
                            hint={
                                billModalMode === 'create' && rentSuggestion
                                    ? `Formula: ${rentSuggestion.formula} (editable)`
                                    : 'Monthly rent charge'
                            }
                            error={visibleBillError('rentAmount')}
                        >
                            {(fieldProps) => (
                                <input
                                    {...fieldProps}
                                    type="number"
                                    inputMode="decimal"
                                    step="0.01"
                                    min="0"
                                    className="form-input tabular-nums"
                                    value={billForm.rentAmount}
                                    onChange={(e) => {
                                        setBillForm((prev) => ({
                                            ...prev,
                                            rentAmount: e.target.value,
                                        }));
                                        setBillTouched((t) => ({ ...t, rentAmount: true }));
                                    }}
                                    disabled={savingBill}
                                />
                            )}
                        </FormField>

                        <FormField
                            id={formDueDateId}
                            label="Due date"
                            required
                            error={visibleBillError('dueDate')}
                        >
                            {(fieldProps) => (
                                <input
                                    {...fieldProps}
                                    type="date"
                                    min={
                                        /^\d{4}-(0[1-9]|1[0-2])$/.test(billForm.billingMonth.trim())
                                            ? `${billForm.billingMonth.trim()}-01`
                                            : undefined
                                    }
                                    max={getMaxDueDateForMonth(billForm.billingMonth) ?? undefined}
                                    className="form-input tabular-nums"
                                    value={billForm.dueDate}
                                    onChange={(e) => {
                                        setBillForm((prev) => ({
                                            ...prev,
                                            dueDate: e.target.value,
                                        }));
                                        setBillTouched((t) => ({ ...t, dueDate: true }));
                                    }}
                                    disabled={savingBill}
                                    required
                                />
                            )}
                        </FormField>
                    </div>

                    {/* Electricity & Water breakdown (or legacy utilities preservation when editing older bills) */}
                    {billForm.legacyUtilitiesOnly ? (
                        <div className="utility-group-box">
                            <div className="utility-group-head">
                                <span className="utility-group-title">Utilities (combined)</span>
                                <button
                                    type="button"
                                    className="btn btn-sm btn-ghost"
                                    onClick={() =>
                                        setBillForm((prev) => ({
                                            ...prev,
                                            legacyUtilitiesOnly: false,
                                            electricityAmount: toMoneyInput(prev.utilitiesAmount),
                                            waterAmount: '0.00',
                                        }))
                                    }
                                    disabled={savingBill}
                                >
                                    Split into electricity and water
                                </button>
                            </div>
                            <FormField
                                id={formUtilitiesId}
                                label="Utilities (₱)"
                                hint="Older bill recorded without separate electricity and water lines"
                                error={visibleBillError('utilitiesAmount')}
                            >
                                {(fieldProps) => (
                                    <input
                                        {...fieldProps}
                                        type="number"
                                        inputMode="decimal"
                                        step="0.01"
                                        min="0"
                                        className="form-input tabular-nums"
                                        value={billForm.utilitiesAmount}
                                        onChange={(e) => {
                                            setBillForm((prev) => ({
                                                ...prev,
                                                utilitiesAmount: e.target.value,
                                            }));
                                            setBillTouched((t) => ({
                                                ...t,
                                                utilitiesAmount: true,
                                            }));
                                        }}
                                        disabled={savingBill}
                                    />
                                )}
                            </FormField>
                        </div>
                    ) : (
                        <>
                            {/* Electricity */}
                            <div className="utility-group-box">
                                <div className="utility-group-head">
                                    <span className="utility-group-title">Electricity</span>
                                    <label className="meter-toggle-label">
                                        <input
                                            type="checkbox"
                                            checked={billForm.useElectricityMeter}
                                            onChange={(e) => {
                                                const checked = e.target.checked;
                                                setBillForm((prev) => ({
                                                    ...prev,
                                                    useElectricityMeter: checked,
                                                }));
                                                setBillTouched((t) => ({
                                                    ...t,
                                                    electricityMeter: true,
                                                }));
                                            }}
                                            disabled={savingBill}
                                        />
                                        <span>Use meter readings</span>
                                    </label>
                                </div>

                                {!billForm.useElectricityMeter ? (
                                    <FormField
                                        id={formElecId}
                                        label="Electricity (₱)"
                                        error={visibleBillError('electricityAmount')}
                                    >
                                        {(fieldProps) => (
                                            <input
                                                {...fieldProps}
                                                type="number"
                                                inputMode="decimal"
                                                step="0.01"
                                                min="0"
                                                className="form-input tabular-nums"
                                                value={billForm.electricityAmount}
                                                onChange={(e) => {
                                                    setBillForm((prev) => ({
                                                        ...prev,
                                                        electricityAmount: e.target.value,
                                                    }));
                                                    setBillTouched((t) => ({
                                                        ...t,
                                                        electricityAmount: true,
                                                    }));
                                                }}
                                                disabled={savingBill}
                                            />
                                        )}
                                    </FormField>
                                ) : (
                                    <>
                                        <div className="meter-grid">
                                            <FormField id={formElecPrevId} label="Previous (kWh)">
                                                {(fieldProps) => (
                                                    <input
                                                        {...fieldProps}
                                                        type="number"
                                                        inputMode="decimal"
                                                        step="0.01"
                                                        min="0"
                                                        className="form-input tabular-nums"
                                                        placeholder="0.00"
                                                        value={billForm.electricityPrevReading}
                                                        onChange={(e) => {
                                                            setBillForm((prev) => ({
                                                                ...prev,
                                                                electricityPrevReading:
                                                                    e.target.value,
                                                            }));
                                                            setBillTouched((t) => ({
                                                                ...t,
                                                                electricityMeter: true,
                                                            }));
                                                        }}
                                                        disabled={savingBill}
                                                    />
                                                )}
                                            </FormField>

                                            <FormField id={formElecCurrId} label="Current (kWh)">
                                                {(fieldProps) => (
                                                    <input
                                                        {...fieldProps}
                                                        type="number"
                                                        inputMode="decimal"
                                                        step="0.01"
                                                        min="0"
                                                        className="form-input tabular-nums"
                                                        placeholder="0.00"
                                                        value={billForm.electricityCurrReading}
                                                        onChange={(e) => {
                                                            setBillForm((prev) => ({
                                                                ...prev,
                                                                electricityCurrReading:
                                                                    e.target.value,
                                                            }));
                                                            setBillTouched((t) => ({
                                                                ...t,
                                                                electricityMeter: true,
                                                            }));
                                                        }}
                                                        disabled={savingBill}
                                                    />
                                                )}
                                            </FormField>

                                            <FormField id={formElecRateId} label="Rate (₱/kWh)">
                                                {(fieldProps) => (
                                                    <input
                                                        {...fieldProps}
                                                        type="number"
                                                        inputMode="decimal"
                                                        step="0.01"
                                                        min="0"
                                                        className="form-input tabular-nums"
                                                        placeholder="0.00"
                                                        value={billForm.electricityRate}
                                                        onChange={(e) => {
                                                            setBillForm((prev) => ({
                                                                ...prev,
                                                                electricityRate: e.target.value,
                                                            }));
                                                            setBillTouched((t) => ({
                                                                ...t,
                                                                electricityMeter: true,
                                                            }));
                                                        }}
                                                        disabled={savingBill}
                                                    />
                                                )}
                                            </FormField>
                                        </div>

                                        {utilitySummary.elecMeter?.filled &&
                                            utilitySummary.elecMeter.valid && (
                                                <div className="meter-summary-line">
                                                    Consumption:{' '}
                                                    <strong>
                                                        {utilitySummary.elecMeter.consumption.toFixed(
                                                            2
                                                        )}{' '}
                                                        kWh
                                                    </strong>{' '}
                                                    · Computed charge:{' '}
                                                    <strong>
                                                        <PesoAmount
                                                            amount={utilitySummary.elecMeter.amount}
                                                        />
                                                    </strong>
                                                </div>
                                            )}

                                        {visibleBillError('electricityMeter') && (
                                            <div className="form-error">
                                                <AlertCircle size={15} aria-hidden="true" />
                                                <span>{visibleBillError('electricityMeter')}</span>
                                            </div>
                                        )}
                                    </>
                                )}
                            </div>

                            {/* Water */}
                            <div className="utility-group-box">
                                <div className="utility-group-head">
                                    <span className="utility-group-title">Water</span>
                                    <label className="meter-toggle-label">
                                        <input
                                            type="checkbox"
                                            checked={billForm.useWaterMeter}
                                            onChange={(e) => {
                                                const checked = e.target.checked;
                                                setBillForm((prev) => ({
                                                    ...prev,
                                                    useWaterMeter: checked,
                                                }));
                                                setBillTouched((t) => ({
                                                    ...t,
                                                    waterMeter: true,
                                                }));
                                            }}
                                            disabled={savingBill}
                                        />
                                        <span>Use meter readings</span>
                                    </label>
                                </div>

                                {!billForm.useWaterMeter ? (
                                    <FormField
                                        id={formWaterId}
                                        label="Water (₱)"
                                        error={visibleBillError('waterAmount')}
                                    >
                                        {(fieldProps) => (
                                            <input
                                                {...fieldProps}
                                                type="number"
                                                inputMode="decimal"
                                                step="0.01"
                                                min="0"
                                                className="form-input tabular-nums"
                                                value={billForm.waterAmount}
                                                onChange={(e) => {
                                                    setBillForm((prev) => ({
                                                        ...prev,
                                                        waterAmount: e.target.value,
                                                    }));
                                                    setBillTouched((t) => ({
                                                        ...t,
                                                        waterAmount: true,
                                                    }));
                                                }}
                                                disabled={savingBill}
                                            />
                                        )}
                                    </FormField>
                                ) : (
                                    <>
                                        <div className="meter-grid">
                                            <FormField id={formWaterPrevId} label="Previous (m³)">
                                                {(fieldProps) => (
                                                    <input
                                                        {...fieldProps}
                                                        type="number"
                                                        inputMode="decimal"
                                                        step="0.01"
                                                        min="0"
                                                        className="form-input tabular-nums"
                                                        placeholder="0.00"
                                                        value={billForm.waterPrevReading}
                                                        onChange={(e) => {
                                                            setBillForm((prev) => ({
                                                                ...prev,
                                                                waterPrevReading: e.target.value,
                                                            }));
                                                            setBillTouched((t) => ({
                                                                ...t,
                                                                waterMeter: true,
                                                            }));
                                                        }}
                                                        disabled={savingBill}
                                                    />
                                                )}
                                            </FormField>

                                            <FormField id={formWaterCurrId} label="Current (m³)">
                                                {(fieldProps) => (
                                                    <input
                                                        {...fieldProps}
                                                        type="number"
                                                        inputMode="decimal"
                                                        step="0.01"
                                                        min="0"
                                                        className="form-input tabular-nums"
                                                        placeholder="0.00"
                                                        value={billForm.waterCurrReading}
                                                        onChange={(e) => {
                                                            setBillForm((prev) => ({
                                                                ...prev,
                                                                waterCurrReading: e.target.value,
                                                            }));
                                                            setBillTouched((t) => ({
                                                                ...t,
                                                                waterMeter: true,
                                                            }));
                                                        }}
                                                        disabled={savingBill}
                                                    />
                                                )}
                                            </FormField>

                                            <FormField id={formWaterRateId} label="Rate (₱/m³)">
                                                {(fieldProps) => (
                                                    <input
                                                        {...fieldProps}
                                                        type="number"
                                                        inputMode="decimal"
                                                        step="0.01"
                                                        min="0"
                                                        className="form-input tabular-nums"
                                                        placeholder="0.00"
                                                        value={billForm.waterRate}
                                                        onChange={(e) => {
                                                            setBillForm((prev) => ({
                                                                ...prev,
                                                                waterRate: e.target.value,
                                                            }));
                                                            setBillTouched((t) => ({
                                                                ...t,
                                                                waterMeter: true,
                                                            }));
                                                        }}
                                                        disabled={savingBill}
                                                    />
                                                )}
                                            </FormField>
                                        </div>

                                        {utilitySummary.waterMeter?.filled &&
                                            utilitySummary.waterMeter.valid && (
                                                <div className="meter-summary-line">
                                                    Consumption:{' '}
                                                    <strong>
                                                        {utilitySummary.waterMeter.consumption.toFixed(
                                                            2
                                                        )}{' '}
                                                        m³
                                                    </strong>{' '}
                                                    · Computed charge:{' '}
                                                    <strong>
                                                        <PesoAmount
                                                            amount={
                                                                utilitySummary.waterMeter.amount
                                                            }
                                                        />
                                                    </strong>
                                                </div>
                                            )}

                                        {visibleBillError('waterMeter') && (
                                            <div className="form-error">
                                                <AlertCircle size={15} aria-hidden="true" />
                                                <span>{visibleBillError('waterMeter')}</span>
                                            </div>
                                        )}
                                    </>
                                )}
                            </div>
                        </>
                    )}

                    <div className="form-grid" style={{ marginBlockEnd: 'var(--space-3)' }}>
                        <FormField
                            id={formOtherId}
                            label="Other charges (₱)"
                            hint="Optional extra fees"
                            error={visibleBillError('otherChargesAmount')}
                        >
                            {(fieldProps) => (
                                <input
                                    {...fieldProps}
                                    type="number"
                                    inputMode="decimal"
                                    step="0.01"
                                    min="0"
                                    className="form-input tabular-nums"
                                    value={billForm.otherChargesAmount}
                                    onChange={(e) => {
                                        setBillForm((prev) => ({
                                            ...prev,
                                            otherChargesAmount: e.target.value,
                                        }));
                                        setBillTouched((t) => ({ ...t, otherChargesAmount: true }));
                                    }}
                                    disabled={savingBill}
                                />
                            )}
                        </FormField>

                        <FormField
                            id={formOtherDescId}
                            label="Other charges description"
                            required={otherAmountNumeric > 0}
                            hint={
                                otherAmountNumeric > 0
                                    ? 'Required when > ₱0.00'
                                    : 'Optional'
                            }
                            error={visibleBillError('otherChargesDescription')}
                        >
                            {(fieldProps) => (
                                <input
                                    {...fieldProps}
                                    type="text"
                                    className="form-input"
                                    placeholder="e.g. Wi-Fi share, replacement key"
                                    value={billForm.otherChargesDescription}
                                    onChange={(e) => {
                                        setBillForm((prev) => ({
                                            ...prev,
                                            otherChargesDescription: e.target.value,
                                        }));
                                        setBillTouched((t) => ({
                                            ...t,
                                            otherChargesDescription: true,
                                        }));
                                    }}
                                    disabled={savingBill}
                                    required={otherAmountNumeric > 0}
                                />
                            )}
                        </FormField>
                    </div>

                    <FormField
                        id={formNotesId}
                        label="Notes"
                        hint="Optional internal note"
                        error={visibleBillError('notes')}
                    >
                        {(fieldProps) => (
                            <textarea
                                {...fieldProps}
                                className="form-textarea"
                                style={{ minHeight: '72px' }}
                                value={billForm.notes}
                                onChange={(e) => {
                                    setBillForm((prev) => ({ ...prev, notes: e.target.value }));
                                    setBillTouched((t) => ({ ...t, notes: true }));
                                }}
                                disabled={savingBill}
                            />
                        )}
                    </FormField>

                    {/* Live Computed Total */}
                    <div
                        style={{
                            display: 'flex',
                            alignItems: 'center',
                            justifyContent: 'space-between',
                            gap: 'var(--space-2)',
                            padding: 'var(--space-3)',
                            marginBlockStart: 'var(--space-3)',
                            border: '1px solid var(--color-ruled-line)',
                            borderRadius: 'var(--radius-sheet)',
                            backgroundColor: 'var(--surface-mint-subtle)',
                        }}
                    >
                        <span style={{ fontWeight: 600 }}>Total bill amount</span>
                        <span style={{ fontSize: 'var(--text-md)', fontWeight: 700 }}>
                            <PesoAmount amount={computedBillTotal} />
                        </span>
                    </div>

                    {visibleBillError('total') && (
                        <div className="form-error" style={{ marginBlockStart: 'var(--space-2)' }}>
                            <AlertCircle size={15} aria-hidden="true" />
                            <span>{visibleBillError('total')}</span>
                        </div>
                    )}

                    <div
                        className="button-row button-row--end"
                        style={{ marginBlockStart: 'var(--space-4)' }}
                    >
                        <button
                            type="button"
                            className="btn btn-secondary"
                            onClick={closeBillModal}
                            disabled={savingBill}
                        >
                            Cancel
                        </button>
                        <button type="submit" className="btn btn-primary" disabled={savingBill}>
                            {savingBill
                                ? 'Saving…'
                                : billModalMode === 'edit'
                                  ? 'Save bill'
                                  : 'Create bill'}
                        </button>
                    </div>
                </form>
            </ModalDialog>

            {/* Bill Detail Modal */}
            <ModalDialog
                open={detailBillId !== null}
                onClose={closeBillDetail}
                title={
                    detailData
                        ? `Bill · ${formatBillingMonth(detailData.billingMonth)}`
                        : 'Bill details'
                }
                description={detailData ? detailData.tenantName : undefined}
                size="lg"
            >
                {detailLoading ? (
                    <LoadingState label="Loading bill details" />
                ) : detailError ? (
                    <AlertBanner
                        variant="error"
                        title="Could not load bill details"
                        message={detailError}
                        primaryAction={
                            detailBillId
                                ? {
                                      label: 'Try again',
                                      onClick: () => void loadBillDetail(detailBillId),
                                  }
                                : undefined
                        }
                    />
                ) : detailData ? (
                    <div
                        style={{
                            display: 'flex',
                            flexDirection: 'column',
                            gap: 'var(--space-4)',
                        }}
                    >
                        {/* Bill Detail Header with KeyTag and RubberStamp when PAID / VOIDED */}
                        <div
                            style={{
                                display: 'flex',
                                flexWrap: 'wrap',
                                alignItems: 'center',
                                justifyContent: 'space-between',
                                gap: 'var(--space-3)',
                                paddingBlockEnd: 'var(--space-3)',
                                borderBlockEnd: '1px solid var(--color-ruled-line)',
                            }}
                        >
                            <div
                                style={{
                                    display: 'flex',
                                    flexWrap: 'wrap',
                                    alignItems: 'center',
                                    gap: 'var(--space-2)',
                                }}
                            >
                                {detailData.roomNumber && (
                                    <KeyTag
                                        roomNumber={detailData.roomNumber}
                                        status={safeRoomStatus(detailData.roomStatus)}
                                        size="sm"
                                    />
                                )}
                                <StatusChip status={detailData.status} size="md" />
                                {detailData.overdue && (
                                    <StatusChip
                                        status="OVERDUE"
                                        label={`${detailData.daysOverdue}d overdue`}
                                    />
                                )}
                                <span className="text-sm text-muted tabular-nums">
                                    Due {formatPhDate(detailData.dueDate)}
                                </span>
                            </div>

                            {(detailData.status === 'PAID' || detailData.status === 'VOIDED') && (
                                <RubberStamp
                                    variant={detailData.status}
                                    sublabel={
                                        detailData.status === 'VOIDED' && detailData.voidedAt
                                            ? formatPhDate(detailData.voidedAt)
                                            : undefined
                                    }
                                    size="sm"
                                />
                            )}
                        </div>

                        {detailData.status === 'VOIDED' && (
                            <AlertBanner
                                variant="error"
                                title="Bill voided"
                                message={detailData.voidReason ?? 'This bill has been voided.'}
                            >
                                <div
                                    className="text-sm"
                                    style={{
                                        display: 'flex',
                                        flexDirection: 'column',
                                        gap: '2px',
                                        marginBlockStart: '4px',
                                    }}
                                >
                                    {detailData.voidPaymentHandlingNote && (
                                        <div>
                                            <strong>Payment handling: </strong>
                                            <span>{detailData.voidPaymentHandlingNote}</span>
                                        </div>
                                    )}
                                    {detailData.voidedByName && (
                                        <div className="text-muted">
                                            Voided by {detailData.voidedByName}
                                            {detailData.voidedAt
                                                ? ` on ${formatPhDateTime(detailData.voidedAt)}`
                                                : ''}
                                        </div>
                                    )}
                                </div>
                            </AlertBanner>
                        )}

                        {/* Breakdown Table */}
                        <div className="data-table-wrapper">
                            <table className="data-table">
                                <caption className="visually-hidden">Bill charge breakdown</caption>
                                <tbody>
                                    <tr>
                                        <th scope="row">Rent</th>
                                        <td className="col-num">
                                            <PesoAmount amount={detailData.rentAmount} />
                                        </td>
                                    </tr>
                                    {hasUtilityBreakdown(detailData) ? (
                                        <>
                                            <tr>
                                                <th scope="row">
                                                    <div>Electricity</div>
                                                    {detailElecMeterLine && (
                                                        <div className="text-xs text-muted tabular-nums">
                                                            {detailElecMeterLine}
                                                        </div>
                                                    )}
                                                </th>
                                                <td className="col-num">
                                                    <PesoAmount
                                                        amount={detailData.electricityAmount ?? 0}
                                                    />
                                                </td>
                                            </tr>
                                            <tr>
                                                <th scope="row">
                                                    <div>Water</div>
                                                    {detailWaterMeterLine && (
                                                        <div className="text-xs text-muted tabular-nums">
                                                            {detailWaterMeterLine}
                                                        </div>
                                                    )}
                                                </th>
                                                <td className="col-num">
                                                    <PesoAmount
                                                        amount={detailData.waterAmount ?? 0}
                                                    />
                                                </td>
                                            </tr>
                                        </>
                                    ) : (
                                        <tr>
                                            <th scope="row">Utilities</th>
                                            <td className="col-num">
                                                <PesoAmount amount={detailData.utilitiesAmount} />
                                            </td>
                                        </tr>
                                    )}
                                    <tr>
                                        <th scope="row">
                                            Other charges
                                            {detailData.otherChargesDescription ? (
                                                <span className="text-muted text-sm">
                                                    {' '}
                                                    — {detailData.otherChargesDescription}
                                                </span>
                                            ) : null}
                                        </th>
                                        <td className="col-num">
                                            <PesoAmount amount={detailData.otherChargesAmount} />
                                        </td>
                                    </tr>
                                    <tr>
                                        <th scope="row">
                                            <strong>Total</strong>
                                        </th>
                                        <td className="col-num">
                                            <strong>
                                                <PesoAmount amount={detailData.totalAmount} />
                                            </strong>
                                        </td>
                                    </tr>
                                    <tr>
                                        <th scope="row">Paid</th>
                                        <td className="col-num">
                                            <PesoAmount amount={detailData.paidAmount} />
                                        </td>
                                    </tr>
                                    <tr>
                                        <th scope="row">
                                            <strong>Remaining balance</strong>
                                        </th>
                                        <td className="col-num">
                                            <strong>
                                                <PesoAmount amount={detailData.balanceAmount} />
                                            </strong>
                                        </td>
                                    </tr>
                                </tbody>
                            </table>
                        </div>

                        {detailData.notes && (
                            <p className="text-sm">
                                <span className="text-muted" style={{ fontWeight: 600 }}>
                                    Notes:{' '}
                                </span>
                                {detailData.notes}
                            </p>
                        )}

                        {/* Payments on this bill */}
                        <div>
                            <h2
                                style={{
                                    fontSize: 'var(--text-md)',
                                    marginBlockEnd: 'var(--space-2)',
                                }}
                            >
                                Payments ({detailData.payments.length})
                            </h2>
                            {detailData.payments.length === 0 ? (
                                <p className="text-sm text-muted">
                                    No payments recorded on this bill yet.
                                </p>
                            ) : (
                                <ResponsiveTable caption="Payments recorded on this bill">
                                    <thead>
                                        <tr>
                                            <th scope="col">Receipt no.</th>
                                            <th scope="col">Date</th>
                                            <th scope="col">Method</th>
                                            <th scope="col" className="col-num">
                                                Amount
                                            </th>
                                            <th scope="col" className="col-actions">
                                                Receipt
                                            </th>
                                        </tr>
                                    </thead>
                                    <tbody>
                                        {detailData.payments.map((payment) => (
                                            <tr key={payment.id}>
                                                <td
                                                    data-label="Receipt no."
                                                    className="tabular-nums"
                                                >
                                                    <strong>{payment.receiptNumber}</strong>
                                                    {payment.onVoidedBill && (
                                                        <div style={{ marginBlockStart: '2px' }}>
                                                            <StatusChip
                                                                status="VOIDED"
                                                                label="On voided bill"
                                                            />
                                                        </div>
                                                    )}
                                                </td>
                                                <td data-label="Date" className="col-date">
                                                    {formatPhDate(payment.paymentDate)}
                                                </td>
                                                <td data-label="Method">
                                                    {formatPaymentMethod(payment.method)}
                                                    {payment.referenceNumber ? (
                                                        <div className="text-sm text-muted tabular-nums">
                                                            Ref: {payment.referenceNumber}
                                                        </div>
                                                    ) : null}
                                                </td>
                                                <td data-label="Amount" className="col-num">
                                                    <PesoAmount amount={payment.amount} />
                                                </td>
                                                <td data-label="Receipt" className="col-actions">
                                                    <Link
                                                        to={`/payments/${payment.id}/receipt`}
                                                        className="btn btn-sm btn-secondary"
                                                    >
                                                        <Receipt size={14} aria-hidden="true" />
                                                        <span>Receipt</span>
                                                    </Link>
                                                </td>
                                            </tr>
                                        ))}
                                    </tbody>
                                </ResponsiveTable>
                            )}
                        </div>

                        <div className="button-row button-row--end">
                            <Link
                                to={`/tenants/${detailData.tenantId}/statement`}
                                className="btn btn-secondary"
                            >
                                <FileText size={15} aria-hidden="true" />
                                <span>Statement</span>
                            </Link>
                            {(detailData.status === 'UNPAID' ||
                                detailData.status === 'PARTIAL') && (
                                <button
                                    type="button"
                                    className="btn btn-primary"
                                    onClick={() => openQuickPayModal(detailData)}
                                >
                                    <CreditCard size={15} aria-hidden="true" />
                                    <span>Record payment</span>
                                </button>
                            )}
                            {isLandlord && detailData.status !== 'VOIDED' && (
                                <>
                                    <button
                                        type="button"
                                        className="btn btn-secondary"
                                        onClick={() => openEditModal(detailData)}
                                    >
                                        <Pencil size={15} aria-hidden="true" />
                                        <span>Edit bill</span>
                                    </button>
                                    <button
                                        type="button"
                                        className="btn btn-danger-outline"
                                        onClick={() => openVoidModal(detailData)}
                                    >
                                        <Ban size={15} aria-hidden="true" />
                                        <span>Void bill</span>
                                    </button>
                                </>
                            )}
                            {isLandlord &&
                                detailData.status === 'UNPAID' &&
                                detailData.paymentCount === 0 && (
                                    <button
                                        type="button"
                                        className="btn btn-danger"
                                        onClick={() => setDeleteTarget(detailData)}
                                    >
                                        <Trash2 size={15} aria-hidden="true" />
                                        <span>Delete bill</span>
                                    </button>
                                )}
                        </div>
                    </div>
                ) : null}
            </ModalDialog>

            {/* Void Bill Modal (Landlord only) */}
            <ModalDialog
                open={voidTarget !== null}
                onClose={closeVoidModal}
                title="Void bill"
                description={
                    voidTarget
                        ? `${voidTarget.tenantName} · ${formatBillingMonth(voidTarget.billingMonth)}`
                        : undefined
                }
                size="sm"
                lightDismiss={false}
                busy={voiding}
            >
                {voidTarget && (
                    <form onSubmit={handleVoidSubmit} noValidate>
                        {voidServerError && (
                            <div style={{ marginBlockEnd: 'var(--space-3)' }}>
                                <AlertBanner
                                    variant="error"
                                    title="Cannot void bill"
                                    message={voidServerError}
                                />
                            </div>
                        )}

                        <div className="audit-meta-grid">
                            <div className="audit-meta-item">
                                <span className="audit-meta-label">Room</span>
                                <span className="audit-meta-value">
                                    {voidTarget.roomNumber ? (
                                        <KeyTag
                                            roomNumber={voidTarget.roomNumber}
                                            status={safeRoomStatus(voidTarget.roomStatus)}
                                            size="sm"
                                        />
                                    ) : (
                                        '—'
                                    )}
                                </span>
                            </div>
                            <div className="audit-meta-item">
                                <span className="audit-meta-label">Bill total</span>
                                <span className="audit-meta-value">
                                    <PesoAmount amount={voidTarget.totalAmount} />
                                </span>
                            </div>
                            <div className="audit-meta-item">
                                <span className="audit-meta-label">Already paid</span>
                                <span className="audit-meta-value">
                                    <strong>
                                        <PesoAmount amount={voidTarget.paidAmount} />
                                    </strong>
                                </span>
                            </div>
                        </div>

                        {voidNeedsHandlingNote && (
                            <div style={{ marginBlockEnd: 'var(--space-3)' }}>
                                <AlertBanner
                                    variant="warning"
                                    title="Payments already recorded"
                                    message="This bill has payments on record. Existing payments remain in the payment log marked 'On voided bill'."
                                />
                            </div>
                        )}

                        <FormField
                            id={voidReasonId}
                            label="Reason for voiding"
                            required
                            error={voidReasonError}
                        >
                            {(fieldProps) => (
                                <textarea
                                    {...fieldProps}
                                    className="form-textarea"
                                    placeholder="e.g., Duplicate bill created in error"
                                    value={voidReason}
                                    onChange={(e) => {
                                        setVoidReason(e.target.value);
                                        setVoidTouched((t) => ({ ...t, reason: true }));
                                    }}
                                    disabled={voiding}
                                    required
                                />
                            )}
                        </FormField>

                        {voidNeedsHandlingNote && (
                            <FormField
                                id={voidHandlingId}
                                label="How was the already-paid amount handled?"
                                required
                                    hint={`Required (${formatPeso(voidTarget.paidAmount)} already paid)`}
                                error={voidNoteError}
                            >
                                {(fieldProps) => (
                                    <textarea
                                        {...fieldProps}
                                        className="form-textarea"
                                        placeholder="e.g. Refunded cash or credited next month"
                                        value={voidHandlingNote}
                                        onChange={(e) => {
                                            setVoidHandlingNote(e.target.value);
                                            setVoidTouched((t) => ({ ...t, note: true }));
                                        }}
                                        disabled={voiding}
                                        required
                                    />
                                )}
                            </FormField>
                        )}

                        <div
                            className="button-row button-row--end"
                            style={{ marginBlockStart: 'var(--space-4)' }}
                        >
                            <button
                                type="button"
                                className="btn btn-secondary"
                                onClick={closeVoidModal}
                                disabled={voiding}
                                autoFocus
                            >
                                Cancel
                            </button>
                            <button type="submit" className="btn btn-danger" disabled={voiding}>
                                {voiding ? 'Voiding…' : 'Void bill'}
                            </button>
                        </div>
                    </form>
                )}
            </ModalDialog>

            {/* Delete Bill Confirmation (Landlord only, UNPAID with 0 payments) */}
            <ConfirmDialog
                open={deleteTarget !== null}
                onClose={() => setDeleteTarget(null)}
                onConfirm={handleConfirmDelete}
                title="Delete bill"
                message={
                    deleteTarget
                        ? `Permanently delete the unpaid ${formatBillingMonth(deleteTarget.billingMonth)} bill for ${deleteTarget.tenantName} (${formatPeso(deleteTarget.totalAmount)})? This action is recorded in the audit trail and cannot be undone.`
                        : ''
                }
                confirmLabel="Delete bill"
                variant="danger"
                loading={deleting}
            />

            {/* Quick Record Payment Modal */}
            <ModalDialog
                open={quickPayTarget !== null}
                onClose={closeQuickPayModal}
                title="Record payment"
                description={
                    quickPayTarget
                        ? `${quickPayTarget.tenantName} · ${formatBillingMonth(quickPayTarget.billingMonth)}`
                        : undefined
                }
                size="sm"
                lightDismiss={!savingQuickPay}
                busy={savingQuickPay}
            >
                {quickPayTarget && (
                    <form onSubmit={handleQuickPaySubmit} noValidate>
                        {quickPayServerError && (
                            <div style={{ marginBlockEnd: 'var(--space-3)' }}>
                                <AlertBanner
                                    variant="error"
                                    title="Payment denied"
                                    message={quickPayServerError}
                                />
                            </div>
                        )}

                        <div
                            style={{
                                display: 'flex',
                                flexWrap: 'wrap',
                                alignItems: 'center',
                                justifyContent: 'space-between',
                                gap: 'var(--space-2)',
                                padding: 'var(--space-3)',
                                marginBlockEnd: 'var(--space-3)',
                                border: '1px solid var(--color-ruled-line)',
                                borderRadius: 'var(--radius-sheet)',
                                backgroundColor: 'var(--surface-mint-subtle)',
                            }}
                        >
                            <div
                                style={{
                                    display: 'flex',
                                    alignItems: 'center',
                                    gap: 'var(--space-2)',
                                }}
                            >
                                {quickPayTarget.roomNumber && (
                                    <KeyTag
                                        roomNumber={quickPayTarget.roomNumber}
                                        status={safeRoomStatus(quickPayTarget.roomStatus)}
                                        size="sm"
                                    />
                                )}
                                <StatusChip status={quickPayTarget.status} />
                            </div>
                            <div className="tabular-nums">
                                <span className="text-sm text-muted">Remaining balance: </span>
                                <strong>
                                    <PesoAmount amount={quickPayTarget.balanceAmount} />
                                </strong>
                            </div>
                        </div>

                        <FormField
                            id={qpAmountId}
                            label="Amount received (₱)"
                            required
                            hint={`Up to ${formatPeso(quickPayTarget.balanceAmount)}`}
                            error={
                                quickPaySubmitted || quickPayTouched.amount
                                    ? liveQuickPayErrors.amount
                                    : undefined
                            }
                        >
                            {(fieldProps) => (
                                <input
                                    {...fieldProps}
                                    type="number"
                                    inputMode="decimal"
                                    step="0.01"
                                    min="0.01"
                                    max={Number(quickPayTarget.balanceAmount)}
                                    className="form-input tabular-nums"
                                    value={quickPayForm.amount}
                                    onChange={(e) => {
                                        setQuickPayForm((prev) => ({
                                            ...prev,
                                            amount: e.target.value,
                                        }));
                                        setQuickPayTouched((t) => ({ ...t, amount: true }));
                                    }}
                                    disabled={savingQuickPay}
                                    required
                                />
                            )}
                        </FormField>

                        <div className="form-field">
                            <span className="form-label">
                                Payment method <span className="form-required-mark">*</span>
                            </span>
                            <div className="payment-method-grid">
                                {['CASH', 'GCASH', 'BANK_TRANSFER'].map((m) => {
                                    const selected = quickPayForm.method === m;
                                    return (
                                        <button
                                            key={m}
                                            type="button"
                                            className={`btn ${selected ? 'btn-primary' : 'btn-secondary'}`}
                                            aria-pressed={selected}
                                            onClick={() =>
                                                setQuickPayForm((prev) => ({
                                                    ...prev,
                                                    method: m,
                                                    referenceNumber:
                                                        m === 'CASH' ? '' : prev.referenceNumber,
                                                }))
                                            }
                                            disabled={savingQuickPay}
                                        >
                                            {formatPaymentMethod(m)}
                                        </button>
                                    );
                                })}
                            </div>
                        </div>

                        {quickPayForm.method !== 'CASH' && (
                            <PaymentReferenceField
                                id={qpRefId}
                                method={quickPayForm.method}
                                value={quickPayForm.referenceNumber}
                                onChange={(nextValue) => {
                                    setQuickPayForm((prev) => ({
                                        ...prev,
                                        referenceNumber: nextValue,
                                    }));
                                    setQuickPayFieldErrors((prev) => ({
                                        ...prev,
                                        referenceNumber: undefined,
                                    }));
                                    setQuickPayServerError(null);
                                }}
                                onBlur={() =>
                                    setQuickPayTouched((t) => ({
                                        ...t,
                                        referenceNumber: true,
                                    }))
                                }
                                error={quickPayFieldErrors.referenceNumber}
                                touched={Boolean(quickPayTouched.referenceNumber)}
                                submitted={quickPaySubmitted}
                                disabled={savingQuickPay}
                                onVerificationChange={setQuickPayRefVerify}
                            />
                        )}

                        <FormField
                            id={qpDateId}
                            label="Payment date"
                            required
                            error={
                                quickPaySubmitted || quickPayTouched.paymentDate
                                    ? liveQuickPayErrors.paymentDate
                                    : undefined
                            }
                        >
                            {(fieldProps) => (
                                <input
                                    {...fieldProps}
                                    type="date"
                                    max={getTodayPhIso()}
                                    className="form-input tabular-nums"
                                    value={quickPayForm.paymentDate}
                                    onChange={(e) => {
                                        setQuickPayForm((prev) => ({
                                            ...prev,
                                            paymentDate: e.target.value,
                                        }));
                                        setQuickPayTouched((t) => ({ ...t, paymentDate: true }));
                                    }}
                                    disabled={savingQuickPay}
                                    required
                                />
                            )}
                        </FormField>

                        <FormField id={qpNotesId} label="Notes" hint="Optional">
                            {(fieldProps) => (
                                <input
                                    {...fieldProps}
                                    type="text"
                                    className="form-input"
                                    placeholder="Optional payment notes"
                                    value={quickPayForm.notes}
                                    onChange={(e) =>
                                        setQuickPayForm((prev) => ({
                                            ...prev,
                                            notes: e.target.value,
                                        }))
                                    }
                                    disabled={savingQuickPay}
                                />
                            )}
                        </FormField>

                        <div
                            className="button-row button-row--end"
                            style={{ marginBlockStart: 'var(--space-4)' }}
                        >
                            <button
                                type="button"
                                className="btn btn-secondary"
                                onClick={closeQuickPayModal}
                                disabled={savingQuickPay}
                            >
                                Cancel
                            </button>
                            <button
                                type="submit"
                                className="btn btn-primary"
                                disabled={savingQuickPay}
                            >
                                <CreditCard size={15} aria-hidden="true" />
                                <span>{savingQuickPay ? 'Recording…' : 'Record payment'}</span>
                            </button>
                        </div>
                    </form>
                )}
            </ModalDialog>
        </AppShell>
    );
}

export default BillingPage;
