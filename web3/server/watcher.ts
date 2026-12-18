import { createPublicClient, http, parseAbiItem, type Address } from 'viem';
import { getChain } from '../src/onchain-facts';
import { publish } from './feed';
import { notifyApproval } from './push';
import { db } from './store';

const CHAIN_ID = 5042002;
const COMPASS_CHAIN = 'Arc_Testnet';
const LOOKBACK_BLOCKS = 2_000n; // cold start: head minus a bounded lookback, never block 0
const BATCH = 1_000n;
const POLL_MS = 4_000;

const approvalRequested = parseAbiItem(
  'event ApprovalRequested(uint256 indexed id, address indexed agent, bytes32 indexed domainHash, uint256 amount, bytes32 ref)',
);
const paymentExecuted = parseAbiItem(
  'event PaymentExecuted(address indexed agent, bytes32 indexed domainHash, address indexed recipient, uint256 amount, bytes32 ref)',
);

/** Sandbox RPC proxy when present, else the public RPC from the generated facts module. */
export function resolveRpcUrl(): string {
  const direct = process.env[`RPC_URL_${COMPASS_CHAIN}`];
  if (direct) return direct;
  const proxied = (process.env.RPC_PROXY_CHAINS ?? '').split(',').includes(COMPASS_CHAIN);
  if (proxied && process.env.RPC_PROXY_BASE_URL) {
    return `${process.env.RPC_PROXY_BASE_URL}/api/rpc/${COMPASS_CHAIN}?_rpc_token=${process.env.RPC_PROXY_TOKEN}`;
  }
  const url = getChain(CHAIN_ID)?.rpcUrls[0] ?? undefined;
  if (!url) throw new Error('No RPC URL for Arc Testnet');
  return url;
}

function nameOf(agent: string): string {
  return db.agents.find((a) => a.address.toLowerCase() === agent.toLowerCase())?.name ?? agent.slice(0, 8);
}

function hostOf(hash: string): string {
  return db.domains[hash.toLowerCase()] ?? `${hash.slice(0, 10)}…`;
}

export interface WatcherStatus {
  running: boolean;
  head: string;
  cursor: string;
  behind: string;
}
export const status: WatcherStatus = { running: false, head: '0', cursor: '0', behind: '0' };

export function startWatcher(guard: Address): void {
  const publicUrl = getChain(CHAIN_ID)?.rpcUrls[0];
  let activeUrl = resolveRpcUrl();
  let client = createPublicClient({ transport: http(activeUrl) });
  let cursor: bigint | undefined;
  status.running = true;

  const tick = async () => {
    try {
      const head = await client.getBlockNumber();
      let from: bigint = cursor ?? (head > LOOKBACK_BLOCKS ? head - LOOKBACK_BLOCKS : 0n);
      while (from <= head) {
        const to: bigint = from + BATCH - 1n < head ? from + BATCH - 1n : head;
        const [asks, paid] = await Promise.all([
          client.getLogs({ address: guard, event: approvalRequested, fromBlock: from, toBlock: to }),
          client.getLogs({ address: guard, event: paymentExecuted, fromBlock: from, toBlock: to }),
        ]);
        for (const l of asks) {
          const { id, agent, domainHash, amount } = l.args;
          if (id === undefined || !agent || !domainHash || amount === undefined) continue;
          notifyApproval({ requestId: id.toString(), agent: nameOf(agent), host: hostOf(domainHash), amountMicro: amount.toString() });
        }
        for (const l of paid) {
          const { agent, domainHash, amount } = l.args;
          if (!agent || !domainHash || amount === undefined) continue;
          publish({
            id: `${l.transactionHash}-${l.logIndex}`,
            agent: nameOf(agent),
            host: hostOf(domainHash),
            label: hostOf(domainHash),
            amountMicro: Number(amount),
            ts: Date.now(),
            kind: 'x402',
            txHash: l.transactionHash ?? undefined,
          });
        }
        from = to + 1n;
      }
      cursor = from;
      status.head = head.toString();
      status.cursor = from.toString();
      status.behind = (head - from + 1n).toString();
    } catch (e) {
      const msg = e instanceof Error ? e.message : String(e);
      if (publicUrl && activeUrl !== publicUrl && (msg.includes('401') || msg.includes('403') || msg.includes('Unauthorized'))) {
        activeUrl = publicUrl;
        client = createPublicClient({ transport: http(activeUrl) });
        console.warn(`watcher: RPC proxy unauthorized, falling back to ${activeUrl}`);
        return;
      }
      console.error('watcher:', msg);
    }
  };

  void tick();
  setInterval(() => void tick(), POLL_MS);
}
