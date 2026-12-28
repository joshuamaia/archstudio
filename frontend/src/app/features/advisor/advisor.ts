import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  effect,
  ElementRef,
  inject,
  input,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import type { Subscription } from 'rxjs';
import { Api } from '../../core/api/api';
import type { AiStatus, Answer, ChatMessage, Conversation } from '../../core/api/models';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import type { TextKey } from '../../core/i18n/en-US';
import { Notifier } from '../../core/notifier';
import { Loadable } from '../../shared/loadable';
import { StatusView } from '../../shared/ui/ui';
import { renderMarkdown } from './markdown';

const SUGGESTIONS: TextKey[] = [
  'advisor.q1',
  'advisor.q2',
  'advisor.q3',
  'advisor.q4',
  'advisor.q5',
  'advisor.q6',
];

@Component({
  selector: 'app-advisor',
  imports: [RouterLink, TranslatePipe, LabelPipe, StatusView],
  template: `
    <div class="page">
      <div class="page-head">
        <div>
          <h1>{{ 'advisor.title' | t }}</h1>
          <p>{{ 'advisor.subtitle' | t }}</p>
        </div>
        @if (status.data(); as s) {
          <span
            class="tag"
            [class.good]="s.availability === 'READY'"
            [class.warn]="s.availability !== 'READY'"
            >{{ s.availability | label
            }}{{ s.availability === 'READY' ? ' · ' + s.options.model : '' }}</span
          >
        }
      </div>
      <app-status [state]="status" />
      @if (status.data(); as s) {
        @if (s.availability !== 'READY') {
          <div class="notice warn">
            <i class="pi pi-info-circle" aria-hidden="true"></i>
            <div>
              <strong>{{ i18n.dynamic('advisor.' + s.availability, '') }}</strong>
              <p>{{ 'advisor.stillWorks' | t }}</p>
            </div>
            <a class="btn" routerLink="/settings">{{ 'nav.settings' | t }}</a>
          </div>
        }
        <div class="split">
          <aside class="stack">
            <section class="panel">
              <header>
                <h2>{{ 'advisor.conversations' | t }}</h2>
                <button type="button" class="btn" (click)="fresh()">
                  <i class="pi pi-plus" aria-hidden="true"></i>{{ 'advisor.new' | t }}
                </button>
              </header>
              <ul class="plain">
                @for (c of conversations.data(); track c.id) {
                  <li>
                    <button
                      type="button"
                      class="open"
                      [attr.aria-current]="c.id === conversation()"
                      (click)="open(c.id)"
                    >
                      {{ c.title }}</button><button
                      type="button"
                      class="btn quiet icon"
                      [attr.aria-label]="('action.delete' | t) + ' ' + c.title"
                      (click)="remove(c)"
                    >
                      <i class="pi pi-trash" aria-hidden="true"></i>
                    </button>
                  </li>
                } @empty {
                  <li class="muted">{{ 'advisor.noConversations' | t }}</li>
                }
              </ul>
            </section>
            @if (saved.data()?.length) {
              <section class="panel">
                <h2>{{ 'advisor.saved' | t }}</h2>
                @for (m of saved.data(); track m.id) {
                  <details>
                    <summary>{{ m.content.slice(0, 80) }}…</summary>
                    <div class="markdown" [innerHTML]="html(m.content)"></div>
                  </details>
                }
              </section>
            }
          </aside>
          <section class="panel chat">
            <div
              class="messages"
              #scroller
              tabindex="0"
              [attr.aria-label]="'advisor.messages' | t"
              role="log"
            >
              @for (m of messages(); track m.id) {
                <article [class.user]="m.user">
                  <h3 class="sr-only">{{ (m.user ? 'advisor.you' : 'advisor.assistant') | t }}</h3>
                  @if (m.user) {
                    <p>{{ m.content }}</p>
                  } @else {
                    <div class="markdown" [innerHTML]="html(m.content)"></div>
                    @if (!m.complete) {
                      <p class="notice warn">{{ 'advisor.incomplete' | t }}</p>
                    }
                    @if (invalid()[m.id]?.length) {
                      <p class="notice warn">
                        {{ 'advisor.invalid' | t: { codes: invalid()[m.id].join(', ') } }}
                      </p>
                    }
                    <footer>
                      <button type="button" class="btn quiet" (click)="copy(m)">
                        <i class="pi pi-copy" aria-hidden="true"></i>{{ 'action.copy' | t }}</button
                      ><button
                        type="button"
                        class="btn quiet"
                        [attr.aria-pressed]="m.saved"
                        (click)="save(m)"
                      >
                        <i class="pi pi-bookmark" aria-hidden="true"></i
                        >{{ (m.saved ? 'advisor.unsave' : 'advisor.save') | t }}
                      </button>
                      @if (m.durationMs) {
                        <small class="muted"
                          >{{ m.model }} · {{ i18n.number(m.durationMs / 1000, 1) }} s ·
                          {{ i18n.number(m.completionTokens) }} tokens</small
                        >
                      }
                    </footer>
                  }
                </article>
              }
              @if (busy()) {
                <article aria-live="polite">
                  @if (partial()) {
                    <div class="markdown" [innerHTML]="html(partial())"></div>
                  } @else {
                    <p class="muted">{{ 'advisor.thinking' | t }}</p>
                  }
                </article>
              } @else if (!messages().length) {
                <div class="welcome">
                  <h2>{{ 'advisor.welcome' | t }}</h2>
                  <p class="muted">{{ 'advisor.welcomeText' | t }}</p>
                  <div class="suggestions">
                    @for (q of suggestions; track q) {
                      <button
                        type="button"
                        class="btn"
                        [disabled]="!ready()"
                        (click)="send(i18n.t(q))"
                      >
                        {{ q | t }}
                      </button>
                    }
                  </div>
                </div>
              }
            </div>
            @if (truncated()) {
              <p class="muted small">{{ 'advisor.truncated' | t }}</p>
            }
            <form (submit)="$event.preventDefault(); send(question())">
              <textarea
                class="input"
                rows="2"
                maxlength="2000"
                [disabled]="!ready()"
                [attr.aria-label]="'advisor.ask' | t"
                [placeholder]="'advisor.ask' | t"
                [value]="question()"
                (input)="question.set($any($event.target).value)"
                (keydown.enter)="enter($event)"
              ></textarea>
              @if (busy()) {
                <button type="button" class="btn danger" (click)="stop()">
                  <i class="pi pi-stop" aria-hidden="true"></i>{{ 'action.cancel' | t }}
                </button>
              } @else {
                <button class="btn primary" [disabled]="!ready() || !question().trim()">
                  <i class="pi pi-send" aria-hidden="true"></i>{{ 'advisor.send' | t }}
                </button>
              }
            </form>
            <p class="muted small">{{ 'advisor.notice' | t }}</p>
          </section>
        </div>
      }
    </div>
  `,
  styles: `
    .notice {
      align-items: center;
      .btn {
        margin-left: auto;
      }
    }
    li {
      display: grid;
      grid-template-columns: minmax(0, 1fr) auto;
      align-items: center;
    }
    .open {
      text-align: left;
      border: 0;
      background: none;
      color: inherit;
      font: 550 0.875rem var(--font-sans);
      padding: 0.45rem 0.5rem;
      cursor: pointer;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
      &:hover,
      &[aria-current='true'] {
        background: var(--primary-soft);
      }
    }
    details {
      border-top: 1px solid var(--line);
      padding: 0.5rem 0;
    }
    summary {
      cursor: pointer;
      font-size: 0.875rem;
    }
    .chat {
      display: grid;
      grid-template-rows: minmax(0, 1fr) auto;
      gap: 0.75rem;
    }
    .messages {
      min-height: 20rem;
      max-height: calc(100dvh - 25rem);
      overflow: auto;
      display: grid;
      gap: 1.1rem;
      align-content: start;
    }
    article {
      max-width: 72ch;
      &.user {
        justify-self: end;
        background: var(--primary-soft);
        padding: 0.6rem 0.9rem;
        border-radius: var(--radius);
        white-space: pre-wrap;
      }
      footer {
        display: flex;
        flex-wrap: wrap;
        align-items: center;
        gap: 0.25rem;
        margin-top: 0.4rem;
      }
    }
    .welcome {
      display: grid;
      gap: 0.6rem;
      padding: 1rem 0;
    }
    .suggestions {
      display: flex;
      flex-wrap: wrap;
      gap: 0.5rem;
      .btn {
        font-weight: 500;
        text-align: left;
      }
    }
    form {
      display: grid;
      grid-template-columns: minmax(0, 1fr) auto;
      gap: 0.6rem;
      align-items: end;
      textarea {
        min-height: 3.4rem;
      }
    }
    .small {
      font-size: 0.8125rem;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AdvisorPage {
  readonly projectId = input.required<string>();
  protected readonly i18n = inject(I18n);
  protected readonly html = renderMarkdown;
  protected readonly suggestions = SUGGESTIONS;
  private readonly api = inject(Api);
  private readonly notifier = inject(Notifier);
  private readonly scroller = viewChild<ElementRef<HTMLElement>>('scroller');
  private subscription?: Subscription;

  protected readonly status = new Loadable<AiStatus>();
  protected readonly conversations = new Loadable<Conversation[]>();
  protected readonly saved = new Loadable<ChatMessage[]>();
  protected readonly messages = signal<ChatMessage[]>([]);
  protected readonly conversation = signal<string | null>(null);
  protected readonly question = signal('');
  protected readonly partial = signal('');
  protected readonly busy = signal(false);
  protected readonly truncated = signal(false);
  protected readonly invalid = signal<Record<string, string[]>>({});
  protected readonly ready = computed(
    () => this.status.data()?.availability === 'READY' && !this.busy(),
  );

  constructor() {
    inject(DestroyRef).onDestroy(() => this.subscription?.unsubscribe());
    effect(() => {
      const id = this.projectId();
      untracked(() => {
        this.status.load(this.api.aiStatus());
        this.conversations.load(this.api.conversations(id));
        this.saved.load(this.api.savedMessages(id));
      });
    });
    effect(() => {
      this.partial();
      this.messages();
      const element = this.scroller()?.nativeElement;
      requestAnimationFrame(() => element?.scrollTo({ top: element.scrollHeight }));
    });
  }

  protected fresh(): void {
    this.stop();
    this.conversation.set(null);
    this.messages.set([]);
    this.truncated.set(false);
  }
  protected open(id: string): void {
    this.stop();
    this.conversation.set(id);
    this.api
      .messages(this.projectId(), id)
      .subscribe({ next: (m) => this.messages.set(m), error: this.notifier.failure });
  }
  protected remove(c: Conversation): void {
    this.api.deleteConversation(this.projectId(), c.id).subscribe({
      next: () => {
        this.conversations.retry();
        if (this.conversation() === c.id) {
          this.fresh();
        }
      },
      error: this.notifier.failure,
    });
  }
  protected enter(event: Event): void {
    if (!(event as KeyboardEvent).shiftKey) {
      event.preventDefault();
      this.send(this.question());
    }
  }

  protected send(text: string): void {
    const question = text.trim();
    if (!question || !this.ready()) {
      return;
    }
    this.busy.set(true);
    this.partial.set('');
    this.question.set('');
    this.messages.update((m) => [
      ...m,
      {
        id: crypto.randomUUID(),
        conversationId: '',
        user: true,
        content: question,
        saved: false,
        complete: true,
        model: null,
        promptTokens: null,
        completionTokens: null,
        durationMs: null,
        createdAt: new Date().toISOString(),
      },
    ]);
    let references: Record<string, string> = {};
    let raw = '';
    this.subscription = this.api.ask(this.projectId(), question, this.conversation()).subscribe({
      next: ({ name, data }) => {
        if (name === 'started') {
          const started = data as {
            conversationId: string;
            references: Record<string, string>;
            contextTruncated: boolean;
          };
          this.conversation.set(started.conversationId);
          this.truncated.set(started.contextTruncated);
          references = started.references;
        } else if (name === 'token') {
          raw += (data as { text: string }).text;
          this.partial.set(
            raw.replace(/\[(C\d+)]/g, (code, key: string) =>
              references[key] ? `**${references[key]}**` : code,
            ),
          );
        } else if (name === 'completed') {
          const answer = data as Answer;
          this.messages.update((m) => [...m, answer.message]);
          this.invalid.update((i) => ({ ...i, [answer.message.id]: answer.invalidReferences }));
        }
      },
      error: (error) => {
        this.finish();
        this.notifier.failure(error);
      },
      complete: () => this.finish(),
    });
  }
  /** Closing the stream cancels the inference on the server. */
  protected stop(): void {
    if (this.busy()) {
      this.subscription?.unsubscribe();
      this.finish();
    }
  }
  private finish(): void {
    this.busy.set(false);
    this.partial.set('');
    this.conversations.retry();
  }

  protected async copy(m: ChatMessage): Promise<void> {
    await navigator.clipboard.writeText(m.content);
    this.notifier.success('action.copied');
  }
  protected save(m: ChatMessage): void {
    this.api.saveMessage(this.projectId(), m.id, !m.saved).subscribe({
      next: (updated) => {
        this.messages.update((all) => all.map((x) => (x.id === m.id ? updated : x)));
        this.saved.retry();
      },
      error: this.notifier.failure,
    });
  }
}
