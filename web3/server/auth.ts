import { createHmac, timingSafeEqual } from 'node:crypto';
import { HttpError } from './circle';
import { db } from './store';

const TTL_MS = 24 * 3_600_000;

function sign(payload: string): string {
  return createHmac('sha256', db.sessionSecret).update(payload).digest('base64url');
}

/**
 * Issues a session for an app install. This is demo-grade identity (a random device id).
 * Before real users, put Play Integrity or a real login in front of it.
 */
export function issueToken(deviceId: string): { token: string; userId: string } {
  if (!/^[A-Za-z0-9-]{8,64}$/.test(deviceId)) throw new HttpError(400, 'deviceId must be 8-64 chars [A-Za-z0-9-]');
  const userId = `arcguard-${deviceId}`;
  const payload = `${userId}.${Date.now() + TTL_MS}`;
  return { token: `${payload}.${sign(payload)}`, userId };
}

export function userFromRequest(req: Request): string {
  const token = req.headers.get('authorization')?.replace(/^Bearer /i, '') ?? '';
  const i = token.lastIndexOf('.');
  const payload = token.slice(0, i);
  const sig = token.slice(i + 1);
  const expected = sign(payload);
  const ok = i > 0 && sig.length === expected.length && timingSafeEqual(Buffer.from(sig), Buffer.from(expected));
  const [userId, exp] = payload.split('.');
  if (!ok || !userId || Number(exp) < Date.now()) throw new HttpError(401, 'Invalid or expired session');
  return userId;
}
