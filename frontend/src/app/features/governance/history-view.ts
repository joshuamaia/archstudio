import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Api } from '../../core/api/api';
import type { GovernanceEvent } from '../../core/api/models';
import { I18n, LabelPipe, TranslatePipe } from '../../core/i18n/i18n';
import { Loadable } from '../../shared/loadable';
import { StatusView } from '../../shared/ui/ui';
import { GovernanceStore } from './store';

/** Audit trail of alerts, reviews and simulated evidence. */
@Component({
  selector: 'app-governance-history',
  imports: [RouterLink, TranslatePipe, LabelPipe, StatusView],
  template: `
    <section class="panel">
      <h2>{{ 'governance.view.history' | t }}</h2>
      <app-status [state]="events" />
      <div
        class="table-wrap"
        tabindex="0"
        role="region"
        [attr.aria-label]="'governance.view.history' | t"
      >
        <table class="data">
          <thead>
            <tr>
              <th scope="col">{{ 'field.date' | t }}</th>
              <th scope="col">{{ 'simulation.events' | t }}</th>
              <th scope="col">{{ 'decisions.decision' | t }}</th>
              <th scope="col">{{ 'governance.note' | t }}</th>
            </tr>
          </thead>
          <tbody>
            @for (e of events.data(); track e.id) {
              <tr>
                <td>{{ i18n.date(e.createdAt) }}</td>
                <td>{{ e.type | label }}</td>
                <td>
                  <a routerLink="../decisions" [queryParams]="{ decision: e.decisionId }">{{
                    store.titleOf(e.decisionId)
                  }}</a>
                </td>
                <td>{{ note(e.note) }}</td>
              </tr>
            } @empty {
              <tr>
                <td colspan="4" class="muted">{{ 'governance.noEvents' | t }}</td>
              </tr>
            }
          </tbody>
        </table>
      </div>
    </section>
  `,
  styles: `
    td a {
      display: inline-block;
      min-height: 1.5rem;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class HistoryView {
  protected readonly store = inject(GovernanceStore);
  protected readonly i18n = inject(I18n);
  protected readonly events = new Loadable<GovernanceEvent[]>();

  constructor() {
    this.events.load(inject(Api).governanceEvents(this.store.projectId()));
  }
  /** Notes written by the system start with a constant, optionally followed by the text of a person. */
  protected note(text: string): string {
    const match = /^([A-Z_]{4,})(?:: ([\s\S]*))?$/.exec(text);
    return match ? [this.i18n.label(match[1]), match[2]].filter(Boolean).join(': ') : text || '—';
  }
}
