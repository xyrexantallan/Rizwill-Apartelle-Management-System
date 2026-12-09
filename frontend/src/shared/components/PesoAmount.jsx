import { formatPesoNumber } from '../utils/format';
export function PesoAmount({ amount, className = '' }) {
    const numeric = typeof amount === 'string' ? Number(amount) : amount;
    const isNegative = numeric != null && Number.isFinite(numeric) && numeric < 0;
    const formatted = formatPesoNumber(amount);
    return (<span className={`peso-amount ${className}`.trim()}>
      {isNegative && <span className="peso-symbol">-</span>}
      <span className="peso-symbol" aria-hidden="true">
        ₱
      </span>
      <span className="visually-hidden">PHP </span>
      <span className="peso-digits">{formatted}</span>
    </span>);
}
