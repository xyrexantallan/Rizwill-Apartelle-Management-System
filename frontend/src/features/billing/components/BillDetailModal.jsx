import { Link } from 'react-router-dom';
import { Ban, FileText, Pencil, Receipt, Trash2 } from 'lucide-react';
import {
    AlertBanner,
    KeyTag,
    LoadingState,
    ModalDialog,
    PesoAmount,
    ResponsiveTable,
    RubberStamp,
    StatusChip,
} from '../../../shared/components';
import { formatPhDate } from '../../../shared/utils/format';
import { formatBillingMonth, formatPaymentMethod, safeRoomStatus } from '../utils/billingHelpers';

export function BillDetailModal({
    billId,
    data,
    loading,
    error,
    isLandlord,
    onRetry,
    onClose,
    onEdit,
    onVoid,
    onDelete,
}) {
    return (
        <ModalDialog
            open={billId !== null}
            onClose={onClose}
            title={data ? `Bill · ${formatBillingMonth(data.billingMonth)}` : 'Bill details'}
            description={data ? data.tenantName : undefined}
            size="lg"
            footer={
                data ? (
                    <div className="button-row button-row--end" style={{ width: '100%' }}>
                        <Link
                            to={`/tenants/${data.tenantId}/statement`}
                            className="btn btn-secondary"
                        >
                            <FileText size={15} aria-hidden="true" />
                            <span>Statement</span>
                        </Link>
                        {isLandlord && data.status !== 'VOIDED' && (
                            <>
                                <button
                                    type="button"
                                    className="btn btn-secondary"
                                    onClick={() => onEdit(data)}
                                >
                                    <Pencil size={15} aria-hidden="true" />
                                    <span>Edit bill</span>
                                </button>
                                <button
                                    type="button"
                                    className="btn btn-danger-outline"
                                    onClick={() => onVoid(data)}
                                >
                                    <Ban size={15} aria-hidden="true" />
                                    <span>Void bill</span>
                                </button>
                            </>
                        )}
                        {isLandlord && data.status === 'UNPAID' && data.paymentCount === 0 && (
                            <button
                                type="button"
                                className="btn btn-danger"
                                onClick={() => onDelete(data)}
                            >
                                <Trash2 size={15} aria-hidden="true" />
                                <span>Delete bill</span>
                            </button>
                        )}
                    </div>
                ) : undefined
            }
        >
            {loading ? (
                <LoadingState label="Loading bill details" />
            ) : error ? (
                <AlertBanner
                    variant="error"
                    title="Could not load bill details"
                    message={error}
                    primaryAction={billId ? { label: 'Try again', onClick: () => onRetry(billId) } : undefined}
                />
            ) : data ? (
                <div style={{ display: 'flex', flexDirection: 'column', gap: 'var(--space-4)' }}>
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
                            {data.roomNumber && (
                                <KeyTag
                                    roomNumber={data.roomNumber}
                                    status={safeRoomStatus(data.roomStatus)}
                                    size="sm"
                                />
                            )}
                            <StatusChip status={data.status} size="md" />
                            {data.overdue && (
                                <StatusChip status="OVERDUE" label={`${data.daysOverdue}d overdue`} />
                            )}
                            <span className="text-sm text-muted tabular-nums">
                                Due {formatPhDate(data.dueDate)}
                            </span>
                        </div>

                        {(data.status === 'PAID' || data.status === 'VOIDED') && (
                            <RubberStamp variant={data.status} size="sm" />
                        )}
                    </div>

                    {data.status === 'VOIDED' && (
                        <AlertBanner
                            variant="error"
                            title="Bill voided"
                            message={data.voidReason ?? 'This bill has been voided.'}
                        />
                    )}

                    <div className="data-table-wrapper">
                        <table className="data-table">
                            <caption className="visually-hidden">Bill charge breakdown</caption>
                            <tbody>
                                <tr>
                                    <th scope="row">Rent</th>
                                    <td className="col-num">
                                        <PesoAmount amount={data.rentAmount} />
                                    </td>
                                </tr>
                                <tr>
                                    <th scope="row">Utilities</th>
                                    <td className="col-num">
                                        <PesoAmount amount={data.utilitiesAmount} />
                                    </td>
                                </tr>
                                <tr>
                                    <th scope="row">Other charges</th>
                                    <td className="col-num">
                                        <PesoAmount amount={data.otherChargesAmount} />
                                    </td>
                                </tr>
                                <tr>
                                    <th scope="row">
                                        <strong>Total</strong>
                                    </th>
                                    <td className="col-num">
                                        <strong>
                                            <PesoAmount amount={data.totalAmount} />
                                        </strong>
                                    </td>
                                </tr>
                                <tr>
                                    <th scope="row">Paid</th>
                                    <td className="col-num">
                                        <PesoAmount amount={data.paidAmount} />
                                    </td>
                                </tr>
                                <tr>
                                    <th scope="row">
                                        <strong>Remaining balance</strong>
                                    </th>
                                    <td className="col-num">
                                        <strong>
                                            <PesoAmount amount={data.balanceAmount} />
                                        </strong>
                                    </td>
                                </tr>
                            </tbody>
                        </table>
                    </div>

                    <div>
                        <h2 style={{ fontSize: 'var(--text-md)', marginBlockEnd: 'var(--space-2)' }}>
                            Payments ({data.payments.length})
                        </h2>
                        {data.payments.length === 0 ? (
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
                                    {data.payments.map((payment) => (
                                        <tr key={payment.id}>
                                            <td data-label="Receipt no." className="tabular-nums">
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
                </div>
            ) : null}
        </ModalDialog>
    );
}
