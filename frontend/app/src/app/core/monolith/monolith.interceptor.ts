import {
  HttpEvent,
  HttpHandlerFn,
  HttpInterceptorFn,
  HttpParams,
  HttpRequest,
  HttpResponse,
} from '@angular/common/http';
import { Observable, catchError, filter, isObservable, map, of, throwError } from 'rxjs';

import { snakeToCamel, transformKeys } from '../utils/case-converter.util';
import type { AdapterRoute, CallOptions, Monolith } from './adapter';
import { ADAPTER_ROUTES } from './adapters';
import { MONOLITH } from './monolith-mode';
import { toFrontProblem } from './problem';
import { sessionRenewalInterceptor } from './session-renewal.interceptor';
import { signingOutInterceptor } from './signing-out.interceptor';

interface Match {
  route: AdapterRoute;
  path: Record<string, string>;
}

export function matchRoute(
  routes: readonly AdapterRoute[],
  method: string,
  url: string,
): Match | null {
  const segments = url.split('?')[0].split('/');
  for (const route of routes) {
    if (route.method !== method) continue;
    const expected = route.path.split('/');
    if (expected.length !== segments.length) continue;
    const path: Record<string, string> = {};
    const matches = expected.every((part, index) => {
      if (!part.startsWith(':')) return part === segments[index];
      path[part.slice(1)] = decodeURIComponent(segments[index]);
      return segments[index] !== '';
    });
    if (matches) return { route, path };
  }
  return null;
}

function monolithThrough(original: HttpRequest<unknown>, next: HttpHandlerFn): Monolith {
  const send = <T>(
    method: string,
    url: string,
    options: CallOptions = {},
  ): Observable<HttpResponse<T>> => {
    let params = new HttpParams();
    for (const [name, value] of Object.entries(options.query ?? {})) {
      if (value !== undefined && value !== null && value !== '') params = params.set(name, value);
    }
    const request = new HttpRequest<unknown>(method, url, options.body ?? null, {
      context: original.context,
      params,
      responseType: options.responseType ?? 'json',
      withCredentials: original.withCredentials,
    });
    return next(request).pipe(
      filter((event): event is HttpResponse<T> => event instanceof HttpResponse),
      catchError(error => throwError(() => toFrontProblem(error))),
    );
  };
  const body = <T>(method: string, url: string, options?: CallOptions): Observable<T> =>
    send<T>(method, url, options).pipe(map(response => response.body as T));
  return {
    send,
    get: (url, query) => body('GET', url, { query }),
    post: (url, payload) => body('POST', url, { body: payload }),
    put: (url, payload) => body('PUT', url, { body: payload }),
  };
}

/** Some services write the query in the URL and others pass it as params: adapters see both. */
function queryOf(request: HttpRequest<unknown>): HttpParams {
  let query = new HttpParams();
  const written = new URLSearchParams(request.url.split('?')[1] ?? '');
  for (const [name, value] of written) query = query.append(name, value);
  for (const name of request.params.keys()) {
    for (const value of request.params.getAll(name) ?? []) query = query.append(name, value);
  }
  return query;
}

/** Answers the old routes with the monolith; anything without an adapter goes out as it came. */
export function adapterInterceptor(routes: readonly AdapterRoute[]): HttpInterceptorFn {
  return (request, next): Observable<HttpEvent<unknown>> => {
    const match = matchRoute(routes, request.method, request.url);
    if (!match) {
      return next(request).pipe(catchError(error => throwError(() => toFrontProblem(error))));
    }
    const result = match.route.handle(
      {
        path: match.path,
        query: queryOf(request),
        body: (transformKeys(request.body ?? {}, snakeToCamel) ?? {}) as Record<string, unknown>,
        original: request,
      },
      monolithThrough(request, next),
    );
    return (isObservable(result) ? result : of(result)).pipe(
      map(value =>
        value instanceof HttpResponse
          ? value
          : new HttpResponse({ body: value, status: 200, url: request.url }),
      ),
    );
  };
}

export const monolithInterceptors: HttpInterceptorFn[] = MONOLITH
  ? // The renewal goes last: it repeats the one request of the monolith that answered 401, not a
    // whole adapter that may already have written something.
    [signingOutInterceptor, adapterInterceptor(ADAPTER_ROUTES), sessionRenewalInterceptor]
  : [];
