import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  untracked,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { Api } from '../../core/api/api';
import type { TraceMatrix } from '../../core/api/models';
import { TranslatePipe } from '../../core/i18n/i18n';
import { Loadable } from '../../shared/loadable';
import { Badge } from '../../shared/ui/ui';
import { adr } from './store';

/** Decisions that cover the component selected in the designer. */
@Component({
  selector: 'app-component-decisions',
  imports: [RouterLink, TranslatePipe, Badge],
  template: `
    @if (matrix.data()) {
      <h3>{{ 'decisions.ofComponent' | t }}</h3>
      @for (d of decisions(); track d.id) {
        <p class="row">
          <a
            [routerLink]="['/projects', projectId(), 'governance']"
            [queryParams]="{ view: 'trace', component: componentId(), decision: d.id }"
            >{{ adr(d.number) }} · {{ d.title }}</a
          >
          @if (d.reviewState !== 'UP_TO_DATE') {
            <app-badge [value]="d.reviewState" />
          }
        </p>
      } @empty {
        <p class="muted">{{ 'decisions.componentNone' | t }}</p>
      }
    }
  `,
  styles: `
    :host {
      display: grid;
      gap: 0.35rem;
      font-size: 0.86rem;
    }
    a {
      display: inline-block;
      min-height: 1.5rem;
      overflow-wrap: anywhere;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ComponentDecisions {
  readonly projectId = input.required<string>();
  readonly componentId = input.required<string>();
  private readonly api = inject(Api);
  protected readonly adr = adr;
  protected readonly matrix = new Loadable<TraceMatrix>();
  protected readonly decisions = computed(() =>
    this.matrix
      .data()!
      .decisions.filter((r) => r.componentIds.includes(this.componentId()))
      .map((r) => r.decision),
  );

  constructor() {
    effect(() => {
      const id = this.projectId();
      untracked(() => this.matrix.load(this.api.traceMatrix(id)));
    });
  }
}
