import {DecepticonMcpDriver} from '../src/decepticon/decepticonMcpDriver';
import type {DecepticonMcpClient} from '../src/decepticon/decepticonMcpClient';

function fakeClient(graphs: unknown, tools = ['decepticon_list_graphs']) {
  const client = {
    connect: jest.fn().mockResolvedValue({
      endpoint: 'https://decepticon.example/mcp',
      protocolVersion: '2025-03-26',
      tools: tools.map(name => ({name, inputSchema: {type: 'object'}})),
    }),
    callTool: jest.fn().mockResolvedValue({
      content: [{type: 'text', text: JSON.stringify(graphs)}],
    }),
    disconnect: jest.fn().mockResolvedValue(undefined),
  };
  return client as unknown as DecepticonMcpClient & typeof client;
}

describe('DecepticonMcpDriver', () => {
  test('exposes only role IDs confirmed by the live graph list', async () => {
    const client = fakeClient([
      {assistant_id: 'a1', graph_id: 'recon', name: 'Recon'},
      {assistant_id: 'a2', graph_id: 'unknown-agent', name: 'Unknown'},
      {assistant_id: 'blue_cell', graph_id: 'blue-observer', name: 'Blue'},
      {assistant_id: 'a3', graph_id: 'recon', name: 'Recon duplicate'},
    ]);
    const driver = new DecepticonMcpDriver(client);
    await expect(driver.connect()).resolves.toEqual({availableRoles: ['recon', 'blue_cell']});
    expect(client.callTool).toHaveBeenCalledWith('decepticon_list_graphs', {});
  });

  test('fails closed when the graph-list tool is not advertised', async () => {
    const client = fakeClient([], ['decepticon_transcript']);
    const driver = new DecepticonMcpDriver(client);
    await expect(driver.connect()).rejects.toThrow('does not expose decepticon_list_graphs');
    expect(client.disconnect).toHaveBeenCalledTimes(1);
  });

  test('rejects a graph list with no recognized role IDs', async () => {
    const client = fakeClient([{assistant_id: 'x', graph_id: 'not-a-role'}]);
    const driver = new DecepticonMcpDriver(client);
    await expect(driver.connect()).rejects.toThrow('no recognized agent graphs');
    expect(client.disconnect).toHaveBeenCalledTimes(1);
  });

  test('stops admitting calls and drains active calls before disconnecting', async () => {
    let finish!: (value: unknown) => void;
    const client = fakeClient([{assistant_id: 'a', graph_id: 'recon'}]);
    client.callTool.mockImplementationOnce(async () => ({
      content: [{type: 'text', text: JSON.stringify([{assistant_id: 'a', graph_id: 'recon'}])}],
    }));
    client.callTool.mockImplementationOnce(() => new Promise(resolve => { finish = resolve; }));
    const driver = new DecepticonMcpDriver(client);
    await driver.connect();
    const active = driver.callTool('decepticon_transcript', {thread_id: 'thread'});
    const stopping = driver.disconnect({drain: true});
    await Promise.resolve();
    await expect(driver.callTool('decepticon_transcript', {thread_id: 'thread'})).rejects.toThrow('not accepting');
    expect(client.disconnect).not.toHaveBeenCalled();
    finish({content: []});
    await active;
    await stopping;
    expect(client.disconnect).toHaveBeenCalledTimes(1);
  });
});
