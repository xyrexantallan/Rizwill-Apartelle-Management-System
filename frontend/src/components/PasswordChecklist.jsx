import { CheckCircle2, Circle } from 'lucide-react';
import { validatePasswordStrength } from '../utils/format';
export function PasswordChecklist({ id, password }) {
    const { checks } = validatePasswordStrength(password);
    const items = [
        { key: 'minLength', label: 'At least 8 characters', met: checks.minLength },
        { key: 'hasUpper', label: 'One uppercase letter', met: checks.hasUpper },
        { key: 'hasLower', label: 'One lowercase letter', met: checks.hasLower },
        { key: 'hasDigit', label: 'One number', met: checks.hasDigit },
        { key: 'hasSpecial', label: 'One special character', met: checks.hasSpecial },
    ];
    return (<ul id={id} className="password-rules" aria-label="Password requirements">
      {items.map((item) => (<li key={item.key} className={`password-rule-item ${item.met ? 'password-rule-item--met' : ''}`.trim()}>
          {item.met ? (<CheckCircle2 size={14} strokeWidth={2.2} aria-hidden="true"/>) : (<Circle size={14} strokeWidth={2} aria-hidden="true"/>)}
          <span>{item.label}</span>
        </li>))}
    </ul>);
}
