import { Component } from 'react';
import { AlertBanner } from './AlertBanner';

/**
 * Route-level React ErrorBoundary for catching lazy-load chunk failures
 * or unexpected render errors with a Ledger-styled recovery card.
 */
export class ErrorBoundary extends Component {
    constructor(props) {
        super(props);
        this.state = { hasError: false, error: null };
    }

    static getDerivedStateFromError(error) {
        return { hasError: true, error };
    }

    handleReload = () => {
        window.location.reload();
    };

    handleReset = () => {
        this.setState({ hasError: false, error: null });
        this.props.onReset?.();
    };

    render() {
        if (this.state.hasError) {
            const message =
                this.state.error?.message ||
                'Something went wrong while loading this page. Reload to try again.';
            return (
                <div className="auth-page">
                    <div className="auth-sheet">
                        <div className="ledger-panel">
                            <AlertBanner
                                variant="error"
                                title="Unable to display page"
                                message={message}
                                primaryAction={{
                                    label: 'Reload page',
                                    onClick: this.handleReload,
                                }}
                                secondaryAction={
                                    this.props.onReset
                                        ? {
                                              label: 'Try again',
                                              onClick: this.handleReset,
                                          }
                                        : undefined
                                }
                            />
                        </div>
                    </div>
                </div>
            );
        }

        return this.props.children;
    }
}
