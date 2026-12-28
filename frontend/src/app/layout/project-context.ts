import { inject, Injectable } from '@angular/core';
import { Api } from '../core/api/api';
import type { Project } from '../core/api/models';
import { Loadable } from '../shared/loadable';

/** Project shown by the current route. Provided by {@link ProjectShell}, so it dies with it. */
@Injectable()
export class ProjectContext {
  private readonly api = inject(Api);
  readonly project = new Loadable<Project>();

  open(id: string): void {
    this.project.load(this.api.project(id));
  }

  refresh(): void {
    this.project.retry();
  }
}
