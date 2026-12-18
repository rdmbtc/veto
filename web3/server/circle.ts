import { initiateDeveloperControlledWalletsClient } from '@circle-fin/developer-controlled-wallets';
import { initiateUserControlledWalletsClient } from '@circle-fin/user-controlled-wallets';

export const BLOCKCHAIN = 'ARC-TESTNET' as const;

const apiKey = process.env.CIRCLE_API_KEY ?? process.env.CIRCLE_DEVELOPER_CONTROLLED_API_KEY;
const entitySecret =
  process.env.CIRCLE_ENTITY_SECRET ?? process.env.ENTITY_SECRET ?? process.env.CIRCLE_SCP_ENTITY_SECRET;

export const hasApiKey = Boolean(apiKey);
export const hasEntitySecret = Boolean(entitySecret);

let cachedAppId: string | null = null;

/**
 * Resolves the authoritative Circle W3S App ID for the active `CIRCLE_API_KEY` via
 * `GET /v1/w3s/config/entity`, preventing stale `CIRCLE_APP_ID` env mismatches (error 155114).
 */
export async function resolveAppId(): Promise<string> {
  if (cachedAppId) return cachedAppId;
  if (apiKey) {
    try {
      const r = await fetch('https://api.circle.com/v1/w3s/config/entity', {
        headers: { authorization: `Bearer ${apiKey}`, accept: 'application/json' },
      });
      if (r.ok) {
        const body = (await r.json()) as { data?: { appId?: string } };
        if (body?.data?.appId) {
          cachedAppId = body.data.appId;
          return cachedAppId;
        }
      }
    } catch {
      // Fall back to configured env var below
    }
  }
  return process.env.CIRCLE_APP_ID ?? '';
}

export function requireApiKey(): string {
  if (!apiKey) throw new HttpError(503, 'CIRCLE_API_KEY is not set');
  return apiKey;
}

/** User-controlled wallets: the owner's phone wallet (PIN). Needs only the API key. */
export function ucw() {
  return initiateUserControlledWalletsClient({ apiKey: requireApiKey() });
}

/** Developer-controlled wallets: agent wallets + guardian. Needs the registered entity secret. */
export function dcw() {
  if (!entitySecret) {
    throw new HttpError(503, 'Entity secret is not registered yet. Agent wallets and the kill switch are unavailable.');
  }
  return initiateDeveloperControlledWalletsClient({ apiKey: requireApiKey(), entitySecret });
}

export class HttpError extends Error {
  constructor(
    public status: number,
    message: string,
    public code?: number,
  ) {
    super(message);
  }
}

/** Circle SDK v10 errors expose `code` directly on the error object; older axios errors nest it at `response.data.code`. */
export function circleCode(e: unknown): number | undefined {
  const obj = e as { code?: unknown; response?: { data?: { code?: unknown } } } | null | undefined;
  const direct = obj?.code;
  if (typeof direct === 'number') return direct;
  const nested = obj?.response?.data?.code;
  return typeof nested === 'number' ? nested : undefined;
}

/** Extracts an actionable Circle API error message when present on SDK / axios errors. */
export function circleMessage(e: unknown): string | undefined {
  const obj = e as { message?: unknown; response?: { data?: { message?: unknown } } } | null | undefined;
  const nested = obj?.response?.data?.message;
  if (typeof nested === 'string' && nested.trim()) return nested.trim();
  const direct = obj?.message;
  if (typeof direct === 'string' && direct.trim()) return direct.trim();
  return undefined;
}
