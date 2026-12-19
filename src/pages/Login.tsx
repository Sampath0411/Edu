import { useState, type FormEvent } from 'react';
import { Navigate } from 'react-router-dom';
import { Fingerprint, KeyRound, ShieldCheck } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { homePathFor, ThemeToggle } from '../components/layout';
import { Button, Card, Field, Input, Logo, Notice, PasswordInput, SegmentedControl } from '../components/ui';
import { normalizeRegNo } from '../lib/validation';
import { passkeysSupported } from '../lib/passkeys';
import { errorMessage } from '../lib/api';

type Mode = 'password' | 'passkey';

export default function LoginPage() {
  const { session, profile, mustChangePassword, signInWithPassword, signInWithPasskey, signingIn } = useAuth();
  const [mode, setMode] = useState<Mode>('password');
  const [regNo, setRegNo] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const supportsPasskeys = passkeysSupported();

  if (session && profile) {
    return <Navigate to={mustChangePassword ? '/change-password' : homePathFor(profile.role)} replace />;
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
    if (!regNo.trim()) {
      setError('Enter your register number first, then use your passkey.');
      return;
    }
    try {
      await signInWithPasskey(regNo);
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
            <Notice tone="danger" className="mb-4">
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
              <Field label="Register number" htmlFor="regno-passkey" hint="Use the passkey saved on this device — fingerprint, face, or screen lock.">
                <Input
                  id="regno-passkey"
                  name="username"
                  value={regNo}
                  onChange={(e) => setRegNo(normalizeRegNo(e.target.value))}
                  placeholder="23CS101"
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
            Accounts are created by your college admin. If you forgot your password, ask your CR, LR or admin to reset it — you will get a
            new temporary password. Five wrong attempts lock sign-in for 10 minutes.
          </p>
        </div>
      </div>
    </div>
  );
}
