/** In-memory event bus behind GET /feed/recent and GET /feed/stream (SSE). */
import type { PendingApprovalRecord } from './store';

export interface FeedEvent {
  id: string;
  agent: string;
  host: string;
  label: string;
  amountMicro: number;
  ts: number;
  kind: 'x402' | 'settlement';
  txHash?: string;
}

export interface ApprovalStreamEvent {
  type: 'approval_requested' | 'approval_resolved';
  approval: PendingApprovalRecord;
}

const recent: FeedEvent[] = [];
const listeners = new Set<(e: FeedEvent) => void>();
const approvalListeners = new Set<(e: ApprovalStreamEvent) => void>();

export function publish(e: FeedEvent): void {
  recent.unshift(e);
  recent.length = Math.min(recent.length, 100);
  for (const l of listeners) l(e);
}

export function publishApproval(e: ApprovalStreamEvent): void {
  for (const l of approvalListeners) l(e);
}

export function recentEvents(): FeedEvent[] {
  return recent;
}

export function subscribe(fn: (e: FeedEvent) => void): () => void {
  listeners.add(fn);
  return () => listeners.delete(fn);
}

export function subscribeApprovals(fn: (e: ApprovalStreamEvent) => void): () => void {
  approvalListeners.add(fn);
  return () => approvalListeners.delete(fn);
}
