import { provideHttpClient, withInterceptors } from '@angular/common/http';
import {
  ApplicationConfig,
  inject,
  provideAppInitializer,
  provideBrowserGlobalErrorListeners,
} from '@angular/core';
import {
  provideRouter,
  withComponentInputBinding,
  withInMemoryScrolling,
  withRouterConfig,
} from '@angular/router';
import { definePreset } from '@primeuix/themes';
import Aura from '@primeuix/themes/aura';
import { ConfirmationService, MessageService } from 'primeng/api';
import { providePrimeNG } from 'primeng/config';
import { routes } from './app.routes';
import { languageInterceptor, problemInterceptor } from './core/http/interceptors';
import { I18n } from './core/i18n/i18n';
import { ThemeService } from './core/theme';

const Blueprint = definePreset(Aura, {
  primitive: { borderRadius: { md: '4px', lg: '6px', xl: '8px' } },
  semantic: {
    primary: {
      50: '#eef3fe',
      100: '#d9e4fd',
      200: '#b6ccfb',
      300: '#8aacf7',
      400: '#5b8cff',
      500: '#2457d6',
      600: '#1d49b8',
      700: '#1b3f9c',
      800: '#1a357c',
      900: '#182d63',
      950: '#101d40',
    },
    colorScheme: {
      light: {
        surface: {
          0: '#ffffff',
          50: '#f6f8fa',
          100: '#eaeff4',
          200: '#d8e0e9',
          300: '#b9c5d2',
          400: '#8695a6',
          500: '#5b6b7f',
          600: '#45566b',
          700: '#33424f',
          800: '#212d3a',
          900: '#14202e',
          950: '#0b131d',
        },
      },
      dark: {
        surface: {
          0: '#ffffff',
          50: '#e8eef6',
          100: '#cdd8e6',
          200: '#a9b9cc',
          300: '#8a9cb3',
          400: '#6b7f98',
          500: '#4c5f78',
          600: '#33445b',
          700: '#26354a',
          800: '#1b2738',
          900: '#131c2b',
          950: '#0d1420',
        },
        primary: {
          color: '#7aa2ff',
          contrastColor: '#0b1630',
          hoverColor: '#9bb9ff',
          activeColor: '#b9ceff',
        },
      },
    },
  },
});

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideHttpClient(withInterceptors([languageInterceptor, problemInterceptor])),
    provideRouter(
      routes,
      withComponentInputBinding(),
      withRouterConfig({ paramsInheritanceStrategy: 'always' }),
      withInMemoryScrolling({ scrollPositionRestoration: 'top' }),
    ),
    providePrimeNG({
      theme: {
        preset: Blueprint,
        options: {
          darkModeSelector: '[data-theme="dark"]',
          cssLayer: { name: 'primeng', order: 'primeng' },
        },
      },
    }),
    MessageService,
    ConfirmationService,
    provideAppInitializer(() => {
      inject(ThemeService);
      return inject(I18n).initialise();
    }),
  ],
};
