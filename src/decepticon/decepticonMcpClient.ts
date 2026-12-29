export type McpTool = Readonly<{
  name: string;
  description?: string;
  inputSchema: Readonly<Record<string, unknown>>;
}>;

type JsonRpcResponse = Readonly<{
  jsonrpc?: string;
  id?: number;
  result?: unknown;
  error?: {code?: number; message?: string; data?: unknown};
}>;

export type DecepticonMcpConnection = Readonly<{
  endpoint: string;
  protocolVersion: string;
  tools: readonly McpTool[];
}>;

const PROTOCOL_VERSION = '2025-03-26';
const CLIENT_NAME = 'HORUS';
const CLIENT_VERSION = '1.2.2';

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function normalizeEndpoint(value: string): string {
  let parsed: URL;
  try {
    parsed = new URL(value);
  } catch {
    throw new Error('Invalid Decepticon MCP endpoint URL');
  }
  const local = parsed.hostname === 'localhost' || parsed.hostname === '127.0.0.1' || parsed.hostname === '[::1]';
  if (parsed.protocol !== 'https:' && !(parsed.protocol === 'http:' && local)) {
    throw new Error('Decepticon MCP requires HTTPS unless the endpoint is local');
  }
  if (parsed.username !== '' || parsed.password !== '' || parsed.hash !== '') {
    throw new Error('MCP endpoint must not contain credentials or a fragment');
  }
  if (parsed.search !== '') throw new Error('MCP endpoint must not contain query parameters');
  const path = parsed.pathname.replace(/\\/+$/, '');
  parsed.pathname = path.endsWith('/mcp') ? path : `${path}/mcp`;
  return parsed.toString();
}

function parseSseData(body: string): unknown {
  const events = body.split(/\\r?\\n\\r?\\n/);
  let last: unknown;
  for (const event of events) {
    const data = event.split(/\\r?\\n/)
      .filter(line => line.startsWith('data:'))
      .map(line => line.slice(5).replace(/^ /, ''))
      .join('\\n');
    if (data === '' || data === '[DONE]') continue;
    try {
      last = JSON.parse(data) as unknown;
    } catch {
      throw new Error('Decepticon MCP returned malformed SSE data');
    }
  }
  if (last === undefined) throw new Error('Decepticon MCP returned no JSON-RPC response');
  return last;
}

function parseRpcResponse(value: unknown, expectedId: number): JsonRpcResponse {
  if (!isRecord(value) || value.jsonrpc !== '2.0' || value.id !== expectedId) {
    throw new Error('Invalid Decepticon MCP JSON-RPC response');
  }
  const response = value as JsonRpcResponse;
  if (response.error !== undefined) {
    throw new Error(response.error.message ?? 'Decepticon MCP request failed');
  }
  return response;
}

function parseTools(value: unknown): McpTool[] {
  if (!isRecord(value) || !Array.isArray(value.tools)) {
    throw new Error('Decepticon MCP returned an invalid tools/list response');
  }
  return value.tools.map((tool: unknown) => {
    if (!isRecord(tool) || typeof tool.name !== 'string' || !isRecord(tool.inputSchema)) {
      throw new Error('Decepticon MCP returned an invalid tool definition');
    }
    return {
      name: tool.name,
      description: typeof tool.description === 'string' ? tool.description : undefined,
      inputSchema: tool.inputSchema,
    };
  });
}

/**
 * Minimal MCP Streamable HTTP client for the Decepticon bridge.
 * Credentials are intentionally memory-only; callers must not persist tokens
 * in AsyncStorage, logs, URLs, or command-line arguments.
 */
export class DecepticonMcpClient {
  private endpoint: string;
  private token: string;
  private sessionId: string | undefined;
  private requestId = 0;
  private initialized = false;
  private protocolNegotiated = false;
  private closed = false;
  private tools: readonly McpTool[] = [];

  constructor(endpoint: string, token: string) {
    this.endpoint = normalizeEndpoint(endpoint);
    if (token.trim() === '') throw new Error('Decepticon MCP bearer token is required');
    this.token = token;
  }

  getConnection(): DecepticonMcpConnection {
    if (!this.initialized || this.closed) throw new Error('Decepticon MCP client is not connected');
    return {endpoint: this.endpoint, protocolVersion: PROTOCOL_VERSION, tools: this.tools};
  }

  async connect(): Promise<DecepticonMcpConnection> {
    if (this.closed) throw new Error('Decepticon MCP client is closed');
    if (this.initialized) return this.getConnection();
    try {
      const response = await this.rpc('initialize', {
        protocolVersion: PROTOCOL_VERSION,
        capabilities: {},
        clientInfo: {name: CLIENT_NAME, version: CLIENT_VERSION},
      });
      if (!isRecord(response.result)) throw new Error('Invalid MCP initialize result');
      const negotiated = response.result.protocolVersion;
      if (typeof negotiated !== 'string') throw new Error('MCP server did not negotiate a protocol version');
      if (negotiated !== PROTOCOL_VERSION) throw new Error(`Unsupported MCP protocol version: ${negotiated}`);
      this.protocolNegotiated = true;
      await this.notify('notifications/initialized');
      const discovered: McpTool[] = [];
      let cursor: string | undefined;
      const seenCursors = new Set<string>();
      for (let page = 0; page < 50; page += 1) {
        const params: Record<string, unknown> = cursor === undefined ? {} : {cursor};
        const listed = await this.rpc('tools/list', params);
        if (!isRecord(listed.result)) throw new Error('Invalid MCP tools/list result');
        discovered.push(...parseTools(listed.result));
        const nextCursor = listed.result.nextCursor;
        if (nextCursor === undefined) break;
        if (typeof nextCursor !== 'string' || nextCursor === '' || seenCursors.has(nextCursor)) {
          throw new Error('Decepticon MCP returned an invalid pagination cursor');
        }
        seenCursors.add(nextCursor);
        cursor = nextCursor;
        if (page === 49) throw new Error('Decepticon MCP tool list exceeded the pagination limit');
      }
      this.tools = discovered;
      this.initialized = true;
      return this.getConnection();
    } catch (error) {
      try {
        await this.disconnect();
      } catch {
        // Preserve the initialization error; disconnect already clears credentials.
      }
      throw error;
    }
  }

  async callTool(name: string, args: Readonly<Record<string, unknown>>): Promise<unknown> {
    if (!this.initialized || this.closed) throw new Error('Decepticon MCP client is not connected');
    if (!this.tools.some(tool => tool.name === name)) throw new Error(`Decepticon tool is not available: ${name}`);
    const response = await this.rpc('tools/call', {name, arguments: args});
    if (!isRecord(response.result)) throw new Error('Invalid MCP tool result');
    if (response.result.isError === true) {
      const content = Array.isArray(response.result.content) ? response.result.content : [];
      const message = content.map((item: unknown) => isRecord(item) && typeof item.text === 'string' ? item.text : '').filter(Boolean).join('\\n');
      throw new Error(message || `Decepticon tool failed: ${name}`);
    }
    return response.result;
  }

  async disconnect(): Promise<void> {
    if (this.closed) return;
    this.closed = true;
    this.initialized = false;
    this.tools = [];
    const sessionId = this.sessionId;
    this.sessionId = undefined;
    if (sessionId === undefined) {
      this.token = '';
      return;
    }
    try {
      await fetch(this.endpoint, {
        method: 'DELETE',
        headers: {
          Accept: 'application/json, text/event-stream',
          Authorization: `Bearer ${this.token}`,
          'MCP-Protocol-Version': PROTOCOL_VERSION,
          'Mcp-Session-Id': sessionId,
        },
      });
    } finally {
      this.token = '';
    }
  }

  private async rpc(method: string, params: Readonly<Record<string, unknown>>): Promise<JsonRpcResponse> {
    const id = ++this.requestId;
    const value = await this.post({jsonrpc: '2.0', id, method, params});
    return parseRpcResponse(value, id);
  }

  private async notify(method: string): Promise<void> {
    await this.post({jsonrpc: '2.0', method});
  }

  private async post(payload: Readonly<Record<string, unknown>>): Promise<unknown> {
    const headers: Record<string, string> = {
      Accept: 'application/json, text/event-stream',
      Authorization: `Bearer ${this.token}`,
      'Content-Type': 'application/json',
    };
    if (this.sessionId !== undefined) headers['Mcp-Session-Id'] = this.sessionId;
    if (this.protocolNegotiated) headers['MCP-Protocol-Version'] = PROTOCOL_VERSION;
    const response = await fetch(this.endpoint, {method: 'POST', headers, body: JSON.stringify(payload)});
    const nextSession = response.headers.get('Mcp-Session-Id');
    if (nextSession !== null) this.sessionId = nextSession;
    if (!response.ok) throw new Error(`Decepticon MCP HTTP ${response.status}`);
    const body = await response.text();
    if (body.trim() === '') {
      if (payload.method === 'notifications/initialized') return undefined;
      throw new Error('Decepticon MCP returned an empty response');
    }
    const contentType = response.headers.get('Content-Type') ?? '';
    const parsed: unknown = contentType.includes('text/event-stream')
      ? parseSseData(body)
      : (() => {
          try { return JSON.parse(body) as unknown; }
          catch { throw new Error('Decepticon MCP returned malformed JSON'); }
        })();
    return parsed;
  }
}
