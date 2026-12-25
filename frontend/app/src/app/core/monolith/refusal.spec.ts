import { HttpErrorResponse } from '@angular/common/http';
import { describe, expect, it } from 'vitest';

import { ApiError } from '../models/problem-details.model';
import { refusalOf } from './refusal';

describe('refusalOf', () => {
  it('reads the sentence of the error the session interceptor throws', () => {
    const error = new ApiError({ status: 409, detail: 'No te alcanza.' } as never, null);
    expect(refusalOf(error)).toBe('No te alcanza.');
  });

  it('prefers the sentences of the fields', () => {
    const error = new HttpErrorResponse({
      status: 400,
      error: {
        detail: 'Datos inválidos.',
        errors: [{ message: 'El precio va de 1 en adelante.' }],
      },
    });
    expect(refusalOf(error)).toBe('El precio va de 1 en adelante.');
  });
});
