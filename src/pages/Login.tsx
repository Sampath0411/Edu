import { useState, type FormEvent } from 'react';
import { Navigate } from 'react-router-dom';
import { Fingerprint, KeyRound, ShieldCheck, Sparkles } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { homePathFor, ThemeToggle } from '../components/layout';
import { Button, Card, Field, Input, Logo, Notice, PasswordInput, SegmentedControl } from '../components/ui';
import { normalizeRegNo } from '../lib/validation';
import { passkeysSupported } from '../lib/passkeys';
import { clearStoredQuickLogin, readStoredQuickLogin, type StoredQuickLogin } from '../lib/quickLogin';
import { consumeSessionExpired } from '../lib/sessionTimer';
import { consumeSessionReplaced } from '../lib/sessionGuard';
import { errorMessage } from '../lib/api';

type Mode = 'password' | 'passkey';

export default function LoginPage() {
  const { session, profile, mustChangePassword, signInWithPassword, signInWithPasskey, signInWithQuickLogin, signingIn } = useAuth();
  const [mode, setMode] = useState<Mode>('password');
  const [regNo, setRegNo] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [sessionExpired] = useState(() => consumeSessionExpired());
  const [sessionReplaced] = useState(() => consumeSessionReplaced());
  const [quick, setQuick] = useState<StoredQuickLogin | null>(() => readStoredQuickLogin());
  const supportsPasskeys = passkeysSupported();

  if (session && profile) {
    return <Navigate to={mustChangePassword ? '/change-password' : homePathFor(profile.role)} replace />;
  }

  async function handleQuick() {
    setError(null);
    try {
      await signInWithQuickLogin();
    } catch (err) {
      setQuick(readStoredQuickLogin());
      setError(errorMessage(err, 'Quick sign-in failed. Sign in with your password instead.'));
    }
  }

  function forgetQuickDevice() {
    clearStoredQuickLogin();
    setQuick(null);
    setError(null);
  }

  async function handlePassword(event: FormEvent) {
    event.preventDefault();
    setError(null);
    if (!regNo.trim()) {
      setError('Enter your register number.');
      return;
    }
    if (!password) {
      setError('Enter your password.');
      return;
    }
    try {
      await signInWithPassword(regNo, password);
    } catch (err) {
      setError(errorMessage(err, 'Sign-in failed. Please try again.'));
    }
  }

  async function handlePasskey() {
    setError(null);
    try {
      await signInWithPasskey(regNo.trim());
    } catch (err) {
      setError(errorMessage(err, 'Passkey sign-in failed. Try your password instead.'));
    }
  }

  return (
    <div className="relative flex min-h-dvh flex-col items-center justify-center px-4 py-10">
      <div className="absolute top-4 right-4">
        <ThemeToggle />
      </div>

      <div className="w-full max-w-md">
        <div className="mb-6 flex flex-col items-center text-center">
          <Logo />
          <h1 className="mt-6 text-3xl sm:text-4xl">Know where you stand.</h1>
          <p className="mt-2 max-w-sm text-[0.9375rem] text-muted">
            Mark attendance, see your percentage at a glance, and know exactly how many classes you can skip — or must attend.
          </p>
        </div>

        <Card className="p-6 sm:p-7">
          {sessionReplaced ? (
            <Notice tone="warning" className="mb-5" role="status">
              You were signed out because this account signed in on another device. Only one device can be signed in at a time - sign in
              here again if you want to use this device instead.
            </Notice>
          ) : sessionExpired ? (
            <Notice tone="warning" className="mb-5" role="status">
              You were signed out automatically because the 3-minute session limit ended. Sign in again to continue.
            </Notice>
          ) : null}
          {quick ? (
            <div className="mb-5 rounded-2xl border border-accent/35 bg-accent-soft/70 p-4">
              <div className="flex items-center gap-3">
                <span className="inline-flex size-10 shrink-0 items-center justify-center rounded-xl bg-surface text-accent">
                  <Sparkles aria-hidden className="size-5" />
                </span>
                <div className="min-w-0 flex-1">
                  <p className="truncate font-semibold text-ink">{quick.fullName || quick.regNo}</p>
                  <p className="text-xs text-muted">
                    {quick.regNo} · quick sign-in remembered on this device
                  </p>
                </div>
              </div>
              <Button
                type="button"
                size="lg"
                fullWidth
                className="mt-3.5"
                icon={Fingerprint}
                loading={signingIn}
                onClick={() => void handleQuick()}
              >
                Continue as {quick.regNo}
              </Button>
              <p className="mt-2.5 text-center text-xs text-muted">
                Not you?{' '}
                <button
                  type="button"
                  className="font-semibold text-accent underline underline-offset-2 hover:text-accent-hover"
                  onClick={forgetQuickDevice}
                  disabled={signingIn}
                >
                  Sign in with your password instead
                </button>
              </p>
            </div>
          ) : null}

          {supportsPasskeys ? (
            <div className="mb-5 flex justify-center">
              <SegmentedControl<Mode>
                label="Sign-in method"
                value={mode}
                onChange={(next) => {
                  setMode(next);
                  setError(null);
                }}
                options={[
                  { value: 'password', label: 'Password', icon: KeyRound },
                  { value: 'passkey', label: 'Passkey', icon: Fingerprint },
                ]}
              />
            </div>
          ) : null}

          {error ? (
            <Notice tone="danger" className="mb-4" role="alert">
              {error}
            </Notice>
          ) : null}

          {mode === 'password' || !supportsPasskeys ? (
            <form onSubmit={handlePassword} noValidate className="space-y-4">
              <Field label="Register number" htmlFor="regno" hint="For example 23CS101 — find it on your ID card.">
                <Input
                  id="regno"
                  name="username"
                  value={regNo}
                  onChange={(e) => setRegNo(normalizeRegNo(e.target.value))}
                  placeholder="23CS101"
                  autoComplete="username"
                  autoCapitalize="characters"
                  autoCorrect="off"
                  spellCheck={false}
                  inputMode="text"
                  enterKeyHint="next"
                  aria-invalid={error ? true : undefined}
                  className="tracking-wide uppercase"
                  maxLength={32}
                  required
                />
              </Field>
              <Field label="Password" htmlFor="password">
                <PasswordInput
                  id="password"
                  name="password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  autoComplete="current-password"
                  enterKeyHint="go"
                  maxLength={128}
                  required
                />
              </Field>
              <Button type="submit" size="lg" fullWidth loading={signingIn}>
                Sign in
              </Button>
            </form>
          ) : (
            <div className="space-y-4">
              <Field
                label="Register number (optional)"
                htmlFor="regno-passkey"
                hint="Leave blank to pick a passkey saved for this site — fingerprint, face, or screen lock."
              >
                <Input
                  id="regno-passkey"
                  name="username"
                  value={regNo}
                  onChange={(e) => setRegNo(normalizeRegNo(e.target.value))}
                  placeholder="Leave blank to choose a passkey"
                  autoComplete="username webauthn"
                  autoCapitalize="characters"
                  autoCorrect="off"
                  spellCheck={false}
                  className="tracking-wide uppercase"
                  maxLength={32}
                />
              </Field>
              <Button type="button" size="lg" fullWidth loading={signingIn} icon={Fingerprint} onClick={handlePasskey}>
                Continue with passkey
              </Button>
              <p className="text-center text-sm text-muted">
                Passkeys are set up after signing in with your password, under Settings → Security.
              </p>
            </div>
          )}
        </Card>

        <div className="mt-5 flex items-start gap-2.5 rounded-2xl border border-line bg-surface/60 px-4 py-3 text-sm text-muted">
          <ShieldCheck aria-hidden className="mt-0.5 size-4.5 shrink-0 text-accent" />
          <p>
            Accounts are created by your college admin. If you forgot your password, ask your CR, LR or admin to reset it - you will get a
            new temporary password. Five wrong attempts lock sign-in for 10 minutes. Only one device can be signed in to an account at a
            time; signing in elsewhere signs this device out.
          </p>
        </div>
      </div>
    </div>
  );
}
