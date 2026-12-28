import { CanDeactivateFn } from '@angular/router';

export interface HasUnsavedChanges {
  canLeave(): boolean | Promise<boolean>;
}

export const unsavedChanges: CanDeactivateFn<HasUnsavedChanges> = (page) => page.canLeave();
