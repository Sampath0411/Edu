import { useMemo, useState, type FormEvent } from 'react';
import { Check, LogOut, ShieldCheck, X } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { SessionTimer, ThemeToggle } from '../components/layout';
import { Button, Card, Field, Logo, Notice, PasswordInput, cx } from '../components/ui';
import { checkPassword, passwordStrength, validateNewPassword } from '../lib/validation';
import { errorMessage } from '../lib/api';

const RULES: { key: keyof ReturnType<typeof checkPassword>; label: string }[] = [
  { key: 'minLength', label: 'At least 12 characters' },
  { key: 'upper', label: 'One uppercase letter' },
  { key: 'lower', label: 'One lowercase letter' },
  { key: 'digit', label: 'One number' },
  { key: 'symbol', label: 'One symbol (like ! or #)' },
];

export default function ChangePasswordPage() {
  const { profile, changePassword, signOut } = useAuth();
  const [current, setCurrent] = useState('');
  const [next, setNext] = useState('');
  const [confirm, setConfirm] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [signingOut, setSigningOut] = useState(false);

  const checks = useMemo(() => checkPassword(next), [next]);
  const strength = useMemo(() => passwordStrength(next), [next]);
  const allOk = RULES.every((rule) => checks[rule.key]);

  async function handleSubmit(event: FormEvent) {
    event.preventDefault();
    setError(null);
    if (!current) {
      setError('Enter your current (temporary) password.');
      return;
    }
    const invalid = validateNewPassword(next);
    if (invalid) {
      setError(invalid);
      return;
    }
    if (next === current) {
      setError('Choose a new password that is different from your current one.');
      return;
    }
    if (next !== confirm) {
      setError('The two passwords do not match.');
      return;
    }
    if (next.toLowerCase().includes('attendance@2026') || next.toLowerCase() === 'password') {
      setError('Choose a password that is not easy to guess.');
      return;
    }
    setBusy(true);
    try {
      await changePassword(current, next);
    } catch (err) {
      setError(errorMessage(err, 'Could not change your password. Please try again.'));
    } finally {
      setBusy(false);
    }
  }

  const strengthColors = ['bg-danger', 'bg-danger', 'bg-warning', 'bg-accent', 'bg-safe'];

  return (
    <div className="relative flex min-h-dvh flex-col items-center justify-center px-4 py-10">
      <div className="absolute top-4 right-4 flex items-center gap-2">
        <SessionTimer />
        <ThemeToggle />
      </div>
      <div className="w-full max-w-md mt-10 sm:mt-0">
        <div className="mb-6 flex flex-col items-center text-center">
          <Logo />
        </div>

        <Card className="p-6 sm:p-7">
          <span className="mb-3 inline-flex size-11 items-center justify-center rounded-2xl bg-accent-soft text-accent">
            <ShieldCheck aria-hidden className="size-5.5" />
          </span>
          <h1 className="text-2xl">Choose your own password</h1>
          <p className="mt-1.5 text-[0.9375rem] text-muted">
            {profile?.full_name ? `Hi ${profile.full_name.split(' ')[0]}, y` : 'Y'}ou signed in with a temporary password
            {profile?.reg_no ? ` for ${profile.reg_no}` : ''}. Set a password only you know to continue.
          </p>

          <form onSubmit={handleSubmit} noValidate className="mt-5 space-y-4">
            {error ? (
              <Notice tone="danger" role="alert">
                {error}
              </Notice>
            ) : null}

            <Field
              label="Current password"
              htmlFor="current-password"
              hint="Enter the temporary password you just signed in with."
            >
              <PasswordInput
                id="current-password"
                value={current}
                onChange={(e) => setCurrent(e.target.value)}
                autoComplete="current-password"
                maxLength={128}
                autoFocus
                required
              />
            </Field>

            <Field label="New password" htmlFor="new-password">
              <PasswordInput
                id="new-password"
                value={next}
                onChange={(e) => setNext(e.target.value)}
                autoComplete="new-password"
                maxLength={128}
                required
              />
            </Field>

            <div aria-live="polite">
              <div className="mb-2 flex items-center justify-between gap-3">
                <span className="text-xs font-semibold text-muted">Password strength</span>
                <span className={cx('text-xs font-bold', allOk ? 'text-safe' : 'text-warning')}>{strength.label}</span>
              </div>
              <div className="grid grid-cols-4 gap-1.5" aria-hidden>
                {[0, 1, 2, 3].map((i) => (
                  <span key={i} className={cx('h-1.5 rounded-full', i < strength.score ? strengthColors[strength.score] : 'bg-surface-2')} />
                ))}
              </div>
              <ul className="mt-3 grid grid-cols-1 gap-1.5 sm:grid-cols-2">
                {RULES.map((rule) => {
                  const ok = checks[rule.key];
                  return (
                    <li key={rule.key} className={cx('flex items-center gap-1.5 text-sm', ok ? 'text-safe' : 'text-muted')}>
                      {ok ? <Check aria-hidden className="size-4 shrink-0" /> : <X aria-hidden className="size-4 shrink-0" />}
                      {rule.label}
                    </li>
                  );
                })}
              </ul>
            </div>

            <Field label="Confirm new password" htmlFor="confirm-password">
              <PasswordInput
                id="confirm-password"
                value={confirm}
                onChange={(e) => setConfirm(e.target.value)}
                autoComplete="new-password"
                maxLength={128}
                required
                aria-invalid={confirm.length > 0 && confirm !== next ? true : undefined}
              />
            </Field>
            {confirm.length > 0 && confirm !== next ? <p className="error-text -mt-2">The two passwords do not match.</p> : null}

            <Button
              type="submit"
              size="lg"
              fullWidth
              loading={busy}
              disabled={!current || !allOk || next === current || next !== confirm || confirm.length === 0}
            >
              Save password and continue
            </Button>
          </form>
        </Card>

        <div className="mt-4 flex justify-center">
          <Button
            variant="ghost"
            size="sm"
            icon={LogOut}
            loading={signingOut}
            onClick={async () => {
              setSigningOut(true);
              try {
                await signOut();
              } finally {
                setSigningOut(false);
              }
            }}
          >
            Sign out instead
          </Button>
        </div>
      </div>
    </div>
  );
}
