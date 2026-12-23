import { animate, cubicBezier, useInView } from 'framer-motion';
import { useCallback, useEffect, useMemo, useRef, useState, type CSSProperties } from 'react';

const STYLE_FONT_NUMERIC: CSSProperties = { fontVariantNumeric: 'tabular-nums' };

const UNITS: [number, string][] = [
  [1e12, 'T'],
  [1e9, 'B'],
  [1e6, 'M'],
  [1e3, 'K'],
];

type Easing = 'linear' | 'easeOut' | 'expo' | 'spring';

const clamp01 = (value: number) => Math.min(1, Math.max(0, value));

const makeSpring = (overshoot: number) => {
  const log = Math.log(Math.min(0.5, Math.max(0.001, overshoot)));
  const zeta = -log / Math.sqrt(Math.PI * Math.PI + log * log);
  const damped = Math.PI / 0.52;
  const natural = damped / Math.sqrt(1 - zeta * zeta);
  const raw = (t: number) =>
    1 - Math.exp(-zeta * natural * t) * (Math.cos(damped * t) + ((zeta * natural) / damped) * Math.sin(damped * t));
  const residual = 1 - raw(1);
  return (t: number) => (t >= 1 ? 1 : raw(t) + residual * t * t * t);
};

const EASINGS: Record<Easing, (t: number) => number> = {
  linear: (t) => t,
  easeOut: cubicBezier(0.33, 1, 0.68, 1),
  expo: (t) => (t >= 1 ? 1 : (1 - Math.pow(2, -10 * t)) / (1 - Math.pow(2, -10))),
  spring: makeSpring(0.06),
};

const getDecimalPlaces = (num: number) => {
  const [coefficient, exponent = '0'] = num.toString().split('e');
  const fraction = coefficient.split('.')[1] ?? '';
  return Math.min(100, Math.max(0, fraction.length - Number(exponent)));
};

const unitFor = (value: number): [number, string] => UNITS.find(([size]) => Math.abs(value) >= size * 0.9995) ?? [1, ''];

const splitNumber = (value: number, decimals: number, compact: boolean) => {
  const [size, label] = compact ? unitFor(value) : [1, ''];
  const scaled = Math.abs(value) / size;
  const fixed = scaled.toFixed(decimals);
  const [int, frac = ''] = fixed.split('.');
  return { negative: value < 0 && Number(fixed) !== 0, int, frac, label };
};

const group = (int: string, separator: string) => (separator ? int.replace(/\B(?=(\d{3})+(?!\d))/g, separator) : int);

export interface CountUpProps {
  to: number;
  from?: number;
  direction?: 'up' | 'down';
  delay?: number;
  duration?: number;
  className?: string;
  style?: CSSProperties;
  startWhen?: boolean;
  separator?: string;
  prefix?: string;
  suffix?: string;
  easing?: Easing;
  decimals?: number;
  format?: 'standard' | 'compact';
  trigger?: 'view' | 'load';
  replayOnHover?: boolean;
  onStart?: () => void;
  onEnd?: () => void;
}

/**
 * React Bits CountUp (https://reactbits.dev/text-animations/count-up) adapted to
 * framer-motion and the app's reduced-motion rules. It respects
 * prefers-reduced-motion by jumping straight to the final value and exposes the
 * final formatted text to assistive tech.
 */
export default function CountUp({
  to,
  from = 0,
  direction = 'up',
  delay = 0,
  duration = 1.4,
  className = '',
  style,
  startWhen = true,
  separator = '',
  prefix = '',
  suffix = '',
  easing = 'easeOut',
  decimals,
  format = 'standard',
  trigger = 'view',
  replayOnHover = false,
  onStart,
  onEnd,
}: CountUpProps) {
  const ref = useRef<HTMLSpanElement>(null);
  const textRef = useRef<HTMLSpanElement>(null);
  const valueRef = useRef(direction === 'down' ? to : from);
  const startedRef = useRef(false);
  const runningRef = useRef(false);
  const inView = useInView(ref, { once: true, margin: '0px' });
  const [play, setPlay] = useState<{ id: number; from: number; to: number } | null>(null);

  const startValue = direction === 'down' ? to : from;
  const endValue = direction === 'down' ? from : to;
  const compact = format === 'compact';
  const numericDecimals = decimals ?? Math.max(getDecimalPlaces(from), getDecimalPlaces(to));
  const places = useMemo(() => {
    if (compact) {
      const [size, label] = unitFor(endValue);
      return decimals ?? (label ? (Math.abs(endValue) / size < 100 ? 1 : 0) : numericDecimals);
    }
    return numericDecimals;
  }, [compact, decimals, endValue, numericDecimals]);

  const formatValue = useCallback(
    (value: number) => {
      const parts = splitNumber(value, places, compact);
      const body = `${parts.negative ? '-' : ''}${group(parts.int, separator)}${parts.frac ? `.${parts.frac}` : ''}`;
      return `${prefix}${body}${parts.label}${suffix}`;
    },
    [places, compact, separator, prefix, suffix],
  );

  const initialText = useMemo(() => formatValue(startValue), [formatValue, startValue]);
  const finalText = formatValue(play ? play.to : endValue);

  const latestRef = useRef({ formatValue, onStart, onEnd, easing, duration: Math.max(0, duration), delay });
  useEffect(() => {
    latestRef.current = { formatValue, onStart, onEnd, easing, duration: Math.max(0, duration), delay };
  });

  useEffect(() => {
    if (textRef.current && !runningRef.current) {
      textRef.current.textContent = formatValue(valueRef.current);
    }
  }, [formatValue]);

  const active = trigger === 'load' || inView;
  useEffect(() => {
    if (!active || !startWhen) return;
    startedRef.current = true;
    setPlay((previous) => ({ id: (previous?.id ?? 0) + 1, from: valueRef.current, to: endValue }));
  }, [active, startWhen, endValue]);

  useEffect(() => {
    if (!play) return undefined;
    const live = latestRef.current;
    const ease = EASINGS[live.easing] ?? EASINGS.easeOut;
    const total = live.duration;
    const progress = (t: number) => (total > 0 ? clamp01(t / total) : 1);
    const render = (t: number) => {
      const value = t >= total ? play.to : play.from + (play.to - play.from) * ease(progress(t));
      valueRef.current = value;
      if (textRef.current) textRef.current.textContent = live.formatValue(value);
    };
    runningRef.current = true;
    if (typeof live.onStart === 'function') live.onStart();

    const finish = () => {
      render(Infinity);
      valueRef.current = play.to;
      runningRef.current = false;
      if (typeof latestRef.current.onEnd === 'function') latestRef.current.onEnd();
    };

    if (window.matchMedia?.('(prefers-reduced-motion: reduce)').matches) {
      finish();
      return undefined;
    }

    const controls = animate(0, total, {
      duration: total,
      delay: live.delay,
      ease: 'linear',
      onUpdate: render,
      onComplete: finish,
    });
    return () => {
      controls.stop();
      runningRef.current = false;
    };
  }, [play]);

  const replay = () => {
    if (!replayOnHover || runningRef.current || !startedRef.current) return;
    setPlay((previous) => ({ id: (previous?.id ?? 0) + 1, from: startValue, to: endValue }));
  };

  return (
    <span
      ref={ref}
      className={className}
      style={{ ...STYLE_FONT_NUMERIC, ...style }}
      onPointerEnter={replayOnHover ? replay : undefined}
      aria-label={finalText}
    >
      <span ref={textRef} aria-hidden="true">
        {initialText}
      </span>
    </span>
  );
}
