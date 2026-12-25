import { describe, expect, it } from 'vitest';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { getParticipantLastConnection, type CohortParticipant } from './cohort-participant.models';
import { CohortParticipantsService } from './cohort-participants.service';

const PANEL = '/api/v1/reporting/cohorts/c1/panel';

const enrolled = {
  id: 'e1',
  userId: 'a1',
  email: '',
  role: 'STUDENT',
  status: 'ACTIVE',
  enrolledDatetime: '2030-01-01T00:00:00Z',
} as CohortParticipant;

function setup() {
  TestBed.configureTestingModule({
    providers: [provideHttpClient(), provideHttpClientTesting()],
  });
  return {
    service: TestBed.inject(CohortParticipantsService),
    backend: TestBed.inject(HttpTestingController),
  };
}

describe('last activity in the monolith', () => {
  it('does not take the enrollment date for a connection', () => {
    expect(getParticipantLastConnection(enrolled, true)).toBeNull();
    expect(getParticipantLastConnection(enrolled)).toBe('2030-01-01T00:00:00Z');
  });

  it('reads it for the whole cohort at once, leaving out who never did anything', () => {
    const { service, backend } = setup();
    let activity: [string, string][] = [];
    service.getLastActivity('c1').subscribe(found => (activity = [...found]));

    backend.expectOne(PANEL).flush({
      students: [
        { accountId: 'a1', lastActivityAt: '2030-02-01T00:00:00Z' },
        { accountId: 'a2', lastActivityAt: null },
      ],
    });
    backend.verify();

    expect(activity).toEqual([['a1', '2030-02-01T00:00:00Z']]);
  });

  it('knows nothing when the panel is refused', () => {
    const { service, backend } = setup();
    let size: number | undefined;
    service.getLastActivity('c1').subscribe(found => (size = found.size));

    backend.expectOne(PANEL).flush('', { status: 403, statusText: 'Forbidden' });

    expect(size).toBe(0);
  });
});
