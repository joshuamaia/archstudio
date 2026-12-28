import { ChangeDetectionStrategy, Component, inject, input, model } from '@angular/core';
import { DOCUMENT } from '@angular/common';

/** Vertical bar that changes the width of a panel with the pointer or with the arrow keys. */
@Component({
  selector: 'app-resizer',
  template: '',
  host: {
    role: 'separator',
    tabindex: '0',
    'aria-orientation': 'vertical',
    '[attr.aria-label]': 'label()',
    '[attr.aria-valuenow]': 'width()',
    '[attr.aria-valuemin]': 'min()',
    '[attr.aria-valuemax]': 'max()',
    '(pointerdown)': 'start($event)',
    '(keydown.arrowleft)': 'step(-16, $event)',
    '(keydown.arrowright)': 'step(16, $event)',
  },
  styles: `
    :host {
      width: 5px;
      cursor: col-resize;
      background: var(--line);
      touch-action: none;
      &:hover,
      &:focus-visible {
        background: var(--primary);
        outline: 0;
      }
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Resizer {
  readonly width = model.required<number>();
  readonly label = input.required<string>();
  readonly min = input(200);
  readonly max = input(520);
  /** The panel is on the right of the bar. */
  readonly reverse = input(false);
  private readonly document = inject(DOCUMENT);

  protected start(event: PointerEvent): void {
    event.preventDefault();
    const from = event.clientX;
    const initial = this.width();
    const move = (e: PointerEvent) =>
      this.set(initial + (e.clientX - from) * (this.reverse() ? -1 : 1));
    const stop = () => {
      this.document.removeEventListener('pointermove', move);
      this.document.removeEventListener('pointerup', stop);
    };
    this.document.addEventListener('pointermove', move);
    this.document.addEventListener('pointerup', stop);
  }

  protected step(delta: number, event: Event): void {
    event.preventDefault();
    this.set(this.width() + delta * (this.reverse() ? -1 : 1));
  }

  private set(value: number): void {
    this.width.set(Math.min(this.max(), Math.max(this.min(), Math.round(value))));
  }
}
