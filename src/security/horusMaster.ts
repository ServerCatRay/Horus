/**
 * HORUS-MASTER: owner-authorized administrative mode.
 *
 * The phrase is a command trigger, NOT an authentication secret.
 * Callers must verify the authenticated HORUS owner before granting access.
 * Grants are ephemeral and must be cleared on logout/session teardown.
 */

export const HORUS_MASTER_TRIGGER = 'HORUS-MASTER';

export type HorusMasterRequest = Readonly<{
  input: string;
  authenticatedUserId: string | null;
  ownerUserId: string;
  ownerReauthenticated: boolean;
}>;

export type HorusMasterDecision =
  | Readonly<{allowed: true; scope: 'owner-admin'; expiresOnSessionEnd: true}>
  | Readonly<{allowed: false; reason: 'not-requested' | 'not-authenticated' | 'not-owner' | 'reauthentication-required'}>;

const TRIGGER_PATTERN = /(?:^|[^A-Z0-9_-])HORUS-MASTER(?:$|[^A-Z0-9_-])/i;

/** Detects an explicit mention in a user command or message. */
export function requestsHorusMaster(input: string): boolean {
  return TRIGGER_PATTERN.test(input);
}

/**
 * Evaluates the owner gate. A trigger mention alone never grants privileges.
 * The caller must supply identity from HORUS's trusted auth/session layer,
 * not from user-editable profile text or a command argument.
 */
export function authorizeHorusMaster(request: HorusMasterRequest): HorusMasterDecision {
  if (!requestsHorusMaster(request.input)) return {allowed: false, reason: 'not-requested'};
  if (!request.authenticatedUserId) return {allowed: false, reason: 'not-authenticated'};
  if (request.authenticatedUserId !== request.ownerUserId) return {allowed: false, reason: 'not-owner'};
  if (!request.ownerReauthenticated) return {allowed: false, reason: 'reauthentication-required'};
  return {allowed: true, scope: 'owner-admin', expiresOnSessionEnd: true};
}
