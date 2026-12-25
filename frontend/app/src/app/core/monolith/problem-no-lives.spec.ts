import { HttpErrorResponse } from '@angular/common/http';
import { describe, expect, it } from 'vitest';

import { toFrontProblem } from './problem';

describe('toFrontProblem without free lives', () => {
  it('is read by the screens as a lack of lives', () => {
    const error = new HttpErrorResponse({
      status: 409,
      error: { type: 'urn:aulaquest:problem:no-lives-left', status: 409 },
    });

    expect((toFrontProblem(error) as HttpErrorResponse).error).toEqual(
      expect.objectContaining({
        type: 'https://tpi.utn.frc/errors/accounting-reservation-rejected',
        reason: 'INSUFFICIENT_LIVES',
      }),
    );
  });
});
