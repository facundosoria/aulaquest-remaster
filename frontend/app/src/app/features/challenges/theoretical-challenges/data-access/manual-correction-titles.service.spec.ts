import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { describe, expect, it } from 'vitest';

import { HttpGenericService } from '../../../../core/http';
import { CohortContextFacade } from '../../../courses/data-access/cohort-context.facade';
import { ManualCorrectionService } from './manual-correction.service';

describe('ManualCorrectionService challenge titles', () => {
  it('keeps the titles it read once nothing is left to ask', () => {
    const titles = signal<unknown>({ content: [{ id: 'a', title: 'Parcial' }] });
    const read = (value: () => unknown) => ({
      value,
      hasValue: () => value() !== undefined,
      error: () => undefined,
      reload: () => undefined,
    });
    let reads = 0;
    TestBed.configureTestingModule({
      providers: [
        ManualCorrectionService,
        { provide: CohortContextFacade, useValue: { cohort: () => null } },
        {
          provide: HttpGenericService,
          // The third read of the service is the one of the titles.
          useValue: { resource: () => read(++reads === 3 ? titles : () => []) },
        },
      ],
    });
    const service = TestBed.inject(ManualCorrectionService);
    expect(service.challengesById().get('a')?.title).toBe('Parcial');

    titles.set(undefined);

    expect(service.challengesById().get('a')?.title).toBe('Parcial');
  });
});
