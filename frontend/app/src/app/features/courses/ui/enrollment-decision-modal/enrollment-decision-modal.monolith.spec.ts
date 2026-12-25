import { describe, expect, it } from 'vitest';
import { TestBed } from '@angular/core/testing';

import { provideSpanishI18n } from '../../../../core/i18n/i18n-testing';
import { EnrollmentDecisionModalComponent } from './enrollment-decision-modal.component';

function textFor(monolith: boolean): string {
  TestBed.resetTestingModule();
  TestBed.configureTestingModule({ providers: [provideSpanishI18n()] });
  const fixture = TestBed.createComponent(EnrollmentDecisionModalComponent);
  Object.assign(fixture.componentInstance, { monolith });
  fixture.componentRef.setInput('mode', 'approve');
  fixture.componentRef.setInput('who', { fullName: 'Ana Paz', email: 'ana@demo.test' });
  fixture.detectChanges();
  return (fixture.nativeElement as HTMLElement).textContent ?? '';
}

describe('enrollment decision modal in the monolith', () => {
  it('says whose request is being answered', () => {
    expect(textFor(true)).toContain('Ana Paz · ana@demo.test');
  });

  it('stays as it was in the old mode', () => {
    expect(textFor(false)).not.toContain('Ana Paz');
  });
});

describe('rejection subtitle without its own text', () => {
  it('never shows a translation key', () => {
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({ providers: [provideSpanishI18n()] });
    const fixture = TestBed.createComponent(EnrollmentDecisionModalComponent);
    Object.assign(fixture.componentInstance, { monolith: true });
    fixture.componentRef.setInput('mode', 'reject');
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent).not.toContain('courses.');
  });
});

describe('rejection subtitle in the monolith', () => {
  it('warns that a rejection cannot be undone', () => {
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({ providers: [provideSpanishI18n()] });
    const fixture = TestBed.createComponent(EnrollmentDecisionModalComponent);
    Object.assign(fixture.componentInstance, { monolith: true });
    fixture.componentRef.setInput('mode', 'reject');
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent).toContain(
      'no podrá volver a inscribirse con el código',
    );
  });
});
