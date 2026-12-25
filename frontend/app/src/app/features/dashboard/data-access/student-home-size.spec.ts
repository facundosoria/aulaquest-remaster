import { describe, expect, it } from 'vitest';

import { RECENT_COURSES_SIZE, studentHomeSize } from './dashboard.service';

describe('studentHomeSize', () => {
  it('keeps the carousel size of the old mode and asks for every course in monolith mode', () => {
    expect(studentHomeSize(false)).toBe(RECENT_COURSES_SIZE);
    expect(studentHomeSize(true)).toBe(100);
  });
});
