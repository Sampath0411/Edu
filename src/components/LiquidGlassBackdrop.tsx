import { useEffect, useRef } from 'react';
import { useTheme } from '../context/ThemeProvider';

const ORBS = [
  {
    className: 'liquid-glass-orb liquid-glass-orb--a',
    config: {
      cornerRadius: 160,
      zRadius: 90,
      blurAmount: 0.35,
      refraction: 0.88,
      chromAberration: 0.08,
      edgeHighlight: 0.18,
      specular: 0.65,
      fresnel: 1,
      tintStrength: 0.32,
      saturation: 0.18,
      shadowOpacity: 0.32,
      shadowSpread: 18,
    },
  },
  {
    className: 'liquid-glass-orb liquid-glass-orb--b',
    config: {
      cornerRadius: 110,
      zRadius: 70,
      blurAmount: 0.22,
      refraction: 0.78,
      chromAberration: 0.06,
      edgeHighlight: 0.16,
      specular: 0.55,
      fresnel: 0.95,
      tintStrength: 0.28,
      saturation: 0.12,
      shadowOpacity: 0.28,
      shadowSpread: 16,
      bevelMode: 1,
    },
  },
  {
    className: 'liquid-glass-orb liquid-glass-orb--c',
    config: {
      cornerRadius: 140,
      zRadius: 80,
      blurAmount: 0.3,
      refraction: 0.84,
      chromAberration: 0.07,
      edgeHighlight: 0.15,
      specular: 0.6,
      fresnel: 0.95,
      tintStrength: 0.3,
      saturation: 0.14,
      shadowOpacity: 0.26,
      shadowSpread: 16,
    },
  },
];

/**
 * Ambient WebGL liquid-glass layer used only by the standalone Liquid glass
 * theme. It wraps a single `@ybouane/liquidglass` root whose direct children
 * are the aurora scene and the glass orbs, leaving the app DOM interactive
 * above it.
 */
export function LiquidGlassBackdrop() {
  const { theme } = useTheme();
  const rootRef = useRef<HTMLDivElement>(null);
  const orbRefs = useRef<(HTMLDivElement | null)[]>([]);

  useEffect(() => {
    if (theme !== 'liquid-glass') return undefined;
    const root = rootRef.current;
    if (!root) return undefined;
    // Keep the CSS glass surfaces and skip WebGL when the user prefers reduced motion.
    if (window.matchMedia?.('(prefers-reduced-motion: reduce)').matches) return undefined;
    let cancelled = false;
    let instance: { destroy: () => void } | null = null;

    const start = async () => {
      // Wait one frame so the html.liquid-glass class has been applied and the
      // fixed root has a measurable viewport size.
      await new Promise<void>((resolve) => requestAnimationFrame(() => resolve()));
      if (cancelled) return;
      const glassElements = orbRefs.current.filter((el): el is HTMLDivElement => Boolean(el && el.parentElement === root));
      if (glassElements.length === 0) return;
      try {
        if (document.fonts?.ready) await document.fonts.ready;
        if (cancelled) return;
        const mod = await import('@ybouane/liquidglass');
        if (cancelled) return;
        instance = await mod.LiquidGlass.init({
          root,
          glassElements,
          defaults: {
            blurAmount: 0.3,
            refraction: 0.85,
            chromAberration: 0.07,
            edgeHighlight: 0.16,
            specular: 0.6,
            fresnel: 0.95,
            tintStrength: 0.3,
            saturation: 0.15,
            shadowOpacity: 0.3,
            shadowSpread: 16,
          },
        });
        if (cancelled) {
          instance.destroy();
          instance = null;
        }
      } catch (error) {
        // CSS glass surfaces remain usable if WebGL or capture is unavailable.
        console.warn('Liquid glass WebGL effect unavailable', error);
      }
    };

    void start();
    return () => {
      cancelled = true;
      instance?.destroy();
      instance = null;
    };
  }, [theme]);

  return (
    <div className="liquid-glass-stage" ref={rootRef} aria-hidden="true">
      <div className="liquid-glass-scene">
        <div className="liquid-glass-scene__blob liquid-glass-scene__blob--mint" />
        <div className="liquid-glass-scene__blob liquid-glass-scene__blob--indigo" />
        <div className="liquid-glass-scene__blob liquid-glass-scene__blob--coral" />
      </div>
      {ORBS.map((orb, index) => (
        <div
          key={orb.className}
          ref={(el) => {
            orbRefs.current[index] = el;
          }}
          className={orb.className}
          data-config={JSON.stringify(orb.config)}
        />
      ))}
    </div>
  );
}
