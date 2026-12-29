import {DecepticonMcpClient} from '../src/decepticon/decepticonMcpClient';

function response(body: unknown, headers: Record<string, string> = {}, status = 200): Response {
  return {
    ok: status >= 200 && status < 300,
    status,
    headers: {get: (name: string) => headers[name] ?? headers[name.toLowerCase()] ?? null} as unknown as Headers,
    text: async () => body === undefined ? '' : typeof body === 'string' ? body : JSON.stringify(body),
  } as Response;
}

describe('DecepticonMcpClient', () => {
  afterEach(() => jest.restoreAllMocks());

  test('requires HTTPS for non-local endpoints and a bearer token', () => {
    expect(() => new DecepticonMcpClient('http://decepticon.example/mcp', 'token')).toThrow('requires HTTPS');
    expect(() => new DecepticonMcpClient('https://decepticon.example/mcp', ' ')).toThrow('bearer token');
    expect(() => new DecepticonMcpClient('http://127.0.0.1:8765', 'token')).not.toThrow();
  });

  test('initializes, negotiates protocol, discovers tools and calls a discovered tool', async () => {
    const fetchMock = jest.spyOn(global, 'fetch').mockImplementation(async (_input, init) => {
      const body = JSON.parse(String(init?.body)) as {method?: string; id?: number};
      if (body.method === 'initialize') {
        return response({jsonrpc: '2.0', id: body.id, result: {protocolVersion: '2025-03-26'}}, {'Mcp-Session-Id': 'session-1'});
      }
      if (body.method === 'tools/list') {
        return response({jsonrpc: '2.0', id: body.id, result: {tools: [{name: 'decepticon_list_graphs', inputSchema: {type: 'object'}}]}});
      }
      if (body.method === 'tools/call') {
        return response({jsonrpc: '2.0', id: body.id, result: {content: [{type: 'text', text: 'graphs'}]}});
      }
      return response(undefined, {}, 202);
    });
    const client = new DecepticonMcpClient('https://decepticon.example', 'secret');
    const connection = await client.connect();
    expect(connection.endpoint).toBe('https://decepticon.example/mcp');
    expect(connection.tools.map(tool => tool.name)).toEqual(['decepticon_list_graphs']);
    const result = await client.callTool('decepticon_list_graphs', {});
    expect(result).toEqual({content: [{type: 'text', text: 'graphs'}]});
    const toolCall = fetchMock.mock.calls[2];
    expect((toolCall[1]?.headers as Record<string, string>)['Mcp-Session-Id']).toBe('session-1');
    expect((toolCall[1]?.headers as Record<string, string>)['MCP-Protocol-Version']).toBe('2025-03-26');
    await client.disconnect();
  });

  test('refuses to call a tool that the server did not advertise', async () => {
    jest.spyOn(global, 'fetch').mockImplementation(async (_input, init) => {
      const body = JSON.parse(String(init?.body)) as {method?: string; id?: number};
      if (body.method === 'initialize') return response({jsonrpc: '2.0', id: body.id, result: {protocolVersion: '2025-03-26'}});
      if (body.method === 'tools/list') return response({jsonrpc: '2.0', id: body.id, result: {tools: []}});
      return response(undefined, {}, 202);
    });
    const client = new DecepticonMcpClient('https://decepticon.example/mcp', 'secret');
    await client.connect();
    await expect(client.callTool('decepticon_start_engagement', {})).rejects.toThrow('not available');
  });
});
