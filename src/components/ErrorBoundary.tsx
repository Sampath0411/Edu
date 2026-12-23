import { Component, type ErrorInfo, type ReactNode } from 'react';

interface ErrorBoundaryState {
  failed: boolean;
}

/**
 * Last-resort UI error boundary. Keeps a render crash from leaving a blank
 * white screen (and gives the inline startup splash a heading to reveal).
 */
export class ErrorBoundary extends Component<{ children: ReactNode }, ErrorBoundaryState> {
  state: ErrorBoundaryState = { failed: false };

  static getDerivedStateFromError(): ErrorBoundaryState {
    return { failed: true };
  }

  componentDidCatch(error: Error, info: ErrorInfo): void {
    console.error('Unexpected application error', error, info.componentStack);
  }

  render(): ReactNode {
    if (!this.state.failed) return this.props.children;
    return (
      <div
        role="alert"
        className="flex min-h-dvh flex-col items-center justify-center bg-bg px-4 py-10 text-ink"
      >
        <div className="card w-full max-w-md p-6 text-center sm:p-7">
          <p className="font-mono text-xs font-semibold tracking-wide text-danger uppercase">Student Attendance</p>
          <h1 className="mt-2 text-2xl">Something went wrong</h1>
          <p className="mt-2 text-[0.9375rem] text-muted">
            The app hit an unexpected error. Your saved attendance is safe. Reload to try again.
          </p>
          <button
            type="button"
            onClick={() => window.location.reload()}
            className="mt-5 inline-flex min-h-11 items-center justify-center rounded-full bg-accent px-5 text-sm font-semibold text-accent-ink transition-opacity hover:opacity-90"
          >
            Reload the app
          </button>
        </div>
      </div>
    );
  }
}
