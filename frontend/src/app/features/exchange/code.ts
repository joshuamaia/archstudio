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
import { DomSanitizer } from '@angular/platform-browser';
import { Api } from '../../core/api/api';
import type { ExportFormat, Version } from '../../core/api/models';
import { TranslatePipe } from '../../core/i18n/i18n';
import { Notifier } from '../../core/notifier';
import { ProjectContext } from '../../layout/project-context';
import { download, fileName, svgToPng } from '../../shared/files';
import { Loadable } from '../../shared/loadable';
import { StatusView } from '../../shared/ui/ui';

const FORMATS: { format: ExportFormat; name: string; extension: string; type: string }[] = [
  { format: 'json', name: 'JSON', extension: 'json', type: 'application/json' },
  { format: 'mermaid', name: 'Mermaid', extension: 'mmd', type: 'text/plain;charset=utf-8' },
  { format: 'plantuml', name: 'PlantUML', extension: 'puml', type: 'text/plain;charset=utf-8' },
  { format: 'markdown', name: 'Markdown', extension: 'md', type: 'text/markdown;charset=utf-8' },
  { format: 'svg', name: 'SVG', extension: 'svg', type: 'image/svg+xml' },
];

@Component({
  selector: 'app-code',
  imports: [TranslatePipe, StatusView],
  template: `
    <div class="page">
      <div class="page-head">
        <div>
          <h1>{{ 'code.title' | t }}</h1>
          <p>{{ 'code.subtitle' | t }}</p>
        </div>
      </div>
      <section class="panel">
        <header>
          <div class="row" role="group" [attr.aria-label]="'code.format' | t">
            @for (f of formats; track f.format) {
              <button
                type="button"
                class="btn"
                [attr.aria-pressed]="f.format === format()"
                (click)="format.set(f.format)"
              >
                {{ f.name }}
              </button>
            }
          </div>
          <label class="row"
            >{{ 'versions.version' | t
            }}<select class="input" (change)="versionId.set($any($event.target).value)">
              <option value="">{{ 'versions.working' | t }}</option>
              @for (v of versions.data(); track v.id) {
                <option [value]="v.id">v{{ v.number }} · {{ v.name }}</option>
              }
            </select></label
          >
        </header>
        <app-status [state]="content" />
        @if (content.data(); as text) {
          <div class="row tools">
            <button type="button" class="btn" (click)="copy(text)">
              <i class="pi pi-copy" aria-hidden="true"></i>{{ 'action.copy' | t }}
            </button>
            <button type="button" class="btn" (click)="save(text)">
              <i class="pi pi-download" aria-hidden="true"></i>{{ 'code.download' | t }}
            </button>
            @if (format() === 'svg') {
              <button type="button" class="btn" (click)="png(text)">
                <i class="pi pi-image" aria-hidden="true"></i>{{ 'code.png' | t }}
              </button>
            }
          </div>
          @if (format() === 'svg') {
            <div class="preview" tabindex="0" role="region" [attr.aria-label]="'code.preview' | t">
              <img [src]="image()" [alt]="'code.preview' | t" />
            </div>
          } @else {
            <pre tabindex="0"><code>{{ pretty() }}</code></pre>
          }
        }
        @if (format() === 'json') {
          <p class="muted">{{ 'code.jsonHint' | t }}</p>
        }
      </section>
    </div>
  `,
  styles: `
    select {
      width: auto;
      max-width: 16rem;
    }
    .tools {
      margin-bottom: 0.75rem;
    }
    pre {
      max-height: 34rem;
      overflow: auto;
      margin: 0 0 0.75rem;
      padding: 1rem;
      background: var(--surface-2);
      border-radius: var(--radius);
      line-height: 1.5;
    }
    .preview {
      overflow: auto;
      border: 1px solid var(--line);
      img {
        display: block;
        max-width: 100%;
        height: auto;
        margin: auto;
      }
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CodePage {
  readonly projectId = input.required<string>();
  private readonly api = inject(Api);
  private readonly notifier = inject(Notifier);
  private readonly context = inject(ProjectContext);
  private readonly sanitizer = inject(DomSanitizer);
  protected readonly formats = FORMATS;
  protected readonly format = signal<ExportFormat>('json');
  protected readonly versionId = signal('');
  protected readonly versions = new Loadable<Version[]>();
  protected readonly content = new Loadable<string>();
  protected readonly pretty = computed(() => {
    const text = this.content.data() ?? '';
    return this.format() === 'json' && text.startsWith('{')
      ? JSON.stringify(JSON.parse(text), null, 2)
      : text;
  });
  /** Inside an img element an SVG can neither run scripts nor load anything. */
  protected readonly image = computed(() =>
    this.sanitizer.bypassSecurityTrustUrl(
      `data:image/svg+xml;charset=utf-8,${encodeURIComponent(this.content.data() ?? '')}`,
    ),
  );

  constructor() {
    effect(() => {
      const id = this.projectId();
      untracked(() => this.versions.load(this.api.versions(id)));
    });
    effect(() => {
      const [id, format, version] = [this.projectId(), this.format(), this.versionId()];
      untracked(() => {
        this.content.data.set(undefined);
        this.content.load(this.api.export(id, format, version || null));
      });
    });
  }

  protected async copy(text: string): Promise<void> {
    await navigator.clipboard.writeText(this.format() === 'json' ? this.pretty() : text);
    this.notifier.success('action.copied');
  }
  private name(extension: string): string {
    return fileName(this.context.project.data()?.name ?? '', extension);
  }
  protected save(text: string): void {
    const f = FORMATS.find((x) => x.format === this.format())!;
    download(this.name(f.extension), this.format() === 'json' ? this.pretty() : text, f.type);
  }
  protected async png(svg: string): Promise<void> {
    try {
      download(this.name('png'), await svgToPng(svg));
    } catch (error) {
      this.notifier.failure(error);
    }
  }
}
