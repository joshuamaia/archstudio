import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  inject,
  input,
  signal,
} from '@angular/core';
import type { Subscription } from 'rxjs';
import { Api } from '../../core/api/api';
import type { AdvisorFocus, AiStatus, Answer } from '../../core/api/models';
import { TranslatePipe } from '../../core/i18n/i18n';
import { I18n } from '../../core/i18n/i18n';
import type { TextKey } from '../../core/i18n/en-US';
import { Notifier } from '../../core/notifier';
import { Loadable } from '../../shared/loadable';
import { renderMarkdown } from './markdown';

/** Ready-made questions about the results of the page. Optional: the page is complete without it. */
@Component({
  selector: 'app-ask-box',
  imports: [TranslatePipe],
  template: `
    <h2><i class="pi pi-sparkles" aria-hidden="true"></i> {{ 'ask.title' | t }}</h2>
    @if (ready()) {
      <div class="row">
        @for (q of questions(); track q) {
          <button type="button" class="btn" [disabled]="busy()" (click)="ask(q)">
            {{ q | t }}
          </button>
        }
        @if (busy()) {
          <button type="button" class="btn danger" (click)="stop()">
            {{ 'action.cancel' | t }}
          </button>
        }
      </div>
      @if (busy() && !text()) {
        <p class="muted" role="status">{{ 'advisor.thinking' | t }}</p>
      }
      @if (text()) {
        <article>
          <span class="tag primary">{{ 'ask.label' | t }}</span>
          <div class="markdown" [innerHTML]="html(text())"></div>
          @if (invalid().length) {
            <p class="notice warn">{{ 'advisor.invalid' | t: { codes: invalid().join(', ') } }}</p>
          }
        </article>
        <p class="muted small">
          {{ 'ask.notice' | t: { model: status.data()!.options.model } }}
        </p>
      }
    } @else {
      <p class="muted">{{ 'ask.off' | t }}</p>
    }
  `,
  styles: `
    :host {
      display: grid;
      gap: 0.75rem;
    }
    .btn {
      font-weight: 500;
      text-align: left;
    }
    article {
      border-left: 3px solid var(--primary);
      padding-left: 1rem;
      max-width: 76ch;
    }
    .small {
      font-size: 0.8125rem;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AskBox {
  readonly projectId = input.required<string>();
  readonly questions = input.required<TextKey[]>();
  readonly focus = input.required<AdvisorFocus>();
  protected readonly html = renderMarkdown;
  private readonly api = inject(Api);
  private readonly i18n = inject(I18n);
  private readonly notifier = inject(Notifier);
  private subscription?: Subscription;

  protected readonly status = new Loadable<AiStatus>();
  protected readonly ready = computed(() => this.status.data()?.availability === 'READY');
  protected readonly busy = signal(false);
  protected readonly text = signal('');
  protected readonly invalid = signal<string[]>([]);

  constructor() {
    this.status.load(this.api.aiStatus());
    inject(DestroyRef).onDestroy(() => this.subscription?.unsubscribe());
  }

  protected ask(question: TextKey): void {
    this.busy.set(true);
    this.text.set('');
    this.invalid.set([]);
    let references: Record<string, string> = {};
    let raw = '';
    this.subscription = this.api
      .ask(this.projectId(), this.i18n.t(question), null, this.focus())
      .subscribe({
        next: ({ name, data }) => {
          if (name === 'started') {
            references = (data as { references: Record<string, string> }).references;
          } else if (name === 'token') {
            raw += (data as { text: string }).text;
            this.text.set(
              raw.replace(/\[(C\d+)]/g, (code, key: string) =>
                references[key] ? `**${references[key]}**` : code,
              ),
            );
          } else if (name === 'completed') {
            const answer = data as Answer;
            this.text.set(answer.message.content);
            this.invalid.set(answer.invalidReferences);
          }
        },
        error: (error) => {
          this.busy.set(false);
          this.notifier.failure(error);
        },
        complete: () => this.busy.set(false),
      });
  }
  /** Closing the stream cancels the inference on the server. */
  protected stop(): void {
    this.subscription?.unsubscribe();
    this.busy.set(false);
  }
}
