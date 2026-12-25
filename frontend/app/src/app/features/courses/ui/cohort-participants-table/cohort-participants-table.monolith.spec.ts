import { describe, expect, it } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { provideSpanishI18n } from '../../../../core/i18n/i18n-testing';
import { CohortParticipantsTableComponent } from './cohort-participants-table.component';

describe('cohort participants table in the monolith', () => {
  it('shows a rejected request as such, with nothing to do on it', () => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideSpanishI18n()] });
    const fixture = TestBed.createComponent(CohortParticipantsTableComponent);
    Object.assign(fixture.componentInstance, { monolith: true });
    fixture.componentRef.setInput('participants', [
      { id: 'e1', email: '', fullName: 'Ana Paz', role: 'STUDENT', status: 'REJECTED' },
    ]);
    fixture.componentRef.setInput('canEdit', true);
    fixture.detectChanges();

    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain('Rechazad');
    expect(element.querySelector('app-participant-row-actions')).toBeNull();
  });
});
