import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { ConfirmDialog } from 'primeng/confirmdialog';
import { Toast } from 'primeng/toast';
import { I18n, Language, TranslatePipe } from '../core/i18n/i18n';
import type { TextKey } from '../core/i18n/en-US';
import { ThemeService } from '../core/theme';

const STORAGE = 'archstudio.sidebar';

@Component({
  selector: 'app-shell',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, TranslatePipe, Toast, ConfirmDialog],
  template: `
    <a class="skip" href="#content" (click)="skip($event)">{{ 'nav.skip' | t }}</a>
    <aside [class.collapsed]="collapsed()">
      <a class="brand" routerLink="/" aria-label="ArchStudio">
        <img src="logo.svg" alt="" width="30" height="30" />
        <span>ArchStudio</span>
      </a>
      <nav [attr.aria-label]="'nav.main' | t">
        @for (item of items; track item.path) {
          <a
            [routerLink]="item.path"
            routerLinkActive="active"
            ariaCurrentWhenActive="page"
            [routerLinkActiveOptions]="{ exact: item.path === '/' }"
            [attr.title]="collapsed() ? (item.label | t) : null"
          >
            <i class="pi" [class]="item.icon" aria-hidden="true"></i
            ><span>{{ item.label | t }}</span>
          </a>
        }
      </nav>
      <div class="tools">
        <button type="button" (click)="switchLanguage()" [attr.title]="'nav.language' | t">
          <i class="pi pi-language" aria-hidden="true"></i
          ><span>{{ i18n.language() === 'pt-BR' ? 'English' : 'Português' }}</span>
        </button>
        <button type="button" (click)="theme.toggle()" [attr.title]="'nav.theme' | t">
          <i
            class="pi"
            [class.pi-moon]="theme.theme() === 'light'"
            [class.pi-sun]="theme.theme() === 'dark'"
            aria-hidden="true"
          ></i>
          <span>{{ (theme.theme() === 'light' ? 'nav.dark' : 'nav.light') | t }}</span>
        </button>
        <button type="button" (click)="toggle()" [attr.aria-expanded]="!collapsed()">
          <i
            class="pi"
            [class.pi-angle-double-left]="!collapsed()"
            [class.pi-angle-double-right]="collapsed()"
            aria-hidden="true"
          ></i>
          <span>{{ (collapsed() ? 'nav.expand' : 'nav.collapse') | t }}</span>
        </button>
      </div>
    </aside>
    <main id="content" tabindex="-1"><router-outlet /></main>
    <div class="overlays">
      <p-toast position="bottom-right" /><p-confirmdialog [style]="{ width: 'min(28rem, 92vw)' }" />
    </div>
  `,
  styleUrl: './shell.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Shell {
  protected readonly i18n = inject(I18n);
  protected readonly theme = inject(ThemeService);
  protected readonly collapsed = signal(localStorage.getItem(STORAGE) === 'collapsed');
  protected readonly items: { path: string; icon: string; label: TextKey }[] = [
    { path: '/', icon: 'pi-home', label: 'nav.dashboard' },
    { path: '/projects', icon: 'pi-folder', label: 'nav.projects' },
    { path: '/templates', icon: 'pi-clone', label: 'nav.templates' },
    { path: '/catalog', icon: 'pi-th-large', label: 'nav.catalog' },
    { path: '/settings', icon: 'pi-cog', label: 'nav.settings' },
  ];

  protected toggle(): void {
    this.collapsed.update((v) => !v);
    localStorage.setItem(STORAGE, this.collapsed() ? 'collapsed' : 'open');
  }

  protected skip(event: Event): void {
    event.preventDefault();
    document.getElementById('content')?.focus();
  }

  protected async switchLanguage(): Promise<void> {
    const next: Language = this.i18n.language() === 'pt-BR' ? 'en-US' : 'pt-BR';
    await this.i18n.use(next);
    // Rule texts and templates come translated from the server.
    location.reload();
  }
}
