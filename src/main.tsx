import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { BrowserRouter } from 'react-router-dom';
import { QueryClientProvider } from '@tanstack/react-query';
import '@fontsource-variable/red-hat-display';
import '@fontsource-variable/commissioner';
import '@fontsource-variable/red-hat-mono';
import './index.css';
import App from './App';
import { ThemeProvider } from './context/ThemeProvider';
import { LiquidGlassBackdrop } from './components/LiquidGlassBackdrop';
import { AuthProvider } from './context/AuthContext';
import { ToastProvider } from './components/overlays';
import { ErrorBoundary } from './components/ErrorBoundary';
import { queryClient } from './lib/queryClient';

const rootElement = document.getElementById('root');
if (!rootElement) throw new Error('Root element #root was not found in index.html');

createRoot(rootElement).render(
  <StrictMode>
    <ErrorBoundary>
      <QueryClientProvider client={queryClient}>
        <ThemeProvider>
          <LiquidGlassBackdrop />
          <div className="relative z-10">
            <ToastProvider>
              <AuthProvider>
                <BrowserRouter>
                  <App />
                </BrowserRouter>
              </AuthProvider>
            </ToastProvider>
          </div>
        </ThemeProvider>
      </QueryClientProvider>
    </ErrorBoundary>
  </StrictMode>,
);
