import { randomBytes } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

/** Tiny JSON-file store. Swap for Postgres before real users. server/data is gitignored. */
export interface AgentRecord {
  walletId: string;
  address: string;
  name: string;
  ownerUserId: string;
}

export type ApprovalStatus = 'PENDING' | 'APPROVED' | 'VETOED' | 'EXPIRED';

export interface PendingApprovalRecord {
  id: number;
  source: 'x402' | 'onchain';
  agentName: string;
  agentAddress: string;
  host: string;
  resource: string;
  description: string;
  amountMicro: string;
  payTo: string;
  requiresBiometric: boolean;
  reason: string;
  status: ApprovalStatus;
  createdAt: number;
  expiresAt: number;
  txHash?: string;
  explorerUrl?: string;
  receiptToken?: string;
  biometricVerified?: boolean;
  resolvedAt?: number;
}

interface Db {
  sessionSecret: string;
  agentApiKey: string;
  nextApprovalId: number;
  walletSetId?: string;
  guardian?: { walletId: string; address: string };
  agents: AgentRecord[];
  pendingApprovals: PendingApprovalRecord[];
  pushTokens: Record<string, string[]>;
  /** keccak256(host) -> host, so onchain events can show a readable domain. */
  domains: Record<string, string>;
}

const DIR = process.env.VETO_DATA_DIR?.trim() || fileURLToPath(new URL('./data/', import.meta.url));
const FILE = join(DIR, 'db.json');

function load(): Db {
  if (existsSync(FILE)) {
    const parsed = JSON.parse(readFileSync(FILE, 'utf8')) as Partial<Db>;
    return {
      sessionSecret: parsed.sessionSecret ?? randomBytes(32).toString('hex'),
      agentApiKey: parsed.agentApiKey ?? `veto_agent_${randomBytes(18).toString('hex')}`,
      nextApprovalId: typeof parsed.nextApprovalId === 'number' && parsed.nextApprovalId >= 2001 ? parsed.nextApprovalId : 2001,
      walletSetId: parsed.walletSetId,
      guardian: parsed.guardian,
      agents: Array.isArray(parsed.agents) ? parsed.agents : [],
      pendingApprovals: Array.isArray(parsed.pendingApprovals) ? parsed.pendingApprovals : [],
      pushTokens: parsed.pushTokens ?? {},
      domains: parsed.domains ?? {},
    };
  }
  return {
    sessionSecret: randomBytes(32).toString('hex'),
    agentApiKey: `veto_agent_${randomBytes(18).toString('hex')}`,
    nextApprovalId: 2001,
    agents: [],
    pendingApprovals: [],
    pushTokens: {},
    domains: {},
  };
}

export const db: Db = load();

export function save(): void {
  mkdirSync(DIR, { recursive: true });
  writeFileSync(FILE, JSON.stringify(db, null, 2), { mode: 0o600 });
}

save();
