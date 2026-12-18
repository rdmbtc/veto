import { db } from './store';

export interface ApprovalPush {
  requestId: string;
  agent: string;
  host: string;
  amountMicro: string;
}

/**
 * Sends the "approval" data message that GuardMessagingService expects.
 * FCM needs a Firebase service account (FIREBASE_SERVICE_ACCOUNT_JSON, server-side only).
 * Until that is configured this logs the payload so the rest of the flow can be tested.
 */
export function notifyApproval(p: ApprovalPush): void {
  const tokens = Object.values(db.pushTokens).flat();
  console.log(`push[approval] ${p.agent} -> ${p.host} ${p.amountMicro} micro-USDC to ${tokens.length} device(s)`);
  if (!process.env.FIREBASE_SERVICE_ACCOUNT_JSON) return;
  // TODO: exchange the service account for an OAuth token and POST to
  // https://fcm.googleapis.com/v1/projects/<project>/messages:send with
  // { message: { token, data: { type: 'approval', ...p } } } for each token.
}
