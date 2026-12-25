import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';

import { ChatMonolithService } from './chat-monolith.service';

describe('ChatMonolithService', () => {
  let chat: ChatMonolithService;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    chat = TestBed.inject(ChatMonolithService);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('counts the unread messages for the badge', () => {
    chat.start();
    backend.expectOne('/api/v1/chat/unread').flush({ total: 3, rooms: [] });
    expect(chat.unread()).toBe(3);
    chat.stop();
  });

  it('asks only for what follows the last message of an open room', () => {
    chat.messages('r1', 7).subscribe();
    const call = backend.expectOne(r => r.url === '/api/v1/chat/rooms/r1/messages');
    expect(call.request.params.get('after')).toBe('7');
    call.flush([]);
  });

  it('sends with its own id so a retry does not repeat the message', () => {
    chat.send('r1', 'c1', 'hola').subscribe();
    const call = backend.expectOne('/api/v1/chat/rooms/r1/messages');
    expect(call.request.body).toEqual({ clientMessageId: 'c1', body: 'hola' });
    call.flush({});
  });
});
