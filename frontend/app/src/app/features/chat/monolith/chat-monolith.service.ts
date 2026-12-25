import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable, map, tap } from 'rxjs';

import { skipErrorToast } from '../../../core/interceptors/auth.interceptor';
import { pollWhileVisible } from '../../../core/monolith/polling';

const API = '/api/v1/chat';
/** How often the badge and the room list are asked again. */
export const ROOMS_POLL_MS = 30_000;
/** How often the open room asks for what is new. */
export const ROOM_POLL_MS = 5_000;

export interface ChatPerson {
  id: string;
  firstNames: string | null;
  lastNames: string | null;
}

export interface MonolithRoom {
  id: string;
  kind: 'COHORT' | 'DIRECT';
  title: string | null;
  canWrite: boolean;
  lastSeq: number;
  unread: number;
}

export interface MonolithMessage {
  id: string;
  seq: number;
  author: ChatPerson;
  body: string | null;
  hidden: boolean;
  sentAt: string;
}

export const personName = (person: ChatPerson): string =>
  `${person.firstNames ?? ''} ${person.lastNames ?? ''}`.trim();

/**
 * Chat of the monolith: rooms (one per cohort plus directs) and their messages. There is no live
 * connection, so it asks every so often; a hidden tab asks nothing.
 */
@Injectable({ providedIn: 'root' })
export class ChatMonolithService {
  private readonly http = inject(HttpClient);
  private readonly quiet = { context: skipErrorToast() };

  private readonly unreadState = signal(0);
  readonly unread = computed(() => this.unreadState());
  private stopPolling: (() => void) | null = null;

  start(): void {
    if (this.stopPolling) return;
    this.stopPolling = pollWhileVisible(ROOMS_POLL_MS, () => this.refreshUnread());
    this.refreshUnread();
  }

  stop(): void {
    this.stopPolling?.();
    this.stopPolling = null;
    this.unreadState.set(0);
  }

  refreshUnread(): void {
    this.http.get<{ total: number }>(`${API}/unread`, this.quiet).subscribe({
      next: ({ total }) => this.unreadState.set(total),
      error: () => undefined,
    });
  }

  rooms(): Observable<MonolithRoom[]> {
    return this.http
      .get<{ items: MonolithRoom[] }>(`${API}/rooms`, { ...this.quiet, params: { size: 100 } })
      .pipe(map(page => page.items));
  }

  /** Without `after`, the latest messages; with it, the ones that follow that number. */
  messages(roomId: string, after?: number): Observable<MonolithMessage[]> {
    return this.http.get<MonolithMessage[]>(`${API}/rooms/${roomId}/messages`, {
      ...this.quiet,
      params: after === undefined ? {} : { after },
    });
  }

  send(roomId: string, clientMessageId: string, body: string): Observable<MonolithMessage> {
    return this.http.post<MonolithMessage>(
      `${API}/rooms/${roomId}/messages`,
      { clientMessageId, body },
      this.quiet,
    );
  }

  markRead(roomId: string, seq: number): Observable<unknown> {
    return this.http
      .post(`${API}/rooms/${roomId}/read`, { seq }, this.quiet)
      .pipe(tap(() => this.refreshUnread()));
  }

  openDirect(peerId: string): Observable<MonolithRoom> {
    return this.http.post<MonolithRoom>(`${API}/directs`, { peerId }, this.quiet);
  }
}
