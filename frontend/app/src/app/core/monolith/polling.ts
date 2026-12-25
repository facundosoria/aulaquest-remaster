/**
 * Runs `tick` every `everyMs` while the tab is visible, and once when it comes back. The monolith
 * pushes nothing, so the bell and the open chat ask. Returns the stop.
 */
export function pollWhileVisible(everyMs: number, tick: () => void): () => void {
  const run = (): void => {
    if (document.visibilityState !== 'hidden') tick();
  };
  const timer = setInterval(run, everyMs);
  document.addEventListener('visibilitychange', run);
  return () => {
    clearInterval(timer);
    document.removeEventListener('visibilitychange', run);
  };
}
