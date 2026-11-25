import { ChevronLeft, ChevronRight } from 'lucide-react';
function getVisiblePages(current, total) {
    if (total <= 7) {
        return Array.from({ length: total }, (_, idx) => idx);
    }
    const pages = new Set([0, total - 1, current]);
    if (current > 0)
        pages.add(current - 1);
    if (current < total - 1)
        pages.add(current + 1);
    return Array.from(pages).sort((a, b) => a - b);
}
export function Pagination({ page, totalPages, totalElements, size, onPageChange, className = '', }) {
    if (totalElements === 0) {
        return null;
    }
    const start = page * size + 1;
    const end = Math.min((page + 1) * size, totalElements);
    const pages = getVisiblePages(page, Math.max(totalPages, 1));
    return (<nav className={`pagination ${className}`.trim()} aria-label="Pagination">
      <div className="pagination-summary">
        Showing {start}–{end} of {totalElements}
      </div>

      {totalPages > 1 && (<div className="pagination-controls">
          <button type="button" className="btn btn-sm btn-secondary" onClick={() => onPageChange(page - 1)} disabled={page <= 0}>
            <ChevronLeft size={16} aria-hidden="true"/>
            <span>Previous</span>
          </button>

          {pages.map((p, index) => {
                const prev = pages[index - 1];
                const showEllipsis = prev !== undefined && p - prev > 1;
                return (<span key={p} style={{ display: 'inline-flex', alignItems: 'center', gap: '4px' }}>
                {showEllipsis && (<span className="text-muted text-sm" aria-hidden="true">
                    …
                  </span>)}
                <button type="button" className="pagination-page" onClick={() => onPageChange(p)} aria-current={p === page ? 'page' : undefined} aria-label={`Page ${p + 1}`}>
                  {p + 1}
                </button>
              </span>);
            })}

          <button type="button" className="btn btn-sm btn-secondary" onClick={() => onPageChange(page + 1)} disabled={page >= totalPages - 1}>
            <span>Next</span>
            <ChevronRight size={16} aria-hidden="true"/>
          </button>
        </div>)}
    </nav>);
}
