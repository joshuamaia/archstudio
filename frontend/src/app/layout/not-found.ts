import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslatePipe } from '../core/i18n/i18n';
import { EmptyView } from '../shared/ui/ui';

@Component({
  selector: 'app-not-found',
  imports: [EmptyView, RouterLink, TranslatePipe],
  template: `<div class="page">
    <app-empty icon="map" [heading]="'notFound.title' | t" [text]="'notFound.text' | t"
      ><a class="btn primary" routerLink="/">{{ 'nav.dashboard' | t }}</a></app-empty
    >
  </div>`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class NotFoundPage {}
