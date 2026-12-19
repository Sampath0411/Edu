import { useState, type FormEvent } from 'react';
import { Navigate } from 'react-router-dom';
import { motion, useReducedMotion } from 'framer-motion';
import { Check, Fingerprint, KeyRound, ShieldCheck } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { homePathFor, ThemeToggle } from '../components/layout';
import { Button, Field, Input, Logo, Notice, PasswordInput, SegmentedControl } from '../components/ui';
import { normalizeRegNo } from '../lib/validation';
import { passkeysSupported } from '../lib/passkeys';
import { clearStoredQuickLogin, readStoredQuickLogin, type StoredQuickLogin } from '../lib/quickLogin';
import { consumeSessionExpired } from '../lib/sessionTimer';
import { consumeSessionReplaced } from '../lib/sessionGuard';
import { errorMessage } from '../lib/api';

type Mode = 'password' | 'passkey';

const EASE_OUT: [number, number, number, number] = [0.22, 1, 0.36, 1];
const ROLL = Array.from({ length: 14 }, (_, index) => index < 12);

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
  const reduceMotion = useReducedMotion();

  if (session && profile) {
    return <Navigate to={mustChangePassword ? '/change-password' : homePathFor(profile.role)} replace />;
  }

  const enter = (delay: number) =>
    reduceMotion
      ? { initial: false as const, animate: { opacity: 1, y: 0 } }
      : {
          initial: { opacity: 0, y: 18 },
          animate: { opacity: 1, y: 0 },
          transition: { duration: 0.6, delay, ease: EASE_OUT },
        };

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
    <div className="login-scene relative flex min-h-dvh flex-col overflow-hidden">
      {/* Register-paper backdrop */}
      <div className="pointer-events-none absolute inset-0" aria-hidden>
        <div className="login-rules" />
        <div className="login-margin" />
        <div className="login-sweep" />
        <div className="login-grain" />
      </div>

      <header className="relative z-20 mx-auto flex w-full max-w-[84rem] items-center justify-between px-5 pt-5 sm:px-8 sm:pt-6 lg:px-10">
        <Logo />
        <ThemeToggle />
      </header>

      <main className="relative z-10 mx-auto flex w-full max-w-[84rem] flex-1 flex-col justify-center px-5 pt-8 pb-10 sm:px-8 sm:pt-10 lg:px-10 lg:pt-4 lg:pb-14">
        <div className="grid items-center gap-10 lg:grid-cols-[minmax(0,1.05fr)_minmax(24rem,29rem)] lg:gap-14 xl:gap-20">
          {/* Editorial intro + register slip */}
          <section className="min-w-0">
            <motion.p {...enter(0.05)} className="login-kicker flex items-center gap-2.5">
              <span className="h-px w-8 bg-accent" aria-hidden />
              Attendance register
            </motion.p>

            <motion.h1
              {...enter(0.12)}
              className="mt-4 font-display text-[clamp(2.5rem,5vw,4.6rem)] leading-[0.94] font-semibold tracking-[-0.04em]"
            >
              Know where
              <br className="hidden sm:block" /> you{' '}
              <span className="relative inline-block text-accent">
                stand.
                <svg
                  aria-hidden
                  viewBox="0 0 200 12"
                  preserveAspectRatio="none"
                  className="absolute -bottom-[0.14em] left-0 h-[0.22em] w-full overflow-visible"
                >
                  <motion.path
                    d="M2 8.2C42 2.6 92 2 128 6.4 156 9.8 178 8.4 198 4.6"
                    fill="none"
                    stroke="currentColor"
                    strokeWidth={3.5}
                    strokeLinecap="round"
                    vectorEffect="non-scaling-stroke"
                    initial={reduceMotion ? { pathLength: 1 } : { pathLength: 0 }}
                    animate={{ pathLength: 1 }}
                    transition={reduceMotion ? { duration: 0 } : { duration: 0.75, delay: 0.5, ease: 'easeInOut' }}
                  />
                </svg>
              </span>
            </motion.h1>

            <motion.p {...enter(0.2)} className="mt-6 max-w-[33rem] text-base leading-relaxed text-ink-2 sm:text-[1.0625rem]">
              Mark attendance, see your percentage at a glance, and know exactly how many classes you can skip — or must attend.
            </motion.p>

            {/* Sample roll slip, desktop only */}
            <motion.div {...enter(0.3)} className="mt-9 hidden max-w-[31rem] lg:block">
              <div className="login-slip relative overflow-hidden rounded-[1.4rem] border border-line bg-surface p-5">
                <span className="login-slip-rule absolute inset-x-0 top-0" aria-hidden />
                <div className="flex items-start justify-between gap-4">
                  <div className="min-w-0">
                    <p className="login-kicker">Example period</p>
                    <p className="mt-2 font-display text-xl leading-tight font-semibold text-ink">Data Structures</p>
                    <p className="mt-1 text-sm text-muted">CSE A · Period 3 · LH-101</p>
                  </div>
                  <motion.span
                    aria-hidden
                    className="login-stamp shrink-0"
                    initial={reduceMotion ? false : { opacity: 0, scale: 1.5, rotate: -16 }}
                    animate={{ opacity: 1, scale: 1, rotate: -7 }}
                    transition={reduceMotion ? { duration: 0 } : { delay: 0.95, type: 'spring', stiffness: 320, damping: 17 }}
                  >
                    Present
                  </motion.span>
                </div>

                <div className="mt-5 flex items-end justify-between gap-6">
                  <div>
                    <div className="flex items-baseline gap-0.5">
                      <span className="tnum font-display text-[3.15rem] leading-none font-bold tracking-[-0.04em] text-ink">86</span>
                      <span className="font-display text-xl font-bold text-muted">%</span>
                    </div>
                    <p className="mt-1.5 text-[0.6875rem] font-semibold tracking-[0.16em] text-muted uppercase">Attendance</p>
                  </div>
                  <dl className="grid grid-cols-2 gap-x-6 text-right">
                    <div>
                      <dt className="text-[0.6875rem] font-semibold tracking-[0.14em] text-muted uppercase">Attended</dt>
                      <dd className="tnum mt-1 font-display text-lg font-bold text-ink">12/14</dd>
                    </div>
                    <div>
                      <dt className="text-[0.6875rem] font-semibold tracking-[0.14em] text-muted uppercase">Can skip</dt>
                      <dd className="tnum mt-1 font-display text-lg font-bold text-accent">2</dd>
                    </div>
                  </dl>
                </div>

                <div className="mt-5 flex gap-1.5" aria-hidden>
                  {ROLL.map((present, index) => (
                    <motion.span
                      key={index}
                      className={present ? 'login-pip login-pip--on' : 'login-pip'}
                      initial={reduceMotion ? false : { opacity: 0, scale: 0.55, y: 5 }}
                      animate={{ opacity: 1, scale: 1, y: 0 }}
                      transition={reduceMotion ? { duration: 0 } : { duration: 0.3, delay: 0.55 + index * 0.035, ease: EASE_OUT }}
                    >
                      {present ? <Check aria-hidden className="size-3.5" strokeWidth={3} /> : null}
                    </motion.span>
                  ))}
                </div>

                <p className="mt-4 border-t border-dashed border-line pt-3 text-xs leading-relaxed text-muted">
                  Every class is one tick. OD and medical leave count as present; the safe line is 80%.
                </p>
              </div>
            </motion.div>
          </section>

          {/* Sign-in slip */}
          <motion.section {...enter(0.18)} className="w-full min-w-0 max-w-[29rem] lg:max-w-none lg:justify-self-end">
            <div className="login-card relative p-5 sm:p-7">
              <div className="mb-5 border-b border-line pb-4">
                <p className="login-kicker">Roll call</p>
                <h2 className="mt-1.5 font-display text-[1.55rem] font-semibold tracking-tight">Open your register</h2>
              </div>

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
                <div className="mb-5">
                  <div className="rounded-2xl border border-accent/35 bg-accent-soft/70 p-5 text-center">
                    <span className="inline-flex size-16 items-center justify-center rounded-full bg-surface text-accent shadow-soft">
                      <Fingerprint aria-hidden className="size-8" strokeWidth={1.75} />
                    </span>
                    <p className="login-kicker mt-3">Fingerprint sign-in</p>
                    <p className="mt-1 truncate font-display text-xl leading-tight font-semibold text-ink">
                      {quick.fullName || quick.regNo}
                    </p>
                    <p className="mt-0.5 text-xs text-muted">{quick.regNo} · remembered on this device</p>
                    <Button
                      type="button"
                      size="lg"
                      fullWidth
                      className="mt-4"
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
                  <div className="mt-5 flex items-center gap-3 text-[0.6875rem] font-semibold tracking-[0.14em] text-muted uppercase">
                    <span className="h-px flex-1 bg-line" />
                    Or sign in another way
                    <span className="h-px flex-1 bg-line" />
                  </div>
                </div>
              ) : null}

              {supportsPasskeys ? (
                <div className="mb-5 flex justify-start">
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
                  <Button type="submit" size="lg" fullWidth loading={signingIn} className="mt-1">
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
                    Passkeys are optional and can be added any time in Settings.
                  </p>
                </div>
              )}
            </div>

            <div className="mt-4 flex items-start gap-2.5 border-t border-dashed border-line px-1 pt-4 text-[0.8125rem] leading-relaxed text-muted">
              <ShieldCheck aria-hidden className="mt-0.5 size-4.5 shrink-0 text-accent" />
              <p>
                Accounts are created by your college admin. If you forgot your password, ask your CR, LR or admin to reset it - you will
                get a new temporary password. Five wrong attempts lock sign-in for 10 minutes. Only one device can be signed in to an
                account at a time; signing in elsewhere signs this device out.
              </p>
            </div>
          </motion.section>
        </div>
      </main>
    </div>
  );
}
