import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { Api } from '../../core/api/api';
import {
  AiModel,
  AiOptions,
  AiStatus,
  DIMENSIONS,
  Dimension,
  Rule,
  ScoreWeights,
  SEVERITIES,
} from '../../core/api/models';
import { I18n, LabelPipe, Language, TranslatePipe } from '../../core/i18n/i18n';
import { Notifier } from '../../core/notifier';
import { ThemeService } from '../../core/theme';
import { Loadable } from '../../shared/loadable';
import { StatusView } from '../../shared/ui/ui';

type Tab = 'ai' | 'rules' | 'weights' | 'appearance';

@Component({
  selector: 'app-settings',
  imports: [TranslatePipe, LabelPipe, StatusView],
  templateUrl: './settings.html',
  styles: `
    .tabs {
      display: flex;
      flex-wrap: wrap;
      gap: 0.4rem;
    }
    .narrow {
      max-width: 46rem;
    }
    .panel + .panel {
      margin-top: 1.25rem;
    }
    details {
      border-top: 1px solid var(--line);
    }
    summary {
      display: grid;
      grid-template-columns: 4rem minmax(0, 1fr) auto auto;
      gap: 0.75rem;
      align-items: baseline;
      padding: 0.65rem 0;
      cursor: pointer;
      list-style: none;
    }
    .rule {
      display: grid;
      gap: 0.75rem;
      padding: 0 0 1rem 4.75rem;
      dl {
        display: grid;
        gap: 0.1rem;
        font-size: 0.9rem;
        dt {
          font-weight: 650;
          margin-top: 0.4rem;
        }
      }
    }
    .weight {
      display: grid;
      grid-template-columns: 11rem minmax(0, 1fr) 3rem;
      gap: 1rem;
      align-items: center;
      padding: 0.35rem 0;
    }
    h2 + p {
      margin: 0.3rem 0 0.9rem;
    }
    .actions {
      margin-top: 1rem;
    }
    @media (max-width: 48rem) {
      .rule {
        padding-left: 0;
      }
      summary {
        grid-template-columns: 1fr auto;
      }
      .weight {
        grid-template-columns: 1fr 3rem;
        label {
          grid-column: 1 / -1;
        }
      }
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SettingsPage {
  protected readonly i18n = inject(I18n);
  protected readonly theme = inject(ThemeService);
  private readonly api = inject(Api);
  private readonly notifier = inject(Notifier);

  protected readonly tabs: Tab[] = ['ai', 'rules', 'weights', 'appearance'];
  protected readonly tab = signal<Tab>('ai');
  protected readonly severities = SEVERITIES.filter((s) => s !== 'INFO');
  protected readonly dimensions = DIMENSIONS;
  protected readonly ai = new Loadable<AiStatus>();
  protected readonly models = new Loadable<AiModel[]>();
  protected readonly rules = new Loadable<Rule[]>();
  protected readonly weights = new Loadable<ScoreWeights>();
  protected readonly options = signal<AiOptions | null>(null);
  protected readonly testing = signal(false);
  protected readonly testAnswer = signal('');
  protected readonly query = signal('');
  protected readonly visibleRules = computed(() => {
    const q = this.query().trim().toLowerCase();
    return (this.rules.data() ?? []).filter(
      (r) =>
        !q || `${r.id} ${r.text.name} ${this.i18n.label(r.category)}`.toLowerCase().includes(q),
    );
  });

  constructor() {
    this.connect();
    this.rules.load(this.api.rules());
    this.weights.load(this.api.weights());
  }

  /** Asks the server again whether Ollama answers and which models it has. */
  protected connect(): void {
    this.ai.load(this.api.aiStatus(), (s) => {
      this.options.set(s.options);
      if (s.availability === 'READY' || s.availability === 'MODEL_MISSING') {
        this.models.load(this.api.aiModels());
      }
    });
  }
  protected patch(change: Partial<AiOptions>): void {
    this.options.update((o) => ({ ...o!, ...change }));
  }
  protected number(
    key: 'contextTokens' | 'temperature' | 'maxOutputTokens' | 'timeoutSeconds',
    field: HTMLInputElement,
  ): void {
    if (field.validity.valid) {
      this.patch({ [key]: field.valueAsNumber });
    }
  }
  protected saveAi(): void {
    this.api.saveAiOptions(this.options()!).subscribe({
      next: () => {
        this.notifier.success('settings.saved');
        this.connect();
      },
      error: this.notifier.failure,
    });
  }
  protected test(): void {
    this.testing.set(true);
    this.testAnswer.set('');
    this.api.aiTest().subscribe({
      next: (r) => {
        this.testing.set(false);
        this.testAnswer.set(
          this.i18n.t('settings.testResult', {
            answer: r.answer,
            seconds: this.i18n.number(r.durationMs / 1000, 1),
          }),
        );
        this.connect();
      },
      error: (error) => {
        this.testing.set(false);
        this.notifier.failure(error);
      },
    });
  }

  protected saveRule(rule: Rule, change: Partial<Rule>): void {
    this.api.saveRule({ ...rule, ...change }).subscribe({
      next: (saved) => {
        this.rules.data.update((all) => all!.map((r) => (r.id === saved.id ? saved : r)));
        this.notifier.success('settings.ruleSaved', { id: saved.id });
      },
      error: (error) => {
        this.notifier.failure(error);
        this.rules.retry();
      },
    });
  }
  protected parameters(rule: Rule): { key: string; value: number }[] {
    return Object.keys(rule.defaults).map((key) => ({
      key,
      value: rule.parameters[key] ?? rule.defaults[key],
    }));
  }
  protected setParameter(rule: Rule, key: string, field: HTMLInputElement): void {
    if (field.validity.valid && field.value) {
      this.saveRule(rule, { parameters: { ...rule.parameters, [key]: field.valueAsNumber } });
    }
  }

  protected setWeight(d: Dimension, value: string): void {
    this.weights.data.update((w) => ({ ...w!, [d]: Number(value) }));
  }
  protected resetWeights(): void {
    this.weights.data.set(Object.fromEntries(DIMENSIONS.map((d) => [d, 1])) as ScoreWeights);
  }
  protected saveWeights(): void {
    this.api.saveWeights(this.weights.data()!).subscribe({
      next: () => this.notifier.success('settings.saved'),
      error: this.notifier.failure,
    });
  }
  protected async language(value: string): Promise<void> {
    await this.i18n.use(value as Language);
    this.rules.load(this.api.rules());
  }
}
