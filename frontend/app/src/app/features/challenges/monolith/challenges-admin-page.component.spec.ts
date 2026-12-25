import { TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { provideRouter } from '@angular/router';

import { describe, expect, it } from 'vitest';

import { provideSpanishI18n, spanishI18n } from '../../../core/i18n/i18n-testing';
import { ChallengesAdminPageComponent } from './challenges-admin-page.component';
import { MonolithChallengesApi, problemText } from './monolith-challenges.api';

describe('ChallengesAdminPageComponent points', () => {
  const page = () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideSpanishI18n(),
        { provide: MonolithChallengesApi, useValue: {} },
      ],
    });
    return TestBed.createComponent(ChallengesAdminPageComponent).componentInstance;
  };

  it('splits 100 among the chosen questions as they are checked and unchecked', () => {
    const component = page();

    component.toggle('a', true);
    expect(component.points()).toEqual({ a: '100' });

    component.toggle('b', true);
    component.toggle('c', true);
    expect(component.points()).toEqual({ a: '33.34', b: '33.33', c: '33.33' });
    expect(component.totalProblem()).toBe('');

    component.toggle('a', false);
    expect(component.points()).toEqual({ b: '50', c: '50' });
  });

  it('says it when what the teacher typed does not add up to 100', () => {
    const component = page();
    component.toggle('a', true);

    component.setPoints('a', '50');

    expect(component.totalProblem()).toBe('Los puntos tienen que sumar 100; ahora suman 50.');
  });

  it('explains why a challenge cannot be published yet', () => {
    const error = new HttpErrorResponse({
      status: 409,
      error: { reason: 'NO_COMPOSITION', detail: 'El contenido del desafío no está listo.' },
    });

    expect(problemText(error, spanishI18n())).toContain('todavía no tiene preguntas guardadas');
  });
});
