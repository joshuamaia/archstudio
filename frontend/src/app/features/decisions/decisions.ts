import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  effect,
  inject,
  input,
  signal,
  untracked,
} from '@angular/core';
import { FormArray, NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import type { Subscription } from 'rxjs';
import { Api } from '../../core/api/api';
import {
  AiStatus,
  Architecture,
  Catalog,
  Decision,
  DECISION_STATUSES,
  DecisionDraft,
  DecisionEvidence,
  DecisionLink,
  DecisionRevision,
  DecisionStatus,
  ReviewAlert,
  ReviewTrigger,
  TriggerDraft,
  Version,
} from '../../core/api/models';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import { Notifier } from '../../core/notifier';
import { download, fileName } from '../../shared/files';
import { Loadable } from '../../shared/loadable';
import { Badge, EmptyView, StatusView } from '../../shared/ui/ui';
import { renderMarkdown } from '../advisor/markdown';
import { EvidenceView } from '../governance/evidence-view';
import { adr, describeTrigger } from '../governance/store';
import { LinkEditor } from './link-editor';
import { isComplete, TriggerEditor } from './trigger-editor';

const NEXT: Record<DecisionStatus, DecisionStatus[]> = {
  DRAFT: ['DRAFT', 'PROPOSED'],
  PROPOSED: ['PROPOSED', 'DRAFT', 'ACCEPTED', 'REJECTED'],
  ACCEPTED: ['ACCEPTED', 'DEPRECATED', 'SUPERSEDED'],
  REJECTED: ['REJECTED', 'DRAFT', 'PROPOSED'],
  DEPRECATED: ['DEPRECATED', 'SUPERSEDED'],
  SUPERSEDED: ['SUPERSEDED'],
};
const lines = (text: string) =>
  text
    .split('\n')
    .map((l) => l.trim())
    .filter(Boolean);

@Component({
  selector: 'app-decisions',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    TranslatePipe,
    LabelPipe,
    StatusView,
    EmptyView,
    Badge,
    EvidenceView,
    LinkEditor,
    TriggerEditor,
  ],
  templateUrl: './decisions.html',
  styles: `
    .list button {
      width: 100%;
      display: grid;
      gap: 0.2rem;
      text-align: left;
      padding: 0.6rem 0.7rem;
      border: 0;
      border-left: 3px solid transparent;
      background: none;
      color: inherit;
      font: inherit;
      cursor: pointer;
      &:hover {
        background: var(--surface-2);
      }
      &[aria-current='true'] {
        background: var(--primary-soft);
        border-color: var(--primary);
      }
    }
    form {
      display: grid;
      gap: 1rem;
    }
    .end {
      justify-content: flex-end;
    }
    .filters {
      display: grid;
      gap: 0.5rem;
      margin-bottom: 0.75rem;
    }
    .alternative {
      display: grid;
      grid-template-columns: minmax(8rem, 1fr) minmax(0, 2fr) auto;
      gap: 0.5rem;
      margin-bottom: 0.5rem;
    }
    fieldset {
      border: 0;
      margin: 0;
      padding: 0;
      legend {
        font-weight: 600;
        font-size: 0.875rem;
        padding-bottom: 0.4rem;
      }
    }
    .choices {
      display: flex;
      flex-wrap: wrap;
      gap: 0 1rem;
      max-height: 9rem;
      overflow: auto;
    }
    .alert {
      padding: 0.75rem 0;
      border-bottom: 1px solid var(--line);
      display: grid;
      gap: 0.5rem;
      &:last-child {
        border: 0;
      }
    }
    .replace {
      display: grid;
      gap: 0.75rem;
      justify-items: start;
      margin-bottom: 1rem;
      .fields {
        width: 100%;
      }
    }
    .assistant {
      display: grid;
      gap: 0.6rem;
      .row .input {
        flex: 1;
        min-width: 12rem;
      }
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DecisionsPage {
  readonly projectId = input.required<string>();
  /** Query parameters: decision to open, or component that a new decision is about. */
  readonly decision = input<string>();
  readonly for = input<string>();
  protected readonly i18n = inject(I18n);
  protected readonly html = renderMarkdown;
  private readonly api = inject(Api);
  private readonly notifier = inject(Notifier);
  private readonly fb = inject(NonNullableFormBuilder);
  private subscription?: Subscription;
  private timer?: ReturnType<typeof setTimeout>;

  protected readonly statuses = DECISION_STATUSES;
  protected readonly state = new Loadable<Decision[]>();
  protected readonly architecture = new Loadable<Architecture>();
  protected readonly versions = new Loadable<Version[]>();
  protected readonly ai = new Loadable<AiStatus>();
  protected readonly markdown = new Loadable<string>();
  protected readonly history = new Loadable<DecisionRevision[]>();
  protected readonly text = signal('');
  protected readonly status = signal('');
  protected readonly current = signal<Decision | null>(null);
  protected readonly editing = signal(false);
  protected readonly draft = signal<DecisionDraft | null>(null);
  protected readonly catalog = new Loadable<Catalog>();
  protected readonly alerts = new Loadable<ReviewAlert[]>();
  protected readonly evidence = new Loadable<DecisionEvidence[]>();
  protected readonly links = signal<DecisionLink[]>([]);
  protected readonly triggers = signal<ReviewTrigger[]>([]);
  protected readonly suggestions = signal<TriggerDraft | null>(null);
  protected readonly replacing = signal(false);
  protected readonly replacement = signal('');
  protected readonly reason = signal('');
  protected readonly topic = signal('');
  protected readonly drafting = signal(false);
  protected readonly received = signal(0);
  protected readonly nextStatuses = computed(() =>
    this.current() ? NEXT[this.current()!.status] : (['PROPOSED', 'DRAFT'] as DecisionStatus[]),
  );

  protected readonly form = this.fb.group({
    title: ['', [Validators.required, Validators.pattern(/\S/)]],
    status: ['PROPOSED' as DecisionStatus],
    context: [''],
    problem: [''],
    requirements: [''],
    alternatives: this.fb.array([this.alternative()]),
    decision: [''],
    justification: [''],
    positive: [''],
    negative: [''],
    tradeOffs: [''],
    assumptions: [''],
    constraints: [''],
    evidence: [''],
    validationCriteria: [''],
    owners: [''],
    decidedOn: [''],
    lastReviewedOn: [''],
    changeReason: [''],
    versionId: [''],
    componentIds: [[] as string[]],
    relatedIds: [[] as string[]],
  });
  protected get alternatives(): FormArray {
    return this.form.controls.alternatives;
  }

  constructor() {
    inject(DestroyRef).onDestroy(() => this.subscription?.unsubscribe());
    effect(() => {
      const id = this.projectId();
      untracked(() => {
        this.state.load(this.api.decisions(id), (all) => {
          const first = all.find((d) => d.id === this.decision()) ?? all[0];
          if (this.for()) {
            this.writeAbout(this.for()!);
          } else if (first) {
            this.open(first);
          }
        });
        this.architecture.load(this.api.architecture(id));
        this.versions.load(this.api.versions(id));
        this.ai.load(this.api.aiStatus());
        this.catalog.load(this.api.catalog());
      });
    });
  }
  private writeAbout(componentId: string): void {
    this.edit(null);
    this.form.controls.componentIds.setValue([componentId]);
  }
  private alternative(name = '', description = '') {
    return this.fb.group({ name: [name], description: [description] });
  }

  protected search(text: string): void {
    this.text.set(text);
    clearTimeout(this.timer);
    this.timer = setTimeout(() => this.reload(), 300);
  }
  protected filter(status: string): void {
    this.status.set(status);
    this.reload();
  }
  private reload(): void {
    this.state.load(this.api.decisions(this.projectId(), this.text().trim(), this.status()));
  }

  protected open(d: Decision): void {
    this.current.set(d);
    this.editing.set(false);
    this.replacing.set(false);
    this.replacement.set('');
    this.reason.set('');
    this.alerts.load(this.api.alerts(this.projectId(), d.id, true));
    this.evidence.load(this.api.decisionEvidence(this.projectId(), d.id));
    this.markdown.load(this.api.decisionMarkdown(this.projectId(), d.id));
    this.history.load(this.api.decisionHistory(this.projectId(), d.id));
  }
  protected edit(d: Decision | null, draft: DecisionDraft | null = null): void {
    this.current.set(d);
    this.draft.set(draft);
    const c = d?.content ?? draft?.content;
    const g = d?.governance;
    this.links.set(g?.links ?? []);
    this.triggers.set(g?.triggers ?? []);
    this.suggestions.set(null);
    this.alternatives.clear();
    (c?.alternatives.length ? c.alternatives : [{ name: '', description: '' }]).forEach((a) =>
      this.alternatives.push(this.alternative(a.name, a.description)),
    );
    this.form.patchValue({
      title: d?.title ?? draft?.title ?? '',
      status: d?.status ?? 'PROPOSED',
      context: c?.context ?? '',
      problem: c?.problem ?? '',
      requirements: c?.requirements ?? '',
      decision: c?.decision ?? '',
      justification: c?.justification ?? '',
      positive: c?.positiveConsequences.join('\n') ?? '',
      negative: c?.negativeConsequences.join('\n') ?? '',
      tradeOffs: c?.tradeOffs ?? '',
      assumptions: c?.assumptions.join('\n') ?? '',
      constraints: c?.constraints.join('\n') ?? '',
      evidence: c?.evidence.join('\n') ?? '',
      validationCriteria: c?.validationCriteria.join('\n') ?? '',
      owners: g?.owners.join('\n') ?? '',
      decidedOn: g?.decidedOn ?? '',
      lastReviewedOn: g?.lastReviewedOn ?? '',
      changeReason: '',
      versionId: d?.versionId ?? '',
      componentIds: d?.componentIds ?? [],
      relatedIds: d?.relatedIds ?? [],
    });
    this.form.markAsUntouched();
    this.editing.set(true);
  }
  protected addAlternative(): void {
    this.alternatives.push(this.alternative());
  }
  protected toggle(key: 'componentIds' | 'relatedIds', id: string): void {
    const control = this.form.controls[key];
    control.setValue(
      control.value.includes(id) ? control.value.filter((x) => x !== id) : [...control.value, id],
    );
  }

  /** Links and triggers live outside the form, and the server refuses unfinished ones. */
  protected readonly complete = computed(
    () =>
      this.triggers().every(isComplete) &&
      this.links().every((l) => !!l.targetId || !!l.value?.trim()),
  );

  protected save(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || !this.complete()) {
      return;
    }
    const { positive, negative, versionId, alternatives, ...rest } = this.form.getRawValue();
    const d = this.current();
    this.api
      .saveDecision(this.projectId(), d?.id ?? null, {
        ...rest,
        alternatives: alternatives.filter((a) => a.name.trim()),
        assumptions: lines(rest.assumptions),
        constraints: lines(rest.constraints),
        evidence: lines(rest.evidence),
        validationCriteria: lines(rest.validationCriteria),
        owners: lines(rest.owners),
        decidedOn: rest.decidedOn || null,
        lastReviewedOn: rest.lastReviewedOn || null,
        links: this.links(),
        triggers: this.triggers(),
        positiveConsequences: lines(positive),
        negativeConsequences: lines(negative),
        versionId: versionId || null,
        aiSuggested: !!this.draft(),
        revision: d?.revision ?? 0,
      })
      .subscribe({
        next: (saved) => {
          this.notifier.success('decisions.saved');
          this.draft.set(null);
          this.reload();
          this.open(saved);
        },
        error: this.notifier.failure,
      });
  }
  protected remove(d: Decision): void {
    this.notifier.confirm(
      'action.delete',
      this.i18n.t('decisions.confirmDelete', { name: d.title }),
      () =>
        this.api.deleteDecision(this.projectId(), d.id).subscribe({
          next: () => {
            this.current.set(null);
            this.reload();
          },
          error: this.notifier.failure,
        }),
    );
  }
  protected readonly disposable = (d: Decision) =>
    ['DRAFT', 'PROPOSED', 'REJECTED'].includes(d.status);
  protected readonly code = adr;
  protected title(id: string): string {
    const d = this.state.data()?.find((x) => x.id === id);
    return d ? `${adr(d.number)} · ${d.title}` : '—';
  }
  protected describe(t: ReviewTrigger): string {
    return describeTrigger(
      this.i18n,
      t,
      (id) => this.architecture.data()?.components.find((c) => c.id === id)?.name ?? '—',
    );
  }
  /** Only an accepted decision can take the place of another one. */
  protected replacements(d: Decision): Decision[] {
    return (this.state.data() ?? []).filter((x) => x.id !== d.id && x.status === 'ACCEPTED');
  }
  protected supersede(d: Decision): void {
    this.api
      .supersedeDecision(this.projectId(), d.id, this.replacement(), this.reason().trim())
      .subscribe({
        next: (saved) => {
          this.notifier.success('decisions.replaced');
          this.reload();
          this.open(saved);
        },
        error: this.notifier.failure,
      });
  }
  protected suggestTriggers(d: Decision): void {
    this.drafting.set(true);
    this.received.set(0);
    this.subscription = this.api.suggestTriggers(this.projectId(), d.id).subscribe({
      next: ({ name, data }) => {
        if (name === 'token') {
          this.received.update((n) => n + (data as { text: string }).text.length);
        } else if (name === 'completed') {
          this.suggestions.set(data as TriggerDraft);
        }
      },
      error: (error) => {
        this.drafting.set(false);
        this.notifier.failure(error);
      },
      complete: () => this.drafting.set(false),
    });
  }
  protected accept(t: ReviewTrigger): void {
    this.triggers.update((all) => [...all, t]);
    this.suggestions.update((s) => s && { ...s, triggers: s.triggers.filter((x) => x !== t) });
  }
  protected export(d: Decision): void {
    download(
      fileName(`adr-${String(d.number).padStart(4, '0')}-${d.title}`, 'md'),
      this.markdown.data()!,
      'text/markdown;charset=utf-8',
    );
  }

  /** The draft only fills the form. Nothing is stored until the person saves it, and it starts as a proposal. */
  protected suggest(): void {
    this.drafting.set(true);
    this.received.set(0);
    this.subscription = this.api.draftDecision(this.projectId(), this.topic().trim()).subscribe({
      next: ({ name, data }) => {
        if (name === 'token') {
          this.received.update((n) => n + (data as { text: string }).text.length);
        } else if (name === 'completed') {
          this.edit(null, data as DecisionDraft);
        }
      },
      error: (error) => {
        this.drafting.set(false);
        this.notifier.failure(error);
      },
      complete: () => this.drafting.set(false),
    });
  }
  protected stop(): void {
    this.subscription?.unsubscribe();
    this.drafting.set(false);
  }
}
