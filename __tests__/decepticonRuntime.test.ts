import {
  DECEPTICON_ROLES,
  DecepticonRuntimeController,
  decepticonRolePurpose,
  isDecepticonRoleId,
  type DecepticonDriver,
} from '../src/decepticon/decepticonRuntime';

function driver(overrides: Partial<DecepticonDriver> = {}): DecepticonDriver {
  return {
    connect: jest.fn().mockResolvedValue({availableRoles: [...DECEPTICON_ROLES]}),
    disconnect: jest.fn().mockResolvedValue(undefined),
    ...overrides,
  };
}

describe('Decepticon role catalogue', () => {
  test('contains the 28 exact runtime identifiers without duplicates', () => {
    expect(DECEPTICON_ROLES).toHaveLength(28);
    expect(new Set(DECEPTICON_ROLES).size).toBe(28);
    expect(isDecepticonRoleId('blue_cell')).toBe(true);
    expect(isDecepticonRoleId('finding_verifier')).toBe(false);
  });

  test('classifies planning and observation roles; execution is the safe default', () => {
    expect(decepticonRolePurpose('soundwave')).toBe('planning');
    expect(decepticonRolePurpose('blue_cell')).toBe('observation');
    expect(decepticonRolePurpose('recon')).toBe('execution');
  });
});

describe('DecepticonRuntimeController', () => {
  test('starts OFF and does not connect until explicitly enabled', () => {
    const d = driver();
    const runtime = new DecepticonRuntimeController(d);
    expect(runtime.getSnapshot()).toEqual({state: 'OFF', availableRoles: []});
    expect(d.connect).not.toHaveBeenCalled();
  });

  test('enables and exposes only known runtime roles', async () => {
    const d = driver({
      connect: jest.fn().mockResolvedValue({
        availableRoles: ['recon', 'blue_cell', 'made_up_role', 'recon'],
      }),
    });
    const runtime = new DecepticonRuntimeController(d);
    await expect(runtime.enable()).resolves.toEqual({
      state: 'READY',
      availableRoles: ['recon', 'blue_cell'],
    });
  });

  test('does not report READY when the runtime has no recognized roles', async () => {
    const runtime = new DecepticonRuntimeController(driver({
      connect: jest.fn().mockResolvedValue({availableRoles: ['unknown']}),
    }));
    expect((await runtime.enable()).state).toBe('ERROR');
  });

  test('concurrent enable calls share one connection attempt', async () => {
    let finish!: (value: {availableRoles: readonly string[]}) => void;
    const connect = jest.fn(() => new Promise<{availableRoles: readonly string[]}>(resolve => {
      finish = resolve;
    }));
    const runtime = new DecepticonRuntimeController(driver({connect}));
    const first = runtime.enable();
    const second = runtime.enable();
    await Promise.resolve();
    expect(connect).toHaveBeenCalledTimes(1);
    finish({availableRoles: ['recon']});
    await Promise.all([first, second]);
    expect(runtime.getSnapshot().state).toBe('READY');
  });

  test('disables with graceful task draining', async () => {
    const d = driver();
    const runtime = new DecepticonRuntimeController(d);
    await runtime.enable();
    await runtime.disable();
    expect(d.disconnect).toHaveBeenCalledWith({drain: true});
    expect(runtime.getSnapshot()).toEqual({state: 'OFF', availableRoles: []});
  });

  test('reports connection and shutdown failures as ERROR', async () => {
    const failedConnect = new DecepticonRuntimeController(driver({
      connect: jest.fn().mockRejectedValue(new Error('auth rejected')),
    }));
    expect((await failedConnect.enable()).state).toBe('ERROR');
    expect(failedConnect.getSnapshot().message).toBe('auth rejected');

    const failedStop = new DecepticonRuntimeController(driver({
      disconnect: jest.fn().mockRejectedValue(new Error('drain timeout')),
    }));
    await failedStop.enable();
    expect((await failedStop.disable()).state).toBe('ERROR');
  });

  test('does not overwrite a disconnect event with a stale connection result', async () => {
    let finish!: (value: {availableRoles: readonly string[]}) => void;
    const connect = jest.fn(() => new Promise<{availableRoles: readonly string[]}>(resolve => {
      finish = resolve;
    }));
    const driverDisconnect = jest.fn().mockResolvedValue(undefined);
    const runtime = new DecepticonRuntimeController(driver({connect, disconnect: driverDisconnect}));
    const pending = runtime.enable();
    await Promise.resolve();
    runtime.markDisconnected('network lost during connect');
    finish({availableRoles: ['recon']});
    await pending;
    expect(runtime.getSnapshot()).toEqual({
      state: 'DISCONNECTED',
      availableRoles: [],
      message: 'network lost during connect',
    });
    expect(driverDisconnect).toHaveBeenCalledWith({drain: true});
  });

  test('marks an active runtime disconnected and clears role availability', async () => {
    const runtime = new DecepticonRuntimeController(driver());
    await runtime.enable();
    runtime.markDisconnected();
    expect(runtime.getSnapshot()).toEqual({
      state: 'DISCONNECTED',
      availableRoles: [],
      message: 'Decepticon runtime disconnected',
    });
  });

  test('closes a connected session when no known roles are reported', async () => {
    const d = driver({
      connect: jest.fn().mockResolvedValue({availableRoles: ['unknown']}),
    });
    const runtime = new DecepticonRuntimeController(d);
    expect((await runtime.enable()).state).toBe('ERROR');
    expect(d.disconnect).toHaveBeenCalledWith({drain: true});
  });

  test('does not overwrite a disconnect event while draining on shutdown', async () => {
    let finish!: () => void;
    const disconnect = jest.fn(() => new Promise<void>(resolve => {
      finish = resolve;
    }));
    const runtime = new DecepticonRuntimeController(driver({disconnect}));
    await runtime.enable();
    const stopping = runtime.disable();
    await Promise.resolve();
    runtime.markDisconnected('connection lost while stopping');
    finish();
    await stopping;
    expect(runtime.getSnapshot()).toEqual({
      state: 'DISCONNECTED',
      availableRoles: [],
      message: 'connection lost while stopping',
    });
  });
});
