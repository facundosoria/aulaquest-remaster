import { DatePipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  afterRenderEffect,
  inject,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { GenericTextarea } from '@2026-p4-fe/ui';

import { TPipe } from '../../../core/i18n';
import { pollWhileVisible } from '../../../core/monolith/polling';
import { refusalOf } from '../../../core/monolith/refusal';
import { TokenStoreService } from '../../../core/services/token-store.service';
import { ChatPanelComponent } from '../ui/chat-panel/chat-panel.component';
import {
  ChatMonolithService,
  MonolithMessage,
  MonolithRoom,
  ROOMS_POLL_MS,
  ROOM_POLL_MS,
  personName,
} from './chat-monolith.service';

/** Floating chat on the monolith: the rooms of the person and, inside one, its messages. */
@Component({
  selector: 'app-monolith-chat-panel',
  imports: [ChatPanelComponent, DatePipe, GenericTextarea, TPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-chat-panel
      [view]="room() ? 'conversation' : 'list'"
      [heading]="room()?.title ?? null"
      [showExpand]="false"
      (back)="leave()"
      (closed)="closed.emit()"
    >
      @if (error(); as message) {
        <p class="error" role="alert">{{ message }}</p>
      }
      @if (room(); as open) {
        <div class="conversation">
          <ul class="messages" #list>
            @for (message of messages(); track message.id) {
              <li [class.mine]="message.author.id === myId">
                <span class="meta">
                  @if (open.kind === 'COHORT' && message.author.id !== myId) {
                    <button
                      type="button"
                      class="author"
                      [title]="'chat.monolith.writeTo' | t: { name: name(message) }"
                      (click)="openDirect(message.author.id)"
                    >
                      {{ name(message) }}
                    </button>
                  } @else {
                    <strong>{{ name(message) }}</strong>
                  }
                  <time>{{ message.sentAt | date: 'dd/MM HH:mm' }}</time>
                </span>
                @if (message.body === null) {
                  <p class="hidden">{{ 'chat.monolith.hidden' | t }}</p>
                } @else {
                  <p>{{ message.body }}</p>
                }
              </li>
            } @empty {
              <li class="empty">{{ 'chat.monolith.noMessages' | t }}</li>
            }
          </ul>
          @if (open.canWrite) {
            <form (submit)="send($event)">
              <generic-textarea
                [label]="'chat.monolith.message' | t"
                [rows]="2"
                [maxLength]="2000"
                [value]="draft()"
                (valueChange)="draft.set($event)"
                (keydown.enter)="send($event)"
              />
              <button type="submit" class="tpi-btn tpi-btn-primary" [disabled]="sending()">
                {{ 'chat.monolith.send' | t }}
              </button>
            </form>
          } @else {
            <p class="empty">{{ 'chat.monolith.readOnly' | t }}</p>
          }
        </div>
      } @else {
        <ul class="rooms">
          @for (item of rooms(); track item.id) {
            <li>
              <button type="button" (click)="enter(item)">
                <span>{{ item.title }}</span>
                @if (item.unread > 0) {
                  <span class="unread">{{ item.unread }}</span>
                }
              </button>
            </li>
          } @empty {
            @if (loaded()) {
              <li class="empty">{{ 'chat.monolith.noRooms' | t }}</li>
            }
          }
        </ul>
      }
    </app-chat-panel>
  `,
  styles: `
    :host {
      display: block;
      height: 100%;
    }
    .conversation {
      display: flex;
      flex-direction: column;
      height: 100%;
      min-height: 0;
    }
    .messages {
      flex: 1;
      min-height: 0;
      overflow-y: auto;
    }
    ul {
      list-style: none;
      margin: 0;
      padding: 0 var(--space-2);
      display: flex;
      flex-direction: column;
      gap: var(--space-2);
    }
    .rooms button {
      display: flex;
      justify-content: space-between;
      width: 100%;
      padding: var(--space-3);
      border: var(--border-width) solid var(--border-subtle);
      border-radius: var(--radius-md, 8px);
      background: transparent;
      color: inherit;
      font: inherit;
      text-align: left;
      cursor: pointer;
    }
    .unread {
      font-weight: 700;
    }
    .meta {
      display: flex;
      gap: var(--space-2);
      font-size: 0.8em;
    }
    .author {
      padding: 0;
      border: 0;
      background: none;
      color: inherit;
      font: inherit;
      font-weight: 700;
      text-decoration: underline;
      cursor: pointer;
    }
    .messages p {
      margin: 0;
      white-space: pre-wrap;
      overflow-wrap: anywhere;
    }
    .mine {
      align-self: flex-end;
      text-align: right;
    }
    .hidden,
    .empty {
      opacity: 0.7;
    }
    form {
      display: flex;
      align-items: flex-end;
      gap: var(--space-2);
      padding: var(--space-2);
    }
    generic-textarea {
      flex: 1;
      min-width: 0;
    }
    .error {
      margin: var(--space-2);
      color: var(--status-danger, #c62828);
    }
  `,
})
export class MonolithChatPanelComponent {
  readonly closed = output<void>();

  private readonly chat = inject(ChatMonolithService);
  protected readonly myId = inject(TokenStoreService).userId();

  protected readonly rooms = signal<MonolithRoom[]>([]);
  protected readonly loaded = signal(false);
  protected readonly room = signal<MonolithRoom | null>(null);
  protected readonly messages = signal<MonolithMessage[]>([]);
  protected readonly error = signal<string | null>(null);
  protected readonly sending = signal(false);

  protected readonly draft = signal('');
  private readonly list = viewChild<ElementRef<HTMLElement>>('list');

  private stop: (() => void) | null = null;
  /** Same id while the same text is retried, so a retry does not send it twice. */
  private pending: { id: string; body: string } | null = null;

  constructor() {
    this.leave();
    // New messages are read from the bottom.
    afterRenderEffect(() => {
      this.messages();
      const list = this.list()?.nativeElement;
      if (list) list.scrollTop = list.scrollHeight;
    });
    inject(DestroyRef).onDestroy(() => this.stop?.());
  }

  protected name(message: MonolithMessage): string {
    return personName(message.author);
  }

  protected leave(): void {
    this.room.set(null);
    this.messages.set([]);
    this.error.set(null);
    this.poll(ROOMS_POLL_MS, () => this.loadRooms());
  }

  protected enter(room: MonolithRoom): void {
    this.messages.set([]);
    this.error.set(null);
    this.pending = null;
    this.draft.set('');
    this.room.set(room);
    this.poll(ROOM_POLL_MS, () => this.loadMessages());
  }

  protected openDirect(peerId: string): void {
    this.chat.openDirect(peerId).subscribe({
      next: room => this.enter(room),
      error: error => this.fail(error),
    });
  }

  protected send(event: Event): void {
    if ((event as KeyboardEvent).shiftKey) return;
    event.preventDefault();
    const room = this.room();
    const body = this.draft().trim();
    if (!room || !body || this.sending()) return;
    if (this.pending?.body !== body) this.pending = { id: crypto.randomUUID(), body };
    this.sending.set(true);
    this.chat.send(room.id, this.pending.id, body).subscribe({
      next: () => {
        this.sending.set(false);
        this.pending = null;
        this.error.set(null);
        this.draft.set('');
        this.loadMessages();
      },
      error: error => {
        this.sending.set(false);
        this.fail(error);
      },
    });
  }

  private poll(everyMs: number, load: () => void): void {
    this.stop?.();
    this.stop = pollWhileVisible(everyMs, load);
    load();
  }

  private loadRooms(): void {
    this.chat.rooms().subscribe({
      next: rooms => {
        this.rooms.set(rooms);
        this.loaded.set(true);
      },
      error: error => this.fail(error),
    });
  }

  private loadMessages(): void {
    const room = this.room();
    if (!room) return;
    const last = this.messages().at(-1)?.seq;
    this.chat.messages(room.id, last).subscribe({
      next: found => {
        // The person may have left the room, or another answer may have arrived first.
        if (this.room()?.id !== room.id) return;
        const known = this.messages().at(-1)?.seq ?? 0;
        const fresh = found.filter(message => message.seq > known);
        const newest = fresh.at(-1);
        if (!newest) return;
        this.messages.update(all => [...all, ...fresh]);
        this.chat.markRead(room.id, newest.seq).subscribe({ error: () => undefined });
      },
      error: error => this.fail(error),
    });
  }

  private fail(error: unknown): void {
    this.error.set(refusalOf(error));
  }
}
