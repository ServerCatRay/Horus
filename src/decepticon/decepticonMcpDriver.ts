import type {DecepticonDriver, DecepticonRoleId} from './decepticonRuntime';
import {isDecepticonRoleId} from './decepticonRuntime';
import {DecepticonMcpClient} from './decepticonMcpClient';

type GraphRecord = Readonly<{
  assistant_id?: unknown;
  graph_id?: unknown;
  name?: unknown;
}>;

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function graphPayload(result: unknown): unknown {
  if (!isRecord(result)) throw new Error('Invalid Decepticon graph-list result');
  if (Array.isArray(result.structuredContent)) return result.structuredContent;
  if (isRecord(result.structuredContent) && Array.isArray(result.structuredContent.graphs)) {
    return result.structuredContent.graphs;
  }
  if (Array.isArray(result.content)) {
    const text = result.content
      .filter((item: unknown) => isRecord(item) && item.type === 'text' && typeof item.text === 'string')
      .map((item: unknown) => (item as {text: string}).text)
      .join('\\n');
    if (text !== '') {
      try {
        const parsed: unknown = JSON.parse(text);
        if (Array.isArray(parsed)) return parsed;
        if (isRecord(parsed) && Array.isArray(parsed.graphs)) return parsed.graphs;
      } catch {
        throw new Error('Decepticon returned malformed graph-list JSON');
      }
    }
  }
  throw new Error('Decepticon did not return a structured graph list');
}

function availableRolesFrom(result: unknown): DecepticonRoleId[] {
  const payload = graphPayload(result);
  if (!Array.isArray(payload)) throw new Error('Decepticon graph list is not an array');
  const roles = new Set<DecepticonRoleId>();
  for (const entry of payload as GraphRecord[]) {
    if (!isRecord(entry)) continue;
    const graphId = typeof entry.graph_id === 'string' ? entry.graph_id : '';
    const assistantId = typeof entry.assistant_id === 'string' ? entry.assistant_id : '';
    if (isDecepticonRoleId(graphId)) roles.add(graphId);
    else if (isDecepticonRoleId(assistantId)) roles.add(assistantId);
  }
  return [...roles];
}

/**
 * Bridges the generic lifecycle controller to the real Decepticon MCP server.
 * It exposes only graph IDs confirmed by decepticon_list_graphs; the static
 * role catalogue is never treated as proof that a role is deployed.
 */
export class DecepticonMcpDriver implements DecepticonDriver {
  private connected = false;
  private accepting = false;
  private activeCalls = 0;
  private drainWaiters: Array<() => void> = [];
  private availableRoles: readonly DecepticonRoleId[] = [];

  constructor(private readonly client: DecepticonMcpClient) {}

  async connect(): Promise<{availableRoles: readonly string[]}> {
    if (this.connected) return {availableRoles: this.availableRoles};
    const connection = await this.client.connect();
    if (!connection.tools.some(tool => tool.name === 'decepticon_list_graphs')) {
      await this.client.disconnect();
      throw new Error('Decepticon MCP does not expose decepticon_list_graphs');
    }
    try {
      const result = await this.client.callTool('decepticon_list_graphs', {});
      const roles = availableRolesFrom(result);
      if (roles.length === 0) throw new Error('Decepticon runtime exposes no recognized agent graphs');
      this.availableRoles = roles;
      this.connected = true;
      this.accepting = true;
      return {availableRoles: roles};
    } catch (error) {
      await this.client.disconnect();
      throw error;
    }
  }

  async callTool(name: string, args: Readonly<Record<string, unknown>>): Promise<unknown> {
    if (!this.connected || !this.accepting) throw new Error('Decepticon driver is not accepting tasks');
    this.activeCalls += 1;
    try {
      return await this.client.callTool(name, args);
    } finally {
      this.activeCalls -= 1;
      if (this.activeCalls === 0) {
        const waiters = this.drainWaiters;
        this.drainWaiters = [];
        waiters.forEach(resolve => resolve());
      }
    }
  }

  async disconnect(options: {drain: true}): Promise<void> {
    void options;
    this.accepting = false;
    if (this.activeCalls > 0) {
      await new Promise<void>(resolve => this.drainWaiters.push(resolve));
    }
    this.connected = false;
    this.availableRoles = [];
    await this.client.disconnect();
  }
}
