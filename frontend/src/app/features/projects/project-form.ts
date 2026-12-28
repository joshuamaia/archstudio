import { ChangeDetectionStrategy, Component, inject, input, OnInit, output } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import type { Project, ProjectInput, ProjectStatus, TemplateSummary } from '../../core/api/models';
import { LabelPipe, TranslatePipe } from '../../core/i18n/i18n';

const notBlank = Validators.pattern(/\S/);

@Component({
  selector: 'app-project-form',
  imports: [ReactiveFormsModule, TranslatePipe, LabelPipe],
  template: `
    <form [formGroup]="form" (ngSubmit)="submit()">
      <label class="field"
        ><span>{{ 'field.name' | t }}</span>
        <input class="input" formControlName="name" maxlength="120" autocomplete="off" />
        @if (form.controls.name.touched && form.controls.name.invalid) {
          <small class="invalid" role="alert">{{ 'validation.required' | t }}</small>
        }
      </label>
      <label class="field"
        ><span>{{ 'field.description' | t }}</span
        ><textarea class="input" formControlName="description" rows="2" maxlength="4000"></textarea>
      </label>
      <div class="fields">
        <label class="field"
          ><span>{{ 'field.category' | t }}</span>
          <input class="input" formControlName="category" maxlength="60" />
          @if (form.controls.category.touched && form.controls.category.invalid) {
            <small class="invalid" role="alert">{{ 'validation.required' | t }}</small>
          }
        </label>
        @if (project()) {
          <label class="field"
            ><span>{{ 'field.status' | t }}</span>
            <select class="input" formControlName="status">
              @for (s of statuses; track s) {
                <option [value]="s">{{ s | label }}</option>
              }
            </select></label
          >
        } @else {
          <label class="field"
            ><span>{{ 'projects.template' | t }}</span>
            <select class="input" formControlName="templateId">
              <option value="">{{ 'projects.blank' | t }}</option>
              @for (t of templates(); track t.id) {
                <option [value]="t.id">
                  {{ t.name }}{{ t.antipattern ? ' (' + ('templates.antipattern' | t) + ')' : '' }}
                </option>
              }
            </select></label
          >
        }
      </div>
      <label class="field"
        ><span>{{ 'field.tags' | t }}</span
        ><input class="input" formControlName="tags" /><small>{{
          'projects.tagsHint' | t
        }}</small></label
      >
      <label class="field"
        ><span>{{ 'field.requirements' | t }}</span
        ><textarea
          class="input"
          formControlName="requirements"
          rows="4"
          maxlength="8000"
          [placeholder]="'projects.requirementsHint' | t"
        ></textarea>
      </label>
      <div class="row end">
        <button type="button" class="btn quiet" (click)="cancelled.emit()">
          {{ 'action.cancel' | t }}
        </button>
        <button class="btn primary" [disabled]="busy()">
          {{ (project() ? 'action.save' : 'projects.create') | t }}
        </button>
      </div>
    </form>
  `,
  styles: `
    form {
      display: grid;
      gap: 0.9rem;
    }
    .end {
      justify-content: flex-end;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ProjectForm implements OnInit {
  readonly project = input<Project | null>(null);
  readonly template = input<string>('');
  readonly templates = input<TemplateSummary[]>([]);
  readonly busy = input(false);
  readonly saved = output<ProjectInput>();
  readonly cancelled = output<void>();
  protected readonly statuses: ProjectStatus[] = ['DRAFT', 'ACTIVE', 'ARCHIVED'];

  protected readonly form = inject(NonNullableFormBuilder).group({
    name: ['', [Validators.required, notBlank]],
    description: [''],
    category: ['', [Validators.required, notBlank]],
    tags: [''],
    requirements: [''],
    templateId: [''],
    status: ['DRAFT' as ProjectStatus],
  });

  ngOnInit(): void {
    const p = this.project();
    this.form.patchValue(
      p ? { ...p, templateId: '', tags: p.tags.join(', ') } : { templateId: this.template() },
    );
  }

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      return;
    }
    const { tags, templateId, status, ...rest } = this.form.getRawValue();
    const p = this.project();
    this.saved.emit({
      ...rest,
      name: rest.name.trim(),
      tags: [
        ...new Set(
          tags
            .split(',')
            .map((t) => t.trim().slice(0, 30))
            .filter(Boolean),
        ),
      ].slice(0, 12),
      ...(p ? { status, revision: p.revision } : { templateId: templateId || null }),
    });
  }
}
