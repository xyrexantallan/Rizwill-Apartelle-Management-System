/**
 * Interstitial loading indicator using native <progress> instead of a noisy
 * aria-live region (per modern-web-guidance accessibility guide §8).
 */
export function LoadingState({ label = 'Loading records', className = '', }) {
    return (<div className={`loading-state ${className}`.trim()}>
      <progress className="loading-progress" aria-label={label}/>
      <span className="text-sm">{label}…</span>
    </div>);
}
