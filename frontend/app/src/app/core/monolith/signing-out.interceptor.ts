import { HttpInterceptorFn } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { NavigationEnd, Router } from '@angular/router';
import { EMPTY, Subject, filter, finalize, takeUntil } from 'rxjs';

import { API } from '../config/api.config';

/**
 * Closed from the moment the logout is sent until the screen that was open is gone: clearing the
 * session makes that screen and its pollers ask again, and every one of those answers 401.
 */
@Injectable({ providedIn: 'root' })
export class SignOutGate {
  readonly closing = new Subject<void>();
  closed = false;
  /** The logout was answered: the next finished navigation leaves the old screen behind. */
  answered = false;

  constructor() {
    inject(Router)
      .events.pipe(filter(event => event instanceof NavigationEnd))
      .subscribe(() => {
        if (this.answered) this.open();
      });
  }

  close(): void {
    this.closed = true;
    this.answered = false;
    this.closing.next();
  }

  open(): void {
    this.closed = false;
    this.answered = false;
  }
}

export const signingOutInterceptor: HttpInterceptorFn = (request, next) => {
  const gate = inject(SignOutGate);
  if (request.url === API.logout) {
    gate.close();
    return next(request).pipe(finalize(() => (gate.answered = true)));
  }
  // Signing in again, or anything public, opens it back.
  if (/\/(auth|public)\//.test(request.url)) {
    gate.open();
    return next(request);
  }
  return gate.closed ? EMPTY : next(request).pipe(takeUntil(gate.closing));
};
