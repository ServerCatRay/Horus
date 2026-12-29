export const DECEPTICON_ROLES = [
  'decepticon', 'exploit', 'exploiter', 'patcher', 'contract_auditor',
  'analyst', 'vulnresearch', 'detector', 'verifier', 'finding_reporter',
  'blue_cell', 'autobot', 'postexploit', 'ad_operator', 'cloud_hunter',
  'reverser', 'phisher', 'mobile_operator', 'iot_operator', 'ics_operator',
  'forensicator', 'supply_chain_operator', 'soundwave', 'autohunt', 'recon',
  'scanner', 'wireless_operator', 'osint_operator',
] as const;

export type DecepticonRoleId = (typeof DECEPTICON_ROLES)[number];
export type DecepticonRolePurpose = 'execution' | 'planning' | 'observation';
export type DecepticonState =
  | 'OFF'
  | 'STARTING'
  | 'READY'
  | 'STOPPING'
  | 'ERROR'
  | 'DISCONNECTED';

export type DecepticonSnapshot = Readonly<{
  state: DecepticonState;
  availableRoles: readonly DecepticonRoleId[];
  message?: string;
}>;

export interface DecepticonDriver {
  /** Connect to an already deployed, authenticated Decepticon MCP endpoint. */
  connect(): Promise<{availableRoles: readonly string[]}>;
  /** Stop accepting work, drain active tasks, then disconnect. */
  disconnect(options: {drain: true}): Promise<void>;
}

const ROLE_SET: ReadonlySet<string> = new Set(DECEPTICON_ROLES);

export function isDecepticonRoleId(value: string): value is DecepticonRoleId {
  return ROLE_SET.has(value);
}

export function decepticonRolePurpose(role: DecepticonRoleId): DecepticonRolePurpose {
  if (role === 'soundwave') return 'planning';
  if (role === 'blue_cell') return 'observation';
  return 'execution';
}

/**
 * Lifecycle controller. It never launches containers or installs dependencies:
 * the driver must connect to a separately provisioned Decepticon runtime.
 * The initial state is OFF and no network call is made by construction.
 */
export class DecepticonRuntimeController {
  private snapshot: DecepticonSnapshot = {state: 'OFF', availableRoles: []};
  private transition: Promise<DecepticonSnapshot> | null = null;
  private listeners = new Set<(snapshot: DecepticonSnapshot) => void>();
  private connectionGeneration = 0;

  constructor(private readonly driver: DecepticonDriver) {}

  getSnapshot(): DecepticonSnapshot {
    return this.snapshot;
  }

  subscribe(listener: (snapshot: DecepticonSnapshot) => void): () => void {
    this.listeners.add(listener);
    try {
      listener(this.snapshot);
    } catch {
      // A UI observer must not break runtime state transitions.
    }
    return () => this.listeners.delete(listener);
  }

  async enable(): Promise<DecepticonSnapshot> {
    if (this.transition) return this.transition;
    if (this.snapshot.state === 'READY') return this.snapshot;
    const generation = this.connectionGeneration;
    this.transition = Promise.resolve().then(async () => {
      try {
        const result = await this.driver.connect();
        if (generation !== this.connectionGeneration) {
          await this.driver.disconnect({drain: true});
          return this.snapshot;
        }
        const availableRoles = [...new Set(result.availableRoles.filter(isDecepticonRoleId))];
        if (availableRoles.length === 0) {
          await this.driver.disconnect({drain: true});
          throw new Error('Decepticon runtime reported no known roles');
        }
        this.publish({state: 'READY', availableRoles});
      } catch (error) {
        if (generation !== this.connectionGeneration) return this.snapshot;
        this.publish({
          state: 'ERROR',
          availableRoles: [],
          message: error instanceof Error ? error.message : 'Connection failed',
        });
      }
      return this.snapshot;
    });
    this.publish({state: 'STARTING', availableRoles: []});
    try {
      return await this.transition;
    } finally {
      this.transition = null;
    }
  }

  async disable(): Promise<DecepticonSnapshot> {
    if (this.transition) await this.transition;
    if (this.snapshot.state === 'OFF') return this.snapshot;
    if (this.snapshot.state === 'DISCONNECTED') {
      this.publish({state: 'OFF', availableRoles: []});
      return this.snapshot;
    }
    const generation = this.connectionGeneration;
    this.publish({state: 'STOPPING', availableRoles: []});
    this.transition = (async () => {
      try {
        await this.driver.disconnect({drain: true});
        if (generation === this.connectionGeneration) {
          this.publish({state: 'OFF', availableRoles: []});
        }
      } catch (error) {
        if (generation === this.connectionGeneration) {
          this.publish({
            state: 'ERROR',
            availableRoles: [],
            message: error instanceof Error ? error.message : 'Shutdown failed',
          });
        }
      }
      return this.snapshot;
    })();
    try {
      return await this.transition;
    } finally {
      this.transition = null;
    }
  }

  markDisconnected(message = 'Decepticon runtime disconnected'): void {
    if (this.snapshot.state === 'OFF') return;
    this.connectionGeneration += 1;
    this.publish({state: 'DISCONNECTED', availableRoles: [], message});
  }

  private publish(snapshot: DecepticonSnapshot): void {
    this.snapshot = snapshot;
    for (const listener of this.listeners) {
      try {
        listener(snapshot);
      } catch {
        // A UI observer must not break runtime state transitions.
      }
    }
  }
}
