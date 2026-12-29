import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { map, of } from 'rxjs';
import { Api } from '../../core/api/api';
import {
  ArchitectureModel,
  ImpactComparison,
  ImpactSide,
  INDICATORS,
  Variant,
} from '../../core/api/models';
import { I18n, TranslatePipe } from '../../core/i18n/i18n';
import type { TextKey } from '../../core/i18n/en-US';
import { Notifier } from '../../core/notifier';
import { Diagram, NodeMark } from '../../shared/diagram/diagram';
import { download, fileName } from '../../shared/files';
import { Loadable } from '../../shared/loadable';
import { LEVEL_STYLE, LevelBadge, StatusView } from '../../shared/ui/ui';
import { AskBox } from '../advisor/ask-box';
import { LOWER_IS_BETTER } from './indicators';
import { Studio } from './studio';

type SideKey = 'left' | 'right';
const EMPTY: Variant = { versionId: null, withoutMechanisms: false, policies: [] };

/** The same failure on two architectures, side by side. */
@Component({
  selector: 'app-comparison-view',
  imports: [TranslatePipe, Diagram, LevelBadge, StatusView, AskBox],
  template: `
    <div class="split">
      <aside class="stack">
        <section class="panel form">
          <p class="muted">{{ 'resilience.compareText' | t }}</p>
          <p>{{ 'resilience.scenarioIs' | t: { name: scenario() } }}</p>
          @for (side of sides; track side.key) {
            <fieldset>
              <legend>{{ side.label | t }}</legend>
              <label class="field"
                ><span>{{ 'resilience.architecture' | t }}</span
                ><select
                  class="input"
                  (change)="change(side.key, { versionId: $any($event.target).value || null })"
                >
                  <option value="">{{ 'versions.working' | t }}</option>
                  @for (v of studio.versions.data(); track v.id) {
                    <option [value]="v.id" [selected]="v.id === variants()[side.key].versionId">
                      v{{ v.number }} · {{ v.name }}
                    </option>
                  }
                </select></label
              >
              <label class="check"
                ><input
                  type="checkbox"
                  [checked]="variants()[side.key].withoutMechanisms"
                  (change)="change(side.key, { withoutMechanisms: $any($event.target).checked })"
                />{{ 'resilience.withoutMechanisms' | t }}</label
              >
              @if (studio.selected().length) {
                <label class="check"
                  ><input
                    type="checkbox"
                    [checked]="variants()[side.key].policies.length > 0"
                    (change)="
                      change(side.key, {
                        policies: $any($event.target).checked ? studio.selected() : [],
                      })
                    "
                  />{{ 'resilience.withPolicies' | t: { n: studio.selected().length } }}</label
                >
              }
            </fieldset>
          }
          <label class="field"
            ><span>{{ 'resilience.compareName' | t }}</span
            ><input
              class="input"
              maxlength="120"
              [value]="name()"
              (input)="name.set($any($event.target).value)"
          /></label>
          <button
            type="button"
            class="btn primary"
            [disabled]="busy() || !studio.config().faults.length"
            (click)="compare()"
          >
            {{ 'resilience.compareRun' | t }}
          </button>
        </section>
        <section class="panel">
          <h2>{{ 'resilience.savedComparisons' | t }}</h2>
          <ul class="plain">
            @for (c of saved.data(); track c.id) {
              <li class="saved">
                <button
                  type="button"
                  class="pick"
                  [attr.aria-current]="c.id === current()?.id"
                  (click)="open(c)"
                >
                  {{ c.name }}<small class="muted">{{ i18n.date(c.createdAt) }}</small></button
                ><button
                  type="button"
                  class="btn quiet icon"
                  [attr.aria-label]="('action.delete' | t) + ' ' + c.name"
                  (click)="remove(c)"
                >
                  <i class="pi pi-trash" aria-hidden="true"></i>
                </button>
              </li>
            } @empty {
              <li class="muted">{{ 'resilience.noComparisons' | t }}</li>
            }
          </ul>
        </section>
      </aside>
      <div class="stack">
        <app-status [state]="saved" />
        @if (current(); as c) {
          <div class="grid-2">
            @for (side of sides; track side.key) {
              <section class="panel" [attr.aria-label]="side.label | t">
                <header>
                  <h2>{{ side.label | t }}</h2>
                  <span class="muted">{{ title(c[side.key]) }}</span>
                </header>
                @if (models()[side.key]; as m) {
                  <div class="blueprint drawing">
                    <app-diagram
                      [model]="m"
                      [marks]="marks(c[side.key])"
                      [label]="(side.label | t) + ': ' + title(c[side.key])"
                    />
                  </div>
                }
              </section>
            }
          </div>
          <section class="panel">
            <header>
              <h2>{{ c.name }}</h2>
              <button type="button" class="btn" (click)="export(c)">
                <i class="pi pi-download" aria-hidden="true"></i>Markdown
              </button>
            </header>
            <div class="table-wrap" tabindex="0" role="region" [attr.aria-label]="c.name">
              <table class="data">
                <thead>
                  <tr>
                    <th scope="col">{{ 'resilience.measure' | t }}</th>
                    <th scope="col" class="num">{{ 'resilience.sideA' | t }}</th>
                    <th scope="col" class="num">{{ 'resilience.sideB' | t }}</th>
                    <th scope="col" class="num">{{ 'resilience.difference' | t }}</th>
                  </tr>
                </thead>
                <tbody>
                  @for (r of rows(); track r.name) {
                    <tr>
                      <td>{{ r.name }}</td>
                      <td class="num">{{ i18n.number(r.left, 1) }}{{ r.unit }}</td>
                      <td class="num">{{ i18n.number(r.right, 1) }}{{ r.unit }}</td>
                      <td class="num">
                        <span class="tag" [class.good]="r.better" [class.bad]="r.worse"
                          ><i
                            class="pi"
                            [class.pi-arrow-up]="r.right > r.left"
                            [class.pi-arrow-down]="r.right < r.left"
                            [class.pi-minus]="r.right === r.left"
                            aria-hidden="true"
                          ></i
                          >{{ r.right > r.left ? '+' : ''
                          }}{{ i18n.number(r.right - r.left, 1) }}</span
                        >
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          </section>
          <section class="panel">
            <h2>{{ 'resilience.changed' | t }}</h2>
            <ul class="plain">
              @for (x of changed(); track x.id) {
                <li class="changed">
                  <strong>{{ x.name }}</strong>
                  <span class="row">
                    @if (x.left) {
                      <app-level [value]="x.left" />
                    } @else {
                      <span>—</span>
                    }
                    <i class="pi pi-arrow-right" aria-hidden="true"></i>
                    @if (x.right) {
                      <app-level [value]="x.right" />
                    } @else {
                      <span>—</span>
                    }
                  </span>
                </li>
              } @empty {
                <li class="muted">{{ 'resilience.noChanged' | t }}</li>
              }
            </ul>
          </section>
          <section class="panel">
            <app-ask-box
              [projectId]="studio.projectId()"
              [questions]="questions"
              [focus]="{ comparisonId: c.id }"
            />
          </section>
          <p class="notice">
            <i class="pi pi-info-circle" aria-hidden="true"></i>{{ 'indicator.notice' | t }}
          </p>
        } @else if (saved.data()) {
          <p class="panel muted">{{ 'resilience.noComparisons' | t }}</p>
        }
      </div>
    </div>
  `,
  styles: `
    .form {
      display: grid;
      gap: 0.85rem;
    }
    fieldset {
      margin: 0;
      padding: 0.6rem 0.8rem;
      border: 1px solid var(--line);
      border-radius: var(--radius);
      min-width: 0;
      legend {
        font-weight: 650;
        padding: 0 0.3rem;
      }
    }
    .drawing {
      height: 19rem;
      border: 1px solid var(--line);
    }
    .saved {
      display: grid;
      grid-template-columns: minmax(0, 1fr) auto;
      align-items: center;
    }
    .changed {
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      gap: 0.35rem 1rem;
      padding: 0.45rem 0;
      border-bottom: 1px solid var(--line);
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ComparisonView {
  protected readonly studio = inject(Studio);
  protected readonly i18n = inject(I18n);
  private readonly api = inject(Api);
  private readonly notifier = inject(Notifier);
  protected readonly sides: { key: SideKey; label: TextKey }[] = [
    { key: 'left', label: 'resilience.sideA' },
    { key: 'right', label: 'resilience.sideB' },
  ];
  protected readonly questions: TextKey[] = ['ask.explainComparison'];
  protected readonly saved = new Loadable<ImpactComparison[]>();
  protected readonly current = signal<ImpactComparison | null>(null);
  protected readonly models = signal<Partial<Record<SideKey, ArchitectureModel>>>({});
  protected readonly busy = signal(false);
  protected readonly name = signal(this.i18n.t('resilience.view.comparison'));
  /** Starts with the most common question: what changes with, or without, the mechanisms. */
  protected readonly variants = signal<Record<SideKey, Variant>>(
    this.studio.selected().length
      ? { left: EMPTY, right: { ...EMPTY, policies: this.studio.selected() } }
      : { left: { ...EMPTY, withoutMechanisms: true }, right: EMPTY },
  );
  protected readonly scenario = computed(
    () =>
      this.studio
        .config()
        .faults.map((f) => {
          const id = f.componentId ?? f.connectionId;
          const where = f.location ?? (id ? this.studio.nameOf(id) : '');
          return `${this.i18n.label(f.type)}${where ? ` (${where})` : ''}`;
        })
        .join(', ') || this.i18n.t('simulation.noEvents'),
  );

  constructor() {
    this.saved.load(this.api.impactComparisons(this.studio.projectId()), (all) => {
      if (all.length && !this.studio.selected().length) {
        this.open(all[0]);
      }
    });
  }

  protected change(side: SideKey, change: Partial<Variant>): void {
    this.variants.update((v) => ({ ...v, [side]: { ...v[side], ...change } }));
  }
  protected compare(): void {
    this.busy.set(true);
    const { left, right } = this.variants();
    const name = this.name().trim() || this.i18n.t('resilience.view.comparison');
    this.api
      .compareImpact(this.studio.projectId(), name, this.studio.config(), left, right)
      .subscribe({
        next: (c) => {
          this.busy.set(false);
          this.open(c);
          this.saved.retry();
        },
        error: (error) => {
          this.busy.set(false);
          this.notifier.failure(error);
        },
      });
  }
  protected open(c: ImpactComparison): void {
    this.current.set(c);
    this.models.set({});
    for (const { key } of this.sides) {
      const version = c[key].variant.versionId;
      const source = version
        ? this.api
            .compareVersions(this.studio.projectId(), version, null)
            .pipe(map((x) => x.before.model))
        : of(this.studio.architecture.data()!);
      source.subscribe({
        next: (m) => this.models.update((all) => ({ ...all, [key]: m })),
        error: this.notifier.failure,
      });
    }
  }
  protected remove(c: ImpactComparison): void {
    this.api.deleteImpactComparison(this.studio.projectId(), c.id).subscribe({
      next: () => {
        if (this.current()?.id === c.id) {
          this.current.set(null);
        }
        this.saved.retry();
      },
      error: this.notifier.failure,
    });
  }
  protected export(c: ImpactComparison): void {
    this.api.impactComparisonReport(this.studio.projectId(), c.id).subscribe({
      next: (text) => download(fileName(c.name, 'md'), text, 'text/markdown;charset=utf-8'),
      error: this.notifier.failure,
    });
  }

  protected title(s: ImpactSide): string {
    return [
      s.versionNumber ? `v${s.versionNumber}` : this.i18n.t('versions.working'),
      s.variant.withoutMechanisms ? this.i18n.t('resilience.withoutMechanisms') : '',
      s.variant.policies.length
        ? this.i18n.t('resilience.withPolicies', { n: s.variant.policies.length })
        : '',
    ]
      .filter(Boolean)
      .join(' · ');
  }
  protected marks(s: ImpactSide): Record<string, NodeMark> {
    return Object.fromEntries(
      Object.entries(s.impact.levels).map(([id, level]) => [
        id,
        {
          tone: LEVEL_STYLE[level].tone,
          glyph: LEVEL_STYLE[level].glyph,
          text: this.i18n.label(level),
        },
      ]),
    );
  }
  protected readonly rows = computed(() => {
    const { left, right } = this.current()!;
    const row = (name: string, a: number, b: number, lower: boolean, unit = '') => ({
      name,
      left: a,
      right: b,
      unit,
      better: lower ? b < a : b > a,
      worse: lower ? b > a : b < a,
    });
    const flows = (s: ImpactSide) =>
      s.impact.flows.filter((f) => f.level === 'HIGH_RISK' || f.level === 'UNAVAILABLE').length;
    return [
      row(
        this.i18n.t('resilience.answered'),
        left.summary.availability,
        right.summary.availability,
        false,
        '%',
      ),
      row(
        this.i18n.t('resilience.impacted'),
        left.impact.impactedShare,
        right.impact.impactedShare,
        true,
        '%',
      ),
      row(this.i18n.t('resilience.compromised'), flows(left), flows(right), true),
      row(
        this.i18n.t('resilience.risksCount'),
        left.impact.risks.length,
        right.impact.risks.length,
        true,
      ),
      ...INDICATORS.map((k) =>
        row(
          this.i18n.dynamic(`indicator.${k}`, k),
          left.indicators[k],
          right.indicators[k],
          LOWER_IS_BETTER.has(k),
        ),
      ),
    ];
  });
  protected readonly changed = computed(() => {
    const { left, right } = this.current()!;
    const ids = new Set([...Object.keys(left.impact.levels), ...Object.keys(right.impact.levels)]);
    return [...ids]
      .map((id) => ({
        id,
        name: right.impact.names[id] ?? left.impact.names[id] ?? this.studio.nameOf(id),
        left: left.impact.levels[id],
        right: right.impact.levels[id],
      }))
      .filter((x) => x.left !== x.right);
  });
}
