import { useId } from 'react';
export function ResponsiveTable({ caption, hideCaption = true, stackOnNarrow = true, className = '', children, }) {
    const captionId = useId();
    return (<div className={`data-table-wrapper ${className}`.trim()} tabIndex={0} role="region" aria-labelledby={captionId}>
      <table className={`data-table ${stackOnNarrow ? 'data-table--stack' : ''}`.trim()}>
        <caption id={captionId} className={hideCaption ? 'visually-hidden' : undefined}>
          {caption}
        </caption>
        {children}
      </table>
    </div>);
}
