import { Inbox } from 'lucide-react';
export function EmptyState({ title, description, icon, action, className = '', }) {
    return (<div className={`empty-state ${className}`.trim()}>
      <div className="empty-state-icon" aria-hidden="true">
        {icon ?? <Inbox size={32} strokeWidth={1.6}/>}
      </div>
      <h2 className="empty-state-title">{title}</h2>
      {description && <p className="empty-state-description">{description}</p>}
      {action && <div>{action}</div>}
    </div>);
}
