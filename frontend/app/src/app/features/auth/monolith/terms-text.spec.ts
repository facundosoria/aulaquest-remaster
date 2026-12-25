import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';

import { API } from '../../../core/config/api.config';
import { provideSpanishI18n } from '../../../core/i18n/i18n-testing';
import { MonolithTermsText } from './terms-text';

describe('MonolithTermsText', () => {
  let fixture: ComponentFixture<MonolithTermsText>;
  let http: HttpTestingController;
  let versions: (string | null)[];

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [MonolithTermsText],
      providers: [
        provideHttpClient(withInterceptors([])),
        provideHttpClientTesting(),
        provideSpanishI18n(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(MonolithTermsText);
    versions = [];
    fixture.componentInstance.versionResolved.subscribe(version => versions.push(version));
    fixture.detectChanges();
  });

  const host = () => fixture.nativeElement as HTMLElement;
  const request = () => http.expectOne(call => call.url === API.terms);

  async function settle(): Promise<void> {
    await new Promise(resolve => setTimeout(resolve));
    fixture.detectChanges();
  }

  it('shows the whole text and only then reports the version', async () => {
    const call = request();
    expect(versions.filter(Boolean)).toEqual([]);
    call.flush({ versionCode: '2', changeSummary: '', sections: { STUDENT: 'Texto de prueba' } });
    await settle();

    expect(host().querySelector('.terms-text')?.textContent).toContain('Texto de prueba');
    expect(versions.at(-1)).toBe('2');
  });

  it('reports no version and offers to retry when the text cannot be read', async () => {
    request().flush(null, { status: 500, statusText: 'Error' });
    await settle();

    expect(host().querySelector('.terms-text')).toBeNull();
    expect(host().querySelector('[role="alert"]')).not.toBeNull();
    expect(versions.filter(Boolean)).toEqual([]);

    host().querySelector('button')?.click();
    await settle();
    request().flush({ versionCode: '2', changeSummary: '', sections: { STUDENT: 'Otra vez' } });
    await settle();
    expect(versions.at(-1)).toBe('2');
  });
});
