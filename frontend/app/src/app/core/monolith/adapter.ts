import { HttpParams, HttpRequest, HttpResponse } from '@angular/common/http';
import { Observable } from 'rxjs';

import type { SpringPage } from '../pagination';

/**
 * Contract of the monolith adapters. A screen keeps calling the old microservice route and its old
 * shape; an adapter answers it with the routes of `backend/`. One file per feature in `adapters/`.
 */

/** The old request, already matched against an adapter route. */
export interface OldRequest {
  /** The `:name` segments of the route, decoded. */
  readonly path: Readonly<Record<string, string>>;
  /** Query parameters of the old request. */
  readonly query: HttpParams;
  /** Body with camelCase keys, whatever the old service expected on the wire. */
  readonly body: Record<string, unknown>;
  readonly original: HttpRequest<unknown>;
}

export interface CallOptions {
  body?: unknown;
  query?: Record<string, string | number | boolean | null | undefined>;
  responseType?: 'json' | 'blob';
}

/** Calls to the monolith, sent through the rest of the interceptor chain. */
export interface Monolith {
  send<T>(method: string, url: string, options?: CallOptions): Observable<HttpResponse<T>>;
  get<T>(url: string, query?: CallOptions['query']): Observable<T>;
  post<T>(url: string, body?: unknown): Observable<T>;
  put<T>(url: string, body?: unknown): Observable<T>;
}

export interface AdapterRoute {
  readonly method: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE';
  /** Old path, without query: literal segments and `:name` placeholders. */
  readonly path: string;
  /** Emits the old body, or a whole `HttpResponse` to choose status and headers. */
  handle(request: OldRequest, monolith: Monolith): Observable<unknown>;
}

/** `PageResponse` of the monolith. */
export interface Page<T> {
  items: T[];
  page: number;
  size: number;
  totalItems: number;
}

export function springPage<T, R = T>(page: Page<T>, map?: (item: T) => R): SpringPage<R> {
  return {
    content: (map ? page.items.map(map) : page.items) as R[],
    page: page.page,
    size: page.size,
    totalElements: page.totalItems,
    totalPages: Math.ceil(page.totalItems / page.size),
  };
}
