import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { DECISION_STATUSES, MatrixRow } from '../../core/api/models';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import { download, fileName } from '../../shared/files';
import { Badge } from '../../shared/ui/ui';
import { describeTrigger, GovernanceStore } from './store';

const NO_FILTERS = {
  status: '',
  criticality: '',
  technology: '',
  component: '',
  version: '',
  owner: '',
};
type Filters = typeof NO_FILTERS;

/** Decisions, components, dependencies, requirements, risks, versions, triggers and alerts in one place. */
@Component({
  selector: 'app-matrix-view',
  imports: [RouterLink, TranslatePipe, LabelPipe, Badge],
  template: `
    <section class="panel">
      <header>
        <h2>{{ 'governance.filters' | t }}</h2>
        <div class="row">
          <button type="button" class="btn quiet" (click)="reset()">
            {{ 'action.clear' | t }}
          </button>
          <button type="button" class="btn" (click)="export()">
            <i class="pi pi-download" aria-hidden="true"></i>{{ 'governance.exportCsv' | t }}
          </button>
        </div>
      </header>
      <div class="fields">
        <label class="field"
          ><span>{{ 'field.status' | t }}</span
          ><select class="input" (change)="set('status', $any($event.target).value)">
            <option value="">{{ 'governance.any' | t }}</option>
            @for (s of statuses; track s) {
              <option [value]="s" [selected]="s === filters().status">{{ s | label }}</option>
            }
          </select></label
        >
        <label class="field"
          ><span>{{ 'prop.criticality' | t }}</span
          ><select class="input" (change)="set('criticality', $any($event.target).value)">
            <option value="">{{ 'governance.any' | t }}</option>
            @for (s of ['CRITICAL', 'HIGH', 'MEDIUM', 'LOW']; track s) {
              <option [value]="s" [selected]="s === filters().criticality">{{ s | label }}</option>
            }
          </select></label
        >
        <label class="field"
          ><span>{{ 'prop.technology' | t }}</span
          ><select class="input" (change)="set('technology', $any($event.target).value)">
            <option value="">{{ 'governance.any' | t }}</option>
            @for (s of technologies(); track s) {
              <option [value]="s" [selected]="s === filters().technology">{{ s }}</option>
            }
          </select></label
        >
        <label class="field"
          ><span>{{ 'field.component' | t }}</span
          ><select class="input" (change)="set('component', $any($event.target).value)">
            <option value="">{{ 'governance.any' | t }}</option>
            @for (c of matrix().components; track c.componentId) {
              <option [value]="c.componentId" [selected]="c.componentId === filters().component">
                {{ c.name }}
              </option>
            }
          </select></label
        >
        <label class="field"
          ><span>{{ 'versions.version' | t }}</span
          ><select class="input" (change)="set('version', $any($event.target).value)">
            <option value="">{{ 'governance.any' | t }}</option>
            @for (s of versions(); track s) {
              <option [value]="s" [selected]="s === filters().version">v{{ s }}</option>
            }
          </select></label
        >
        <label class="field"
          ><span>{{ 'governance.owner' | t }}</span
          ><select class="input" (change)="set('owner', $any($event.target).value)">
            <option value="">{{ 'governance.any' | t }}</option>
            @for (s of owners(); track s) {
              <option [value]="s" [selected]="s === filters().owner">{{ s }}</option>
            }
          </select></label
        >
        <label class="check"
          ><input
            type="checkbox"
            [checked]="onlyGaps()"
            (change)="onlyGaps.set($any($event.target).checked)"
          />{{ 'governance.onlyGaps' | t }}</label
        >
      </div>
    </section>
    <section class="panel">
      <h2>{{ 'governance.byDecision' | t }}</h2>
      <div
        class="table-wrap"
        tabindex="0"
        role="region"
        [attr.aria-label]="'governance.byDecision' | t"
      >
        <table class="data matrix">
          <thead>
            <tr>
              <th scope="col">{{ 'decisions.decision' | t }}</th>
              <th scope="col">{{ 'list.components' | t }}</th>
              <th scope="col">{{ 'governance.dependencies' | t }}</th>
              <th scope="col">{{ 'governance.requirements' | t }}</th>
              <th scope="col">{{ 'governance.risks' | t }}</th>
              <th scope="col">{{ 'versions.version' | t }}</th>
              <th scope="col">{{ 'governance.triggers' | t }}</th>
              <th scope="col">{{ 'governance.alerts' | t }}</th>
              <th scope="col">{{ 'governance.gaps' | t }}</th>
            </tr>
          </thead>
          <tbody>
            @for (r of rows(); track r.decision.id) {
              <tr>
                <th scope="row">
                  <a routerLink="../decisions" [queryParams]="{ decision: r.decision.id }">{{
                    store.titleOf(r.decision.id)
                  }}</a>
                  <span class="row"
                    ><span class="tag" [class.good]="r.decision.status === 'ACCEPTED'">{{
                      r.decision.status | label
                    }}</span
                    ><app-badge [value]="r.decision.reviewState"
                  /></span>
                  @if (r.decision.governance.owners.length) {
                    <small>{{ r.decision.governance.owners.join(', ') }}</small>
                  }
                </th>
                <td>
                  @for (id of r.componentIds; track id) {
                    <a routerLink="." [queryParams]="{ view: 'trace', component: id }">{{
                      store.nameOf(id)
                    }}</a>
                  } @empty {
                    —
                  }
                </td>
                <td>{{ r.connectionIds.length || '—' }}</td>
                <td class="text">{{ r.decision.content.requirements || '—' }}</td>
                <td>
                  @for (x of r.risks; track $index) {
                    <span class="line"><app-badge [value]="x.severity" /> {{ x.name }}</span>
                  } @empty {
                    —
                  }
                </td>
                <td>{{ r.referenceVersion ? 'v' + r.referenceVersion : '—' }}</td>
                <td>
                  @for (t of triggers(r); track $index) {
                    <span class="line">{{ t }}</span>
                  } @empty {
                    —
                  }
                </td>
                <td>
                  @if (r.alerts.length) {
                    <a routerLink="." [queryParams]="{ view: 'alerts', decision: r.decision.id }">{{
                      r.alerts.length
                    }}</a>
                  } @else {
                    0
                  }
                </td>
                <td>
                  @for (g of r.gaps; track g) {
                    <span class="line">{{ g | label }}</span>
                  } @empty {
                    —
                  }
                </td>
              </tr>
            } @empty {
              <tr>
                <td colspan="9" class="muted">{{ 'governance.matrixNone' | t }}</td>
              </tr>
            }
          </tbody>
        </table>
      </div>
    </section>
    <section class="panel">
      <header>
        <h2>{{ 'governance.byComponent' | t }}</h2>
        <label class="check"
          ><input
            type="checkbox"
            [checked]="onlyCritical()"
            (change)="onlyCritical.set($any($event.target).checked)"
          />{{ 'governance.onlyCritical' | t }}</label
        >
      </header>
      <div
        class="table-wrap"
        tabindex="0"
        role="region"
        [attr.aria-label]="'governance.byComponent' | t"
      >
        <table class="data matrix">
          <thead>
            <tr>
              <th scope="col">{{ 'field.component' | t }}</th>
              <th scope="col">{{ 'prop.technology' | t }}</th>
              <th scope="col">{{ 'prop.criticality' | t }}</th>
              <th scope="col">{{ 'governance.total' | t }}</th>
            </tr>
          </thead>
          <tbody>
            @for (c of components(); track c.componentId) {
              <tr>
                <th scope="row">
                  <a routerLink="." [queryParams]="{ view: 'trace', component: c.componentId }">{{
                    c.name
                  }}</a>
                </th>
                <td>{{ c.technology || '—' }}</td>
                <td>
                  {{ c.criticality | label }}
                  @if (c.critical && c.criticality !== 'CRITICAL' && c.criticality !== 'HIGH') {
                    <span class="tag bad">{{ 'resilience.critical' | t }}</span>
                  }
                </td>
                <td>
                  @for (id of c.decisionIds; track id) {
                    <a routerLink="../decisions" [queryParams]="{ decision: id }">{{
                      store.titleOf(id)
                    }}</a>
                  } @empty {
                    <span class="tag" [class.warn]="c.critical">{{
                      'governance.noDecision' | t
                    }}</span>
                  }
                </td>
              </tr>
            } @empty {
              <tr>
                <td colspan="4" class="muted">{{ 'governance.matrixNone' | t }}</td>
              </tr>
            }
          </tbody>
        </table>
      </div>
    </section>
  `,
  styles: `
    :host {
      display: grid;
      gap: 1.25rem;
      min-width: 0;
    }
    .matrix {
      td,
      tbody th {
        vertical-align: top;
        white-space: normal;
        min-width: 6rem;
      }
      tbody th {
        min-width: 13rem;
        font-size: 0.875rem;
        color: var(--ink);
        small {
          display: block;
          font-weight: 400;
          color: var(--ink-2);
        }
      }
      a {
        display: block;
        min-height: 1.5rem;
      }
    }
    .line {
      display: block;
      margin-bottom: 0.25rem;
      min-width: 11rem;
    }
    .text {
      min-width: 11rem;
    }
    .check {
      align-self: end;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MatrixView {
  protected readonly store = inject(GovernanceStore);
  private readonly i18n = inject(I18n);
  protected readonly statuses = DECISION_STATUSES;
  protected readonly filters = signal<Filters>(NO_FILTERS);
  protected readonly onlyGaps = signal(false);
  protected readonly onlyCritical = signal(false);
  protected readonly matrix = computed(() => this.store.matrix.data()!);

  private readonly unique = (values: (string | number | null)[]) =>
    [...new Set(values.filter((v) => v !== null && v !== '').map(String))].sort();
  protected readonly technologies = computed(() =>
    this.unique(this.matrix().components.map((c) => c.technology)),
  );
  protected readonly versions = computed(() =>
    this.unique(this.matrix().decisions.map((r) => r.referenceVersion)),
  );
  protected readonly owners = computed(() =>
    this.unique(this.matrix().decisions.flatMap((r) => r.decision.governance.owners)),
  );

  private readonly matching = computed(() => {
    const f = this.filters();
    return this.matrix().components.filter(
      (c) =>
        (!f.criticality || c.criticality === f.criticality) &&
        (!f.technology || c.technology === f.technology) &&
        (!f.component || c.componentId === f.component),
    );
  });
  protected readonly rows = computed(() => {
    const f = this.filters();
    const byComponent = f.criticality || f.technology || f.component;
    const ids = new Set(this.matching().map((c) => c.componentId));
    return this.matrix().decisions.filter(
      (r) =>
        (!f.status || r.decision.status === f.status) &&
        (!f.version || String(r.referenceVersion) === f.version) &&
        (!f.owner || r.decision.governance.owners.includes(f.owner)) &&
        (!this.onlyGaps() || r.gaps.length > 0) &&
        (!byComponent || r.componentIds.some((id) => ids.has(id))),
    );
  });
  protected readonly components = computed(() => {
    const f = this.filters();
    const byDecision = f.status || f.version || f.owner;
    const ids = new Set(this.rows().map((r) => r.decision.id));
    return this.matching().filter(
      (c) =>
        (!this.onlyCritical() || c.critical) &&
        (!byDecision || c.decisionIds.some((id) => ids.has(id))),
    );
  });

  protected set(key: keyof Filters, value: string): void {
    this.filters.update((f) => ({ ...f, [key]: value }));
  }
  protected reset(): void {
    this.filters.set(NO_FILTERS);
    this.onlyGaps.set(false);
    this.onlyCritical.set(false);
  }
  protected triggers(r: MatrixRow): string[] {
    return r.decision.governance.triggers.map((t) =>
      describeTrigger(this.i18n, t, this.store.nameOf),
    );
  }
  /** The rows on the screen, with the filters applied. */
  protected export(): void {
    const t = this.i18n;
    const head = [
      t.t('decisions.decision'),
      t.t('field.status'),
      t.t('governance.owners'),
      t.t('list.components'),
      t.t('governance.requirements'),
      t.t('governance.risks'),
      t.t('versions.version'),
      t.t('governance.triggers'),
      t.t('governance.alerts'),
      t.t('governance.gaps'),
    ];
    const rows = this.rows().map((r) => [
      this.store.titleOf(r.decision.id),
      t.label(r.decision.status),
      r.decision.governance.owners.join('; '),
      r.componentIds.map(this.store.nameOf).join('; '),
      r.decision.content.requirements,
      r.risks.map((x) => x.name).join('; '),
      r.referenceVersion ?? '',
      this.triggers(r).join('; '),
      r.alerts.length,
      r.gaps.map((g) => t.label(g)).join('; '),
    ]);
    download(
      fileName(t.t('governance.view.matrix'), 'csv'),
      `\uFEFF${[head, ...rows].map((row) => row.map(csvCell).join(',')).join('\r\n')}`,
      'text/csv;charset=utf-8',
    );
  }
}

/** Quotes the value and stops spreadsheets from running text that looks like a formula. */
export function csvCell(value: string | number): string {
  const text = String(value);
  return `"${(/^[=+\-@\t\r]/.test(text) ? `'${text}` : text).replaceAll('"', '""')}"`;
}
