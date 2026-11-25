import { AlertCircle, AlertTriangle, ArrowDown, ArrowUp, Ban, Check, CheckCircle2, Circle, CircleSlash, Clock, Flame, Hourglass, Minus, ShieldAlert, ShieldCheck, UserCheck, UserMinus, UserX, Wrench, XCircle, } from 'lucide-react';
const STATUS_CONFIG = {
    PAID: { label: 'Paid', tone: 'green', Icon: CheckCircle2 },
    PARTIAL: { label: 'Partial', tone: 'brass', Icon: Hourglass },
    UNPAID: { label: 'Unpaid', tone: 'neutral', Icon: Circle },
    OVERDUE: { label: 'Overdue', tone: 'red', Icon: AlertCircle },
    VOIDED: { label: 'Voided', tone: 'red', Icon: CircleSlash },
    PENDING_APPROVAL: { label: 'Pending approval', tone: 'brass', Icon: Clock },
    APPROVED: { label: 'Approved', tone: 'green', Icon: Check },
    REJECTED: { label: 'Rejected', tone: 'red', Icon: XCircle },
    IN_PROGRESS: { label: 'In progress', tone: 'teal', Icon: Wrench },
    DONE: { label: 'Done', tone: 'green', Icon: CheckCircle2 },
    CANCELLED: { label: 'Cancelled', tone: 'muted', Icon: Ban },
    DENIED: { label: 'Denied', tone: 'red', Icon: ShieldAlert },
    WARNING: { label: 'Warning', tone: 'brass', Icon: AlertTriangle },
    ACTIVE: { label: 'Active', tone: 'green', Icon: UserCheck },
    MOVED_OUT: { label: 'Moved out', tone: 'muted', Icon: UserMinus },
    LIFTED: { label: 'Lifted', tone: 'muted', Icon: ShieldCheck },
    EXPIRED: { label: 'Expired', tone: 'muted', Icon: Clock },
    DISABLED: { label: 'Disabled', tone: 'muted', Icon: UserX },
    ALLOWED: { label: 'Allowed', tone: 'green', Icon: ShieldCheck },
    URGENT: { label: 'Urgent', tone: 'red', Icon: Flame },
    HIGH: { label: 'High', tone: 'brass', Icon: ArrowUp },
    MEDIUM: { label: 'Medium', tone: 'neutral', Icon: Minus },
    LOW: { label: 'Low', tone: 'muted', Icon: ArrowDown },
};
export function StatusChip({ status, label, stampPulse = false, size = 'sm', className = '', }) {
    const config = STATUS_CONFIG[status] ?? {
        label: status,
        tone: 'neutral',
        Icon: Circle,
    };
    const { Icon } = config;
    const displayLabel = label ?? config.label;
    const classes = [
        'status-chip',
        `status-chip--${config.tone}`,
        size === 'md' ? 'status-chip--md' : '',
        stampPulse ? 'status-chip--pulse' : '',
        className,
    ]
        .filter(Boolean)
        .join(' ');
    return (<span className={classes}>
      <Icon size={14} strokeWidth={2} aria-hidden="true"/>
      <span>{displayLabel}</span>
    </span>);
}
