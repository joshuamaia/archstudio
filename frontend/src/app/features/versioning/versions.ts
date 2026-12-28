import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  signal,
  untracked,
} from '@angular/core';
import { Router } from '@angular/router';
import { Dialog } from 'primeng/dialog';
import { Api } from '../../core/api/api';
import {
  ArchitectureModel,
  ComparisonSide,
  SEVERITIES,
  Version,
  VersionComparison,
} from '../../core/api/models';
import { I18n, TranslatePipe } from '../../core/i18n/i18n';
import { Notifier } from '../../core/notifier';
import { ProjectContext } from '../../layout/project-context';
import { Diagram, NodeMark } from '../../shared/diagram/diagram';
import { Loadable } from '../../shared/loadable';
import { EmptyView, StatusView } from '../../shared/ui/ui';

type Action = 'publish' | 'restore' | 'duplicate';

@Component({
  selector: 'app-versions',
  imports: [TranslatePipe, Dialog, Diagram, StatusView, EmptyView],
  template: `
    <div class="page">
      <div class="page-head">
        <div>
          <h1>{{ 'versions.title' | t }}</h1>
          <p>{{ 'versions.subtitle' | t }}</p>
        </div>
        <button type="button" class="btn primary" (click)="ask('publish')">
          <i class="pi pi-bookmark" aria-hidden="true"></i>{{ 'versions.publish' | t }}
        </button>
      </div>
      <app-status [state]="state" />
      @if (state.data(); as versions) {
        @if (!versions.length) {
          <app-empty
            icon="history"
            [heading]="'versions.none' | t"
            [text]="'versions.noneText' | t"
          />
        } @else {
          <section class="panel">
            <div class="table-wrap" tabindex="0">
              <table class="data">
                <thead>
                  <tr>
                    <th scope="col">{{ 'versions.version' | t }}</th>
                    <th scope="col">{{ 'field.name' | t }}</th>
                    <th scope="col">{{ 'field.description' | t }}</th>
                    <th scope="col" class="num">{{ 'list.components' | t }}</th>
                    <th scope="col">{{ 'field.date' | t }}</th>
                    <th>
                      <span class="sr-only">{{ 'field.actions' | t }}</span>
                    </th>
                  </tr>
                </thead>
                <tbody>
                  @for (v of versions; track v.id) {
                    <tr>
                      <td>
                        <strong>v{{ v.number }}</strong>
                      </td>
                      <td>{{ v.name }}</td>
                      <td>
                        {{ v.description }}
                        @if (v.restoredFrom) {
                          <span class="tag">{{
                            'versions.restoredFrom' | t: { n: v.restoredFrom }
                          }}</span>
                        }
                      </td>
                      <td class="num">{{ v.componentCount }}</td>
                      <td>{{ i18n.date(v.createdAt) }}</td>
                      <td class="row">
                        <button
                          type="button"
                          class="btn quiet"
                          [attr.aria-label]="('versions.restore' | t) + ' v' + v.number"
                          (click)="ask('restore', v)"
                        >
                          {{ 'versions.restore' | t }}</button><button
                          type="button"
                          class="btn quiet"
                          [attr.aria-label]="('action.duplicate' | t) + ' v' + v.number"
                          (click)="ask('duplicate', v)"
                        >
                          {{ 'action.duplicate' | t }}
                        </button>
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          </section>
          <section class="panel">
            <header>
              <h2>{{ 'versions.compare' | t }}</h2>
              <div class="row">
                <label class="row"
                  >{{ 'versions.from' | t
                  }}<select class="input" (change)="from.set($any($event.target).value)">
                    @for (v of versions; track v.id) {
                      <option [value]="v.id" [selected]="v.id === from()">
                        v{{ v.number }} · {{ v.name }}
                      </option>
                    }
                  </select></label
                >
                <label class="row"
                  >{{ 'versions.to' | t
                  }}<select class="input" (change)="to.set($any($event.target).value)">
                    <option value="">{{ 'versions.working' | t }}</option>
                    @for (v of versions; track v.id) {
                      <option [value]="v.id" [selected]="v.id === to()">
                        v{{ v.number }} · {{ v.name }}
                      </option>
                    }
                  </select></label
                >
              </div>
            </header>
            <app-status [state]="comparison" />
            @if (comparison.data(); as c) {
              <table class="data numbers">
                <thead>
                  <tr>
                    <th scope="col">{{ 'versions.indicator' | t }}</th>
                    <th scope="col" class="num">{{ sideName(c.before) }}</th>
                    <th scope="col" class="num">{{ sideName(c.after) }}</th>
                    <th scope="col" class="num">{{ 'versions.change' | t }}</th>
                  </tr>
                </thead>
                <tbody>
                  @for (r of indicators(); track r.name) {
                    <tr>
                      <td>{{ r.name }}</td>
                      <td class="num">{{ r.before }}</td>
                      <td class="num">{{ r.after }}</td>
                      <td class="num">
                        <span class="tag" [class]="r.tone">{{ r.change }}</span>
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
              <div class="blueprint drawing">
                <app-diagram
                  [model]="union()"
                  [marks]="marks()"
                  [edgeMarks]="edgeMarks()"
                  [label]="'versions.compare' | t"
                />
              </div>
              <p class="row">
                <span class="tag good"
                  ><i class="pi pi-plus-circle" aria-hidden="true"></i
                  >{{ 'versions.added' | t }}</span
                ><span class="tag bad"
                  ><i class="pi pi-minus-circle" aria-hidden="true"></i
                  >{{ 'versions.removed' | t }}</span
                ><span class="tag warn"
                  ><i class="pi pi-pencil" aria-hidden="true"></i
                  >{{ 'versions.modified' | t }}</span
                ><span class="tag">{{ 'versions.unchanged' | t: { n: c.diff.unchanged } }}</span>
              </p>
              <ul class="plain changes">
                @for (x of changes(); track x.id) {
                  <li>
                    <span class="tag" [class]="x.tone"
                      ><i class="pi" [class]="x.icon" aria-hidden="true"></i>{{ x.kind }}</span
                    >
                    <div>
                      <strong>{{ x.name }}</strong>
                      @for (d of x.details; track d) {
                        <p>{{ d }}</p>
                      }
                    </div>
                  </li>
                } @empty {
                  <li class="muted">{{ 'versions.same' | t }}</li>
                }
              </ul>
              @if (c.resolvedRules.length || c.introducedRules.length) {
                <p class="notice">
                  <span>
                    @if (c.resolvedRules.length) {
                      <strong>{{ 'versions.resolved' | t }}:</strong>
                      {{ c.resolvedRules.join(', ') }}.
                    }
                    @if (c.introducedRules.length) {
                      <strong>{{ 'versions.introduced' | t }}:</strong>
                      {{ c.introducedRules.join(', ') }}.
                    }
                  </span>
                </p>
              }
              <p class="muted small">{{ 'versions.referenceLoad' | t }}</p>
            }
          </section>
        }
      }
    </div>
    <p-dialog
      [visible]="!!action()"
      (visibleChange)="action.set(null)"
      [modal]="true"
      [draggable]="false"
      [header]="heading()"
      [style]="{ width: 'min(32rem, 94vw)' }"
    >
      @if (action(); as a) {
        <form (submit)="confirm($event)">
          @if (a !== 'restore') {
            <label class="field"
              ><span>{{ (a === 'publish' ? 'field.name' : 'versions.projectName') | t }}</span
              ><input
                class="input"
                maxlength="120"
                required
                [value]="name()"
                (input)="name.set($any($event.target).value)"
            /></label>
          }
          @if (a === 'restore') {
            <p>{{ 'versions.restoreText' | t: { n: target()!.number } }}</p>
          }
          @if (a !== 'duplicate') {
            <label class="field"
              ><span>{{ 'field.description' | t }}</span
              ><textarea
                class="input"
                rows="3"
                maxlength="4000"
                [value]="description()"
                (input)="description.set($any($event.target).value)"
              ></textarea>
            </label>
          }
          <div class="row end">
            <button type="button" class="btn quiet" (click)="action.set(null)">
              {{ 'action.cancel' | t }}</button><button
              class="btn primary"
              [disabled]="busy() || (a !== 'restore' && !name().trim())"
            >
              {{ heading() }}
            </button>
          </div>
        </form>
      }
    </p-dialog>
  `,
  styles: `
    select {
      width: auto;
      max-width: 16rem;
    }
    .drawing {
      height: 26rem;
      margin: 1rem 0;
      border: 1px solid var(--line);
    }
    form {
      display: grid;
      gap: 0.9rem;
    }
    .end {
      justify-content: flex-end;
    }
    td .tag {
      margin-left: 0.4rem;
    }
    .changes {
      margin: 0.75rem 0;
      li {
        display: grid;
        grid-template-columns: 7.5rem 1fr;
        gap: 0.75rem;
        padding: 0.5rem 0;
        border-top: 1px solid var(--line);
        p {
          font-size: 0.86rem;
          color: var(--ink-2);
        }
      }
      .tag {
        justify-self: start;
        align-self: start;
      }
    }
    .small {
      font-size: 0.8125rem;
      margin-top: 0.6rem;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class VersionsPage {
  readonly projectId = input.required<string>();
  protected readonly i18n = inject(I18n);
  private readonly api = inject(Api);
  private readonly notifier = inject(Notifier);
  private readonly router = inject(Router);
  private readonly context = inject(ProjectContext);
  protected readonly state = new Loadable<Version[]>();
  protected readonly comparison = new Loadable<VersionComparison>();
  protected readonly from = signal('');
  protected readonly to = signal('');
  protected readonly action = signal<Action | null>(null);
  protected readonly target = signal<Version | null>(null);
  protected readonly name = signal('');
  protected readonly description = signal('');
  protected readonly busy = signal(false);
  protected readonly heading = computed(() => {
    const a = this.action();
    return a
      ? this.i18n.t(
          a === 'publish'
            ? 'versions.publish'
            : a === 'restore'
              ? 'versions.restore'
              : 'action.duplicate',
        )
      : '';
  });

  constructor() {
    effect(() => {
      const id = this.projectId();
      untracked(() => this.reload(id));
    });
    effect(() => {
      const [from, to] = [this.from(), this.to()];
      if (from) {
        untracked(() =>
          this.comparison.load(this.api.compareVersions(this.projectId(), from, to || null)),
        );
      }
    });
  }

  private reload(id: string): void {
    this.state.load(this.api.versions(id), (versions) => {
      // Shows the evolution between the two latest versions, or what changed since the only one.
      this.from.set(versions[1]?.id ?? versions[0]?.id ?? '');
      this.to.set(versions[1] ? versions[0].id : '');
    });
  }
  protected ask(action: Action, version: Version | null = null): void {
    this.target.set(version);
    this.name.set('');
    this.description.set('');
    this.action.set(action);
  }
  protected confirm(event: Event): void {
    event.preventDefault();
    this.busy.set(true);
    const id = this.projectId();
    const failed = (error: unknown) => {
      this.busy.set(false);
      this.notifier.failure(error);
    };
    if (this.action() === 'duplicate') {
      this.api.duplicateVersion(id, this.target()!.id, this.name().trim()).subscribe({
        next: ({ projectId }) => this.router.navigate(['/projects', projectId, 'designer']),
        error: failed,
      });
      return;
    }
    const restoring = this.action() === 'restore';
    (restoring
      ? this.api.restoreVersion(id, this.target()!.id, this.description())
      : this.api.publishVersion(id, this.name().trim(), this.description())
    ).subscribe({
      next: (v) => {
        this.busy.set(false);
        this.action.set(null);
        this.notifier.success(restoring ? 'versions.restored' : 'versions.published', {
          n: v.number,
        });
        this.context.refresh();
        this.reload(id);
      },
      error: failed,
    });
  }

  protected sideName(side: ComparisonSide): string {
    return side.version ? `v${side.version.number}` : this.i18n.t('versions.working');
  }
  protected readonly indicators = computed(() => {
    const { before, after } = this.comparison.data()!;
    const row = (
      name: string,
      a: number | null,
      b: number | null,
      digits: number,
      better: 'up' | 'down' | '',
    ) => {
      const delta = a === null || b === null ? null : b - a;
      const good = delta && better ? (better === 'up') === delta > 0 : null;
      return {
        name,
        before: this.i18n.number(a, digits),
        after: this.i18n.number(b, digits),
        change: delta === null ? '—' : `${delta > 0 ? '+' : ''}${this.i18n.number(delta, digits)}`,
        tone: good === null ? '' : good ? 'good' : 'bad',
      };
    };
    return [
      row(this.i18n.t('score.title'), before.score.overall, after.score.overall, 1, 'up'),
      ...after.score.dimensions.map((d, i) =>
        row(
          `· ${this.i18n.label(d.dimension)}`,
          before.score.dimensions[i].score,
          d.score,
          1,
          'up',
        ),
      ),
      ...SEVERITIES.filter((s) => s !== 'INFO').map((s) =>
        row(
          this.i18n.t('versions.risks', { severity: this.i18n.label(s) }),
          before.risks[s] ?? 0,
          after.risks[s] ?? 0,
          0,
          'down',
        ),
      ),
      row(this.i18n.t('versions.cost'), before.monthlyCost, after.monthlyCost, 2, 'down'),
      row(
        this.i18n.t('versions.capacity'),
        before.maxSustainableRps,
        after.maxSustainableRps,
        0,
        'up',
      ),
      row(
        this.i18n.t('list.components'),
        before.model.components.length,
        after.model.components.length,
        0,
        '',
      ),
      row(
        this.i18n.t('list.connections'),
        before.model.connections.length,
        after.model.connections.length,
        0,
        '',
      ),
    ];
  });

  /** Newer model plus what was removed, so that everything appears in a single drawing. */
  protected readonly union = computed<ArchitectureModel>(() => {
    const { diff, after } = this.comparison.data()!;
    return {
      components: [...after.model.components, ...diff.removedComponents],
      connections: [...after.model.connections, ...diff.removedConnections],
      groups: after.model.groups,
    };
  });
  protected readonly marks = computed<Record<string, NodeMark>>(() => {
    const { diff } = this.comparison.data()!;
    const mark = (tone: string, glyph: string, text: string) => (x: { id: string }) =>
      [x.id, { tone, glyph, text }] as const;
    return Object.fromEntries([
      ...diff.addedComponents.map(mark('good', '+', this.i18n.t('versions.added'))),
      ...diff.removedComponents.map(mark('bad', '−', this.i18n.t('versions.removed'))),
      ...diff.modifiedComponents.map(mark('warn', '~', this.i18n.t('versions.modified'))),
    ]);
  });
  protected readonly edgeMarks = computed<Record<string, string>>(() => {
    const { diff } = this.comparison.data()!;
    return Object.fromEntries([
      ...diff.addedConnections.map((e) => [e.id, 'good']),
      ...diff.removedConnections.map((e) => [e.id, 'bad']),
      ...diff.modifiedConnections.map((e) => [e.id, 'warn']),
    ]);
  });
  protected readonly changes = computed(() => {
    const { diff } = this.comparison.data()!;
    const names = new Map(this.union().components.map((c) => [c.id, c.name]));
    const edge = (e: { id: string; sourceId: string; targetId: string; protocol: string }) => ({
      id: e.id,
      name: `${names.get(e.sourceId)} → ${names.get(e.targetId)} (${this.i18n.label(e.protocol)})`,
    });
    const kind =
      (tone: string, icon: string, text: string) =>
      (x: {
        id: string;
        name: string;
        changes?: { property: string; before: unknown; after: unknown }[];
      }) => ({
        id: x.id,
        name: x.name,
        tone,
        icon,
        kind: text,
        details: (x.changes ?? []).map(
          (c) =>
            `${this.i18n.dynamic(`prop.${c.property}`, c.property)}: ${this.value(c.before)} → ${this.value(c.after)}`,
        ),
      });
    const added = kind('good', 'pi-plus-circle', this.i18n.t('versions.added'));
    const removed = kind('bad', 'pi-minus-circle', this.i18n.t('versions.removed'));
    const modified = kind('warn', 'pi-pencil', this.i18n.t('versions.modified'));
    return [
      ...diff.addedComponents.map(added),
      ...diff.addedConnections.map(edge).map(added),
      ...diff.removedComponents.map(removed),
      ...diff.removedConnections.map(edge).map(removed),
      ...diff.modifiedComponents.map(modified),
      ...diff.modifiedConnections.map(modified),
    ];
  });
  private value(v: unknown): string {
    if (v === null || v === undefined || v === '') {
      return this.i18n.t('prop.unknown');
    }
    return typeof v === 'boolean'
      ? this.i18n.t(v ? 'prop.yes' : 'prop.no')
      : typeof v === 'number'
        ? this.i18n.number(v, 3)
        : this.i18n.label(String(v)) === String(v).toLowerCase()
          ? String(v)
          : this.i18n.label(String(v));
  }
}
