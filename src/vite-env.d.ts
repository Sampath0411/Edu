/// <reference types="vite/client" />
/// <reference types="vite-plugin-pwa/client" />

interface Window {
  /** Set by the inline startup splash in index.html; fades the splash out once React mounts. */
  __appReady?: () => void;
}
