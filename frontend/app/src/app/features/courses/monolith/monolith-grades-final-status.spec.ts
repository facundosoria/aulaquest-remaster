import { describe, expect, it } from 'vitest';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { provideSpanishI18n } from '../../../core/i18n/i18n-testing';
import { FinalStatusSectionComponent } from '../pages/final-status-section/final-status-section.component';
import { MonolithGradesPageComponent } from './monolith-grades-page.component';

describe('final status on the monolith gradesheet', () => {
  it('opens the panel when the address asks for it, and not otherwise', async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter(
          [{ path: 'courses/:cohortId/grades', component: MonolithGradesPageComponent }],
          withComponentInputBinding(),
        ),
        provideHttpClient(),
        provideHttpClientTesting(),
        provideSpanishI18n(),
      ],
    });
    const harness = await RouterTestingHarness.create();
    const panelOpen = async (url: string): Promise<boolean> => {
      await harness.navigateByUrl(url);
      harness.detectChanges();
      const section = harness.fixture.debugElement.query(By.directive(FinalStatusSectionComponent));
      return (section.componentInstance as FinalStatusSectionComponent).panelOpen();
    };

    expect(await panelOpen('/courses/c1/grades')).toBe(false);
    expect(await panelOpen('/courses/c1/grades?finalStatus=open')).toBe(true);
  });
});
