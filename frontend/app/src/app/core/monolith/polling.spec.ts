import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { pollWhileVisible } from './polling';

describe('pollWhileVisible', () => {
  let visibility: DocumentVisibilityState;

  beforeEach(() => {
    vi.useFakeTimers();
    visibility = 'visible';
    vi.spyOn(document, 'visibilityState', 'get').mockImplementation(() => visibility);
  });

  afterEach(() => {
    vi.restoreAllMocks();
    vi.useRealTimers();
  });

  it('ticks while visible, stays quiet hidden and stops', () => {
    const tick = vi.fn();
    const stop = pollWhileVisible(30_000, tick);

    vi.advanceTimersByTime(60_000);
    expect(tick).toHaveBeenCalledTimes(2);

    visibility = 'hidden';
    vi.advanceTimersByTime(90_000);
    expect(tick).toHaveBeenCalledTimes(2);

    visibility = 'visible';
    document.dispatchEvent(new Event('visibilitychange'));
    expect(tick).toHaveBeenCalledTimes(3);

    stop();
    vi.advanceTimersByTime(60_000);
    expect(tick).toHaveBeenCalledTimes(3);
  });
});
