export function RubberStamp({ variant, sublabel, size = 'md', animate = false, className = '', }) {
    const classes = [
        'rubber-stamp',
        `rubber-stamp--${variant.toLowerCase()}`,
        `rubber-stamp--${size}`,
        animate ? 'rubber-stamp--animate' : '',
        className,
    ]
        .filter(Boolean)
        .join(' ');
    return (<span className={classes} role="status">
      <span>{variant}</span>
      {sublabel && <span className="rubber-stamp-sublabel">{sublabel}</span>}
    </span>);
}
