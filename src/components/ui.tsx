import {
  forwardRef,
  useState,
  type ButtonHTMLAttributes,
  type InputHTMLAttributes,
  type ReactNode,
  type SelectHTMLAttributes,
  type TextareaHTMLAttributes,
} from 'react';
import { Check, Copy, Eye, EyeOff, LoaderCircle, type LucideIcon } from 'lucide-react';
import type { RiskState } from '../types';
import { formatPercent } from '../lib/attendance';

export function cx(...parts: (string | false | null | undefined)[]): string {
  return parts.filter(Boolean).join(' ');
}

// --- Button -----------------------------------------------------------------

type ButtonVariant = 'primary' | 'secondary' | 'ghost' | 'danger' | 'soft';
type ButtonSize = 'sm' | 'md' | 'lg';

const buttonVariants: Record<ButtonVariant, string> = {
  primary: 'bg-accent text-accent-ink hover:bg-accent-hover border border-transparent',
  secondary: 'bg-surface text-ink border border-line hover:border-accent hover:text-accent',
  ghost: 'bg-transparent text-ink-2 border border-transparent hover:bg-surface-2 hover:text-ink',
  danger: 'bg-danger text-white border border-transparent hover:brightness-95 dark:text-[#2a0c08]',
  soft: 'bg-accent-soft text-accent border border-transparent hover:brightness-95 dark:hover:brightness-110',
};

const buttonSizes: Record<ButtonSize, string> = {
  sm: 'min-h-9 px-3 py-1.5 text-sm rounded-lg gap-1.5',
  md: 'min-h-11 px-4 py-2.5 text-sm rounded-xl gap-2',
  lg: 'min-h-12 px-5 py-3 text-base rounded-xl gap-2',
};

export interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: ButtonVariant;
  size?: ButtonSize;
  loading?: boolean;
  fullWidth?: boolean;
  icon?: LucideIcon;
}

export const Button = forwardRef<HTMLButtonElement, ButtonProps>(function Button(
  { variant = 'primary', size = 'md', loading = false, fullWidth = false, icon: Icon, className, children, disabled, type = 'button', ...rest },
  ref,
) {
  return (
    <button
      ref={ref}
      type={type}
      disabled={disabled || loading}
      className={cx(
        'inline-flex select-none items-center justify-center font-semibold transition-[background-color,border-color,color] duration-100 active:scale-[0.985] disabled:pointer-events-none disabled:opacity-55',
        buttonVariants[variant],
        buttonSizes[size],
        fullWidth && 'w-full',
        className,
      )}
      {...rest}
    >
      {loading ? <LoaderCircle aria-hidden className="size-4 animate-spin" /> : Icon ? <Icon aria-hidden className="size-[1.15em]" /> : null}
      {children}
    </button>
  );
});

export const IconButton = forwardRef<HTMLButtonElement, ButtonHTMLAttributes<HTMLButtonElement> & { label: string }>(
  function IconButton({ label, className, children, type = 'button', ...rest }, ref) {
    return (
      <button
        ref={ref}
        type={type}
        aria-label={label}
        title={label}
        className={cx(
          'inline-flex size-10 shrink-0 items-center justify-center rounded-full border border-transparent bg-transparent text-ink-2 transition-colors duration-100 hover:bg-surface-2 hover:text-ink disabled:opacity-50',
          className,
        )}
        {...rest}
      >
        {children}
      </button>
    );
  },
);

// --- Surfaces ---------------------------------------------------------------

export function Card({ className, children, as: As = 'div' }: { className?: string; children: ReactNode; as?: 'div' | 'section' | 'article' | 'li' }) {
  return <As className={cx('card', className)}>{children}</As>;
}

export function SectionTitle({ id, title, subtitle, action }: { id?: string; title: string; subtitle?: string; action?: ReactNode }) {
  return (
    <div className="mb-3 flex flex-col gap-3 sm:flex-row sm:items-baseline sm:justify-between">
      <div className="min-w-0">
        <h2 id={id} className="text-xl leading-[1.3] font-semibold">{title}</h2>
        {subtitle ? <p className="mt-0.5 text-sm text-muted">{subtitle}</p> : null}
      </div>
      {action ? <div className="shrink-0">{action}</div> : null}
    </div>
  );
}

// --- Badges & risk pills ----------------------------------------------------

type Tone = 'neutral' | 'safe' | 'warning' | 'danger' | 'accent' | 'outline';

const toneClasses: Record<Tone, string> = {
  neutral: 'bg-neutral-soft text-neutral',
  safe: 'bg-safe-soft text-safe',
  warning: 'bg-warning-soft text-warning',
  danger: 'bg-danger-soft text-danger',
  accent: 'bg-accent-soft text-accent',
  outline: 'border border-line text-muted',
};

export function Badge({ tone = 'neutral', children, className, dot = false }: { tone?: Tone; children: ReactNode; className?: string; dot?: boolean }) {
  return (
    <span className={cx('inline-flex items-center gap-1.5 rounded-md px-2 py-1 text-xs leading-4 font-semibold whitespace-nowrap', toneClasses[tone], className)}>
      {dot ? <span aria-hidden className="size-1.5 rounded-full bg-current" /> : null}
      {children}
    </span>
  );
}

const riskTone: Record<RiskState, Tone> = { neutral: 'neutral', safe: 'safe', warning: 'warning', danger: 'danger' };
const riskLabel: Record<RiskState, string> = { neutral: 'No data', safe: 'Safe', warning: 'Warning', danger: 'At risk' };

export function riskToneFor(state: RiskState): Tone {
  return riskTone[state];
}

export function riskTextClass(state: RiskState): string {
  switch (state) {
    case 'safe':
      return 'text-safe';
    case 'warning':
      return 'text-warning';
    case 'danger':
      return 'text-danger';
    default:
      return 'text-muted';
  }
}

export function riskSoftClass(state: RiskState): string {
  switch (state) {
    case 'safe':
      return 'bg-safe-soft';
    case 'warning':
      return 'bg-warning-soft';
    case 'danger':
      return 'bg-danger-soft';
    default:
      return 'bg-neutral-soft';
  }
}

/** "78.6% · Warning" pill. Pass `percent={null}` for no-data. */
export function RiskPill({ state, percent, showLabel = true, size = 'md' }: { state: RiskState; percent: number | null; showLabel?: boolean; size?: 'sm' | 'md' }) {
  return (
    <span
      className={cx(
        'tnum inline-flex items-center gap-1.5 rounded-md font-semibold whitespace-nowrap',
        riskSoftClass(state),
        riskTextClass(state),
        size === 'sm' ? 'px-2 py-0.5 text-xs' : 'px-2.5 py-1 text-sm',
      )}
    >
      <span aria-hidden className="size-1.5 rounded-full bg-current" />
      {state === 'neutral' ? 'No classes yet' : `${formatPercent(percent)}${showLabel ? ` · ${riskLabel[state]}` : ''}`}
    </span>
  );
}

export function StatusDot({ state, className }: { state: RiskState; className?: string }) {
  return <span aria-hidden className={cx('inline-block size-2.5 shrink-0 rounded-full', riskTextClass(state), className)} style={{ backgroundColor: 'currentColor' }} />;
}

// --- Form controls ----------------------------------------------------------

export function Field({
  label,
  htmlFor,
  hint,
  error,
  children,
  className,
}: {
  label: string;
  htmlFor: string;
  hint?: ReactNode;
  error?: string | null;
  children: ReactNode;
  className?: string;
}) {
  return (
    <div className={className}>
      <label htmlFor={htmlFor} className="label">
        {label}
      </label>
      {children}
      {error ? (
        <p id={`${htmlFor}-error`} role="alert" className="error-text">
          {error}
        </p>
      ) : hint ? (
        <p id={`${htmlFor}-hint`} className="hint">
          {hint}
        </p>
      ) : null}
    </div>
  );
}

export const Input = forwardRef<HTMLInputElement, InputHTMLAttributes<HTMLInputElement>>(function Input(
  { className, ...rest },
  ref,
) {
  return <input ref={ref} className={cx('field', className)} {...rest} />;
});

export const Textarea = forwardRef<HTMLTextAreaElement, TextareaHTMLAttributes<HTMLTextAreaElement>>(function Textarea(
  { className, rows = 3, ...rest },
  ref,
) {
  return <textarea ref={ref} rows={rows} className={cx('field resize-y', className)} {...rest} />;
});

export const Select = forwardRef<HTMLSelectElement, SelectHTMLAttributes<HTMLSelectElement>>(function Select(
  { className, children, ...rest },
  ref,
) {
  return (
    <select ref={ref} className={cx('field appearance-none bg-[length:1rem] bg-[right_0.85rem_center] bg-no-repeat pr-9', className)} style={{ backgroundImage: "url(\"data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 20 20' fill='none' stroke='%235a6663' stroke-width='1.8' stroke-linecap='round' stroke-linejoin='round'%3E%3Cpath d='m5 7.5 5 5 5-5'/%3E%3C/svg%3E\")" }} {...rest}>
      {children}
    </select>
  );
});

export const PasswordInput = forwardRef<HTMLInputElement, InputHTMLAttributes<HTMLInputElement>>(function PasswordInput(
  { className, ...rest },
  ref,
) {
  const [visible, setVisible] = useState(false);
  return (
    <div className="relative">
      <input ref={ref} type={visible ? 'text' : 'password'} className={cx('field pr-12', className)} {...rest} />
      <button
        type="button"
        onClick={() => setVisible((v) => !v)}
        aria-label={visible ? 'Hide password' : 'Show password'}
        aria-pressed={visible}
        className="absolute inset-y-0 right-0 flex w-11 items-center justify-center rounded-r-xl text-muted transition-colors hover:text-ink"
      >
        {visible ? <EyeOff aria-hidden className="size-5" /> : <Eye aria-hidden className="size-5" />}
      </button>
    </div>
  );
});

export function Switch({
  checked,
  onChange,
  label,
  description,
  disabled,
}: {
  checked: boolean;
  onChange: (next: boolean) => void;
  label: string;
  description?: ReactNode;
  disabled?: boolean;
}) {
  return (
    <div className="flex items-start justify-between gap-4 py-3">
      <div className="min-w-0">
        <p className="font-semibold text-ink">{label}</p>
        {description ? <p className="mt-0.5 text-sm text-muted">{description}</p> : null}
      </div>
      <button
        type="button"
        role="switch"
        aria-checked={checked}
        aria-label={label}
        disabled={disabled}
        onClick={() => onChange(!checked)}
        className={cx(
          'relative mt-0.5 inline-flex h-7 w-12 shrink-0 items-center rounded-full border transition-colors disabled:opacity-50',
          checked ? 'border-accent bg-accent' : 'border-line-strong bg-surface-2',
        )}
      >
        <span
          aria-hidden
          className={cx(
            'inline-block size-5 rounded-full bg-white shadow-sm transition-transform dark:bg-[#eef1ea]',
            checked ? 'translate-x-6' : 'translate-x-1',
          )}
        />
      </button>
    </div>
  );
}

export function SegmentedControl<T extends string>({
  value,
  onChange,
  options,
  label,
  size = 'md',
}: {
  value: T;
  onChange: (next: T) => void;
  options: { value: T; label: string; icon?: LucideIcon }[];
  label: string;
  size?: 'sm' | 'md';
}) {
  return (
    <div role="group" aria-label={label} className="inline-flex rounded-xl border border-line bg-surface-2 p-1">

      {options.map((option) => {
        const active = option.value === value;
        const Icon = option.icon;
        return (
          <button
            key={option.value}
            type="button"
            aria-pressed={active}
            onClick={() => onChange(option.value)}
            className={cx(
              'inline-flex shrink-0 items-center justify-center gap-1.5 rounded-lg font-semibold whitespace-nowrap transition-colors',
              size === 'sm' ? 'min-h-8 px-2.5 text-xs' : 'min-h-10 px-3.5 text-sm',
              active ? 'bg-surface text-accent' : 'text-muted hover:text-ink',
            )}
          >
            {Icon ? <Icon aria-hidden className="size-4" /> : null}
            {option.label}
          </button>
        );
      })}
    </div>
  );
}

// --- Feedback states --------------------------------------------------------

export function Spinner({ className, label = 'Loading' }: { className?: string; label?: string }) {
  return (
    <span role="status" aria-label={label} className={cx('inline-flex items-center justify-center', className)}>
      <LoaderCircle aria-hidden className="size-5 animate-spin text-accent" />
    </span>
  );
}

export function Skeleton({ className }: { className?: string }) {
  return <div aria-hidden className={cx('skeleton', className)} />;
}

export function SkeletonCard({ lines = 3 }: { lines?: number }) {
  return (
    <div className="card space-y-3 p-5" aria-hidden>
      <Skeleton className="h-5 w-1/3" />
      {Array.from({ length: lines }).map((_, index) => (
        <Skeleton key={index} className={cx('h-4', index === lines - 1 ? 'w-2/3' : 'w-full')} />
      ))}
    </div>
  );
}

export function EmptyState({ icon: Icon, title, description, action }: { icon?: LucideIcon; title: string; description?: string; action?: ReactNode }) {
  return (
    <div className="flex flex-col items-center justify-center px-5 py-10 text-center">
      {Icon ? (
        <span className="mb-3 inline-flex size-12 items-center justify-center rounded-2xl bg-accent-soft text-accent">
          <Icon aria-hidden className="size-6" />
        </span>
      ) : null}
      <p className="font-display text-lg font-semibold text-ink">{title}</p>
      {description ? <p className="mt-1 max-w-sm text-sm text-muted">{description}</p> : null}
      {action ? <div className="mt-4">{action}</div> : null}
    </div>
  );
}

export function ErrorState({ message, onRetry, className }: { message: string; onRetry?: () => void; className?: string }) {
  return (
    <div role="alert" className={cx('card border-danger/40 p-5 text-center', className)}>
      <p className="font-semibold text-danger">Something went wrong</p>
      <p className="mt-1 text-sm text-ink-2">{message}</p>
      {onRetry ? (
        <Button variant="secondary" size="sm" className="mt-3" onClick={onRetry}>
          Try again
        </Button>
      ) : null}
    </div>
  );
}

/** Inline banner for notices/errors inside forms. */
export function Notice({ tone = 'accent', children, className, role }: { tone?: 'accent' | 'warning' | 'danger' | 'neutral'; children: ReactNode; className?: string; role?: string }) {
  const styles: Record<string, string> = {
    accent: 'border-accent/30 bg-accent-soft text-ink',
    warning: 'border-warning/35 bg-warning-soft text-ink',
    danger: 'border-danger/40 bg-danger-soft text-ink',
    neutral: 'border-line bg-surface-2 text-ink-2',
  };
  return <div role={role ?? (tone === 'danger' ? 'alert' : undefined)} className={cx('rounded-xl border px-4 py-3 text-sm leading-relaxed', styles[tone], className)}>{children}</div>;
}

// --- Misc -------------------------------------------------------------------

export function CopyButton({ text, label = 'Copy', className, size = 'sm' }: { text: string; label?: string; className?: string; size?: 'sm' | 'md' }) {
  const [copied, setCopied] = useState(false);
  async function copy() {
    try {
      await navigator.clipboard.writeText(text);
      setCopied(true);
      setTimeout(() => setCopied(false), 1800);
    } catch {
      setCopied(false);
    }
  }
  return (
    <Button type="button" variant="secondary" size={size} icon={copied ? Check : Copy} onClick={copy} aria-live="polite" className={className}>
      {copied ? 'Copied' : label}
    </Button>
  );
}

export function Logo({
  compact = false,
  className,
  wordmarkClassName,
}: {
  compact?: boolean;
  className?: string;
  wordmarkClassName?: string;
}) {
  return (
    <span className={cx('inline-flex items-center gap-2.5', className)}>
      <span aria-hidden className="relative inline-flex size-9 shrink-0 items-center justify-center rounded-xl bg-accent text-accent-ink">
        <svg viewBox="0 0 24 24" className="size-5" fill="none" stroke="currentColor" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round">
          <path d="M5 12.5l4.2 4.2L19 6.8" />
        </svg>
      </span>
      {!compact ? (
        <span className={cx('font-display text-lg leading-none font-bold tracking-tight text-ink', wordmarkClassName)}>
          Student<span className="text-accent"> Attendance</span>
        </span>
      ) : null}
    </span>
  );
}

export function Kbd({ children }: { children: ReactNode }) {
  return <kbd className="rounded-md border border-line bg-surface-2 px-1.5 py-0.5 font-sans text-xs font-semibold text-ink-2">{children}</kbd>;
}
