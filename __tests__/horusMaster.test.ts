import {authorizeHorusMaster, requestsHorusMaster} from '../src/security/horusMaster';

describe('HORUS-MASTER owner gate', () => {
  const ownerRequest = {
    input: 'HORUS-MASTER',
    authenticatedUserId: 'owner-1',
    ownerUserId: 'owner-1',
    ownerReauthenticated: true,
  } as const;

  it('recognizes an explicit command mention only', () => {
    expect(requestsHorusMaster('Please activate HORUS-MASTER now')).toBe(true);
    expect(requestsHorusMaster('HORUS-MASTERED')).toBe(false);
    expect(requestsHorusMaster('ordinary admin mode')).toBe(false);
  });

  it('does not grant access without authentication', () => {
    expect(authorizeHorusMaster({...ownerRequest, authenticatedUserId: null})).toEqual({
      allowed: false,
      reason: 'not-authenticated',
    });
  });

  it('does not grant access to a non-owner', () => {
    expect(authorizeHorusMaster({...ownerRequest, authenticatedUserId: 'user-2'})).toEqual({
      allowed: false,
      reason: 'not-owner',
    });
  });

  it('requires owner reauthentication', () => {
    expect(authorizeHorusMaster({...ownerRequest, ownerReauthenticated: false})).toEqual({
      allowed: false,
      reason: 'reauthentication-required',
    });
  });

  it('grants only a session-scoped owner admin decision', () => {
    expect(authorizeHorusMaster(ownerRequest)).toEqual({
      allowed: true,
      scope: 'owner-admin',
      expiresOnSessionEnd: true,
    });
  });
});
