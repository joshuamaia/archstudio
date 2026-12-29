import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Api } from '../../core/api/api';
import type { DriftReport, Version } from '../../core/api/models';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import { Loadable } from '../../shared/loadable';
import { Badge, StatusView } from '../../shared/ui/ui';
import { EvidenceView } from './evidence-view';
import { adr, GovernanceStore } from './store';

@Component({
  selector: 'app-drift-view',
  imports: [RouterLink, TranslatePipe, LabelPipe, Badge, StatusView, EvidenceView],
  template: `
    <section class="panel">
      <header>
        <p class="muted">{{ 'governance.driftText' | t }}</p>
        <label class="row small"
          >{{ 'governance.driftReference' | t }}
          <select class="input" (change)="load($any($event.target).value || null)">
            <option value="">{{ 'governance.driftAutomatic' | t }}</option>
            @for (v of versions.data(); track v.id) {
              <option [value]="v.id">v{{ v.number }} · {{ v.name }}</option>
            }
          </select></label
        >
      </header>
      <app-status [state]="report" />
      @if (report.data(); as r) {
        @if (r.referenceVersion === null) {
          <p class="notice">{{ 'governance.noReference' | t }}</p>
        } @else {
          <dl class="figures">
            <div>
              <dt>{{ 'indicator.drift' | t }}</dt>
              <dd>
                {{ i18n.number(r.score) }}<small>{{ 'indicator.lower' | t }}</small>
              </dd>
            </div>
            <div>
              <dt>{{ 'governance.reference' | t }}</dt>
              <dd>v{{ r.referenceVersion }}</dd>
            </div>
            <div>
              <dt>{{ 'versions.added' | t }}</dt>
              <dd>{{ r.diff.addedComponents.length + r.diff.addedConnections.length }}</dd>
            </div>
            <div>
              <dt>{{ 'versions.removed' | t }}</dt>
              <dd>{{ r.diff.removedComponents.length + r.diff.removedConnections.length }}</dd>
            </div>
            <div>
              <dt>{{ 'versions.modified' | t }}</dt>
              <dd>{{ r.diff.modifiedComponents.length + r.diff.modifiedConnections.length }}</dd>
            </div>
          </dl>
        }
      }
    </section>
    @if (report.data(); as r) {
      <section class="panel">
        <h2>{{ 'governance.driftDecisions' | t }}</h2>
        @for (d of r.decisions; track d.decisionId) {
          <article>
            <h3>
              <a routerLink="../decisions" [queryParams]="{ decision: d.decisionId }"
                >{{ adr(d.number) }} · {{ d.title }}</a
              >
            </h3>
            @if (d.changedIds.length) {
              <p class="muted">
                {{ 'governance.changedElements' | t: { names: names(d.changedIds) } }}
              </p>
            }
            @for (h of d.hits; track $index) {
              <div class="hit">
                <p class="row">
                  <strong>{{ h.type | label }}</strong><app-badge [value]="h.severity" /><span
                    class="tag"
                    [class.bad]="h.classification === 'INCOMPATIBLE'"
                    >{{ h.classification | label }}</span
                  >
                </p>
                <app-evidence [projectId]="store.projectId()" [evidence]="h.evidence" />
              </div>
            } @empty {
              <p class="muted">{{ 'governance.driftQuiet' | t }}</p>
            }
          </article>
        } @empty {
          <p class="muted">{{ 'governance.driftNone' | t }}</p>
        }
      </section>
      @if (r.changesWithoutDecision.length) {
        <section class="panel">
          <h2>{{ 'governance.withoutDecision' | t }}</h2>
          <ul>
            @for (id of r.changesWithoutDecision; track id) {
              <li>{{ r.names[id] }}</li>
            }
          </ul>
        </section>
      }
    }
  `,
  styles: `
    :host {
      display: grid;
      gap: 1.25rem;
      min-width: 0;
    }
    .small {
      font-size: 0.875rem;
      .input {
        width: auto;
        max-width: 100%;
      }
    }
    article {
      padding: 0.85rem 0;
      border-bottom: 1px solid var(--line);
      display: grid;
      gap: 0.5rem;
      &:last-child {
        border: 0;
      }
    }
    h3 a {
      display: inline-block;
      min-height: 1.5rem;
    }
    .hit {
      border-left: 3px solid var(--line-strong);
      padding-left: 0.9rem;
      display: grid;
      gap: 0.4rem;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DriftView {
  protected readonly store = inject(GovernanceStore);
  protected readonly i18n = inject(I18n);
  protected readonly adr = adr;
  private readonly api = inject(Api);
  protected readonly report = new Loadable<DriftReport>();
  protected readonly versions = new Loadable<Version[]>();
  private readonly labels = computed(() => this.report.data()?.names ?? {});

  constructor() {
    this.versions.load(this.api.versions(this.store.projectId()));
    this.load(null);
  }
  protected load(versionId: string | null): void {
    this.report.load(this.api.drift(this.store.projectId(), versionId));
  }
  protected names(ids: string[]): string {
    return ids.map((id) => this.labels()[id] ?? this.store.nameOf(id)).join(', ');
  }
}
