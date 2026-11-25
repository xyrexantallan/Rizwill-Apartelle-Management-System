import { useId } from 'react';
/**
 * Scrollable, container-query responsive table container following
 * modern-web-guidance (responsive-table):
 * - tabIndex={0} + role="region" + aria-labelledby so keyboard users can scroll horizontally
 * - container-type: inline-size so narrow viewports stack rows cleanly via data-label
 */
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
