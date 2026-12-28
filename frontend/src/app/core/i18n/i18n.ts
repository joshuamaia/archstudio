import { computed, inject, Injectable, Pipe, PipeTransform, signal } from '@angular/core';
import type { Dictionary, TextKey } from './en-US';

export type Language = 'pt-BR' | 'en-US';
const STORAGE = 'archstudio.language';

/** Signal based translations. Changing the language updates the interface without reloading the page. */
@Injectable({ providedIn: 'root' })
export class I18n {
  private readonly dictionary = signal<Partial<Dictionary>>({});
  private readonly current = signal<Language>('pt-BR');
  readonly language = this.current.asReadonly();
  private readonly decimals = computed(() => {
    const language = this.current();
    return [0, 1, 2, 3].map((d) => new Intl.NumberFormat(language, { maximumFractionDigits: d }));
  });

  async initialise(): Promise<void> {
    const saved = localStorage.getItem(STORAGE);
    await this.use(
      saved === 'en-US' || saved === 'pt-BR'
        ? saved
        : navigator.language.startsWith('pt')
          ? 'pt-BR'
          : 'en-US',
    );
  }

  async use(language: Language): Promise<void> {
    const texts =
      language === 'pt-BR' ? (await import('./pt-BR')).ptBR : (await import('./en-US')).enUS;
    this.dictionary.set(texts);
    this.current.set(language);
    localStorage.setItem(STORAGE, language);
    document.documentElement.lang = language;
  }

  t(key: TextKey, values?: Record<string, string | number>): string {
    return this.interpolate(this.dictionary()[key] ?? key, values);
  }

  /** For keys that depend on server data, such as enum values. Returns the fallback when there is no translation. */
  dynamic(key: string, fallback: string): string {
    return (this.dictionary() as Record<string, string>)[key] ?? fallback;
  }

  /** Label of an enum constant sent by the API. */
  label(value: string | null | undefined): string {
    return value ? this.dynamic(`enum.${value}`, value.replaceAll('_', ' ').toLowerCase()) : '—';
  }

  number(value: number | null | undefined, digits = 0): string {
    return value === null || value === undefined ? '—' : this.decimals()[digits].format(value);
  }

  percent(ratio: number | null | undefined, digits = 0): string {
    return ratio === null || ratio === undefined ? '—' : `${this.number(ratio * 100, digits)}%`;
  }

  /** XXX is the ISO code for "no currency": prices typed on components do not declare one. */
  money(value: number | null | undefined, currency: string): string {
    if (value === null || value === undefined) {
      return '—';
    }
    return currency === 'XXX' || !/^[A-Z]{3}$/.test(currency)
      ? this.number(value, 2)
      : new Intl.NumberFormat(this.current(), { style: 'currency', currency }).format(value);
  }

  date(value: string, time = true): string {
    return new Intl.DateTimeFormat(
      this.current(),
      time ? { dateStyle: 'short', timeStyle: 'short' } : { dateStyle: 'medium' },
    ).format(new Date(value));
  }

  private interpolate(text: string, values?: Record<string, string | number>): string {
    return values
      ? text.replace(/\{(\w+)}/g, (match, name: string) => String(values[name] ?? match))
      : text;
  }
}

/** Impure on purpose: it reads signals, so it is only evaluated when the view is dirty. */
@Pipe({ name: 't', pure: false })
export class TranslatePipe implements PipeTransform {
  private readonly i18n = inject(I18n);

  transform(key: TextKey, values?: Record<string, string | number>): string {
    return this.i18n.t(key, values);
  }
}

@Pipe({ name: 'label', pure: false })
export class LabelPipe implements PipeTransform {
  private readonly i18n = inject(I18n);

  transform(value: string | null | undefined): string {
    return this.i18n.label(value);
  }
}
