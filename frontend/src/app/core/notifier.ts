import { inject, Injectable } from '@angular/core';
import { ConfirmationService, MessageService } from 'primeng/api';
import { I18n } from './i18n/i18n';
import type { TextKey } from './i18n/en-US';
import { Problem } from './http/problem';

/** Toasts and confirmations. */
@Injectable({ providedIn: 'root' })
export class Notifier {
  private readonly messages = inject(MessageService);
  private readonly confirmations = inject(ConfirmationService);
  private readonly i18n = inject(I18n);

  success(key: TextKey, values?: Record<string, string | number>): void {
    this.messages.add({ severity: 'success', summary: this.i18n.t(key, values), life: 3500 });
  }

  warn(key: TextKey, values?: Record<string, string | number>): void {
    this.messages.add({ severity: 'warn', summary: this.i18n.t(key, values), life: 6000 });
  }

  /** Bound, so that it can be passed directly as an error callback. */
  readonly failure = (error: unknown): void => {
    this.messages.add({
      severity: 'error',
      summary: this.i18n.t('error.title'),
      detail: this.describe(error),
      life: 8000,
    });
  };

  describe(error: unknown): string {
    const problem = Problem.from(error);
    const fields = problem.fields.map((f) => `${f.field}: ${f.message}`).join('; ');
    return fields || this.i18n.dynamic(`error.${problem.code}`, problem.message);
  }

  confirm(title: TextKey, message: string, accept: () => void, danger = true): void {
    this.confirmations.confirm({
      header: this.i18n.t(title),
      message,
      acceptLabel: this.i18n.t(title),
      rejectLabel: this.i18n.t('action.cancel'),
      acceptButtonStyleClass: danger ? 'p-button-danger' : '',
      rejectButtonStyleClass: 'p-button-text',
      defaultFocus: 'reject',
      accept,
    });
  }
}
