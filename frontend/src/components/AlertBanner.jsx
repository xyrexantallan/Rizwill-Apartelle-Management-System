import { AlertTriangle, CheckCircle2, Info, ShieldAlert, X, } from 'lucide-react';
const ICONS = {
    error: ShieldAlert,
    warning: AlertTriangle,
    success: CheckCircle2,
    info: Info,
};
export function AlertBanner({ variant, title, message, children, primaryAction, secondaryAction, actions, onDismiss, className = '', }) {
    const Icon = ICONS[variant];
    const role = variant === 'error' ? 'alert' : 'status';
    return (<div className={`alert-banner alert-banner--${variant} ${className}`.trim()} role={role}>
      <div className="alert-banner-main">
        <Icon size={20} strokeWidth={2} className="alert-banner-icon" aria-hidden="true"/>
        <div className="alert-banner-body">
          {title && <div className="alert-banner-title">{title}</div>}
          {message && <p className="alert-banner-message">{message}</p>}
          {children}
        </div>
      </div>

      {(primaryAction || secondaryAction || actions || onDismiss) && (<div className="alert-banner-actions">
          {secondaryAction && (<button type="button" className={`btn btn-sm btn-${secondaryAction.variant ?? 'secondary'}`} onClick={secondaryAction.onClick} disabled={secondaryAction.disabled}>
              {secondaryAction.label}
            </button>)}
          {primaryAction && (<button type="button" className={`btn btn-sm btn-${primaryAction.variant ?? 'primary'}`} onClick={primaryAction.onClick} disabled={primaryAction.disabled}>
              {primaryAction.label}
            </button>)}
          {actions}
          {onDismiss && (<button type="button" className="btn btn-sm btn-ghost btn-icon" onClick={onDismiss} aria-label="Dismiss notice">
              <X size={16} aria-hidden="true"/>
            </button>)}
        </div>)}
    </div>);
}
