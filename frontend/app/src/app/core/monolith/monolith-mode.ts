/**
 * `false`: the app talks to the old microservices. The `monolith` build configuration replaces
 * this file with `monolith-mode.on.ts`, which turns the adapters on (see `monolith.interceptor.ts`).
 */
export const MONOLITH = false as boolean;
