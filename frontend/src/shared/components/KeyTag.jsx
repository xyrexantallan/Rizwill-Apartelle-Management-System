const STATUS_DESCRIPTIONS = {
    OCCUPIED: 'Occupied',
    AVAILABLE: 'Available',
    UNAVAILABLE: 'Unavailable',
};
export function KeyTag({ roomNumber, status, size = 'md', subtitle, holeBg = 'paper', selected = false, onClick, className = '', ariaLabel, }) {
    const normalizedStatus = (status ?? 'OCCUPIED').toUpperCase();
    const variantClass = `key-tag--${(status ?? 'OCCUPIED').toLowerCase()}`;
    const sizeClass = `key-tag--${size}`;
    const holeClass = `key-tag--hole-${holeBg}`;
    const classes = [
        'key-tag',
        variantClass,
        sizeClass,
        holeClass,
        onClick ? 'key-tag--interactive' : '',
        selected ? 'key-tag--selected' : '',
        className,
    ]
        .filter(Boolean)
        .join(' ');
    const content = (<>
      {normalizedStatus === 'UNAVAILABLE' && (<svg className="key-tag-strike" viewBox="0 0 100 40" preserveAspectRatio="none" aria-hidden="true">
          <line x1="0" y1="40" x2="100" y2="0"/>
        </svg>)}
      <span className="key-tag-hole" aria-hidden="true"/>
      <span className="key-tag-content">
        <span className="key-tag-number">{roomNumber}</span>
        {subtitle && <span className="key-tag-subtitle">{subtitle}</span>}
      </span>
    </>);
    if (onClick) {
        const statusLabel = STATUS_DESCRIPTIONS[normalizedStatus] ?? normalizedStatus;
        return (<button type="button" className={classes} onClick={onClick} aria-pressed={selected || undefined} aria-label={ariaLabel ??
                `Room ${roomNumber}, ${statusLabel}${subtitle ? `, ${subtitle}` : ''}`}>
        {content}
      </button>);
    }
    return (<span className={classes} aria-label={ariaLabel} title={undefined}>
      {content}
    </span>);
}
