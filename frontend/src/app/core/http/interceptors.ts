import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { I18n } from '../i18n/i18n';
import { Problem } from './problem';

/** Rule texts, templates and reports are written by the server in the language of the interface. */
export const languageInterceptor: HttpInterceptorFn = (request, next) =>
  next(request.clone({ setHeaders: { 'Accept-Language': inject(I18n).language() } }));

/** Every consumer receives a {@link Problem}, whatever the origin of the failure. */
export const problemInterceptor: HttpInterceptorFn = (request, next) =>
  next(request).pipe(catchError((error: unknown) => throwError(() => Problem.from(error))));
