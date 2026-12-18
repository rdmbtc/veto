import { timingSafeEqual } from 'node:crypto';
import { createServer } from 'node:http';

const WMO_CODES = {
  0: 'Clear sky',
  1: 'Mainly clear',
  2: 'Partly cloudy',
  3: 'Overcast',
  45: 'Fog',
  48: 'Depositing rime fog',
  51: 'Light drizzle',
  53: 'Moderate drizzle',
  55: 'Dense drizzle',
  56: 'Light freezing drizzle',
  57: 'Dense freezing drizzle',
  61: 'Slight rain',
  63: 'Moderate rain',
  65: 'Heavy rain',
  66: 'Light freezing rain',
  67: 'Heavy freezing rain',
  71: 'Slight snowfall',
  73: 'Moderate snowfall',
  75: 'Heavy snowfall',
  77: 'Snow grains',
  80: 'Slight rain showers',
  81: 'Moderate rain showers',
  82: 'Violent rain showers',
  85: 'Slight snow showers',
  86: 'Heavy snow showers',
  95: 'Thunderstorm',
  96: 'Thunderstorm with slight hail',
  99: 'Thunderstorm with heavy hail',
};

const COINGECKO_IDS = {
  BTC: 'bitcoin',
  ETH: 'ethereum',
  SOL: 'solana',
  USDC: 'usd-coin',
  ARB: 'arbitrum',
  AVAX: 'avalanche-2',
  MATIC: 'matic-network',
  POL: 'matic-network',
  LINK: 'chainlink',
  SUI: 'sui',
  TON: 'the-open-network',
};

export function formatMicroUsdc(amountMicro) {
  const raw = String(amountMicro ?? '').trim();
  if (!/^\d+$/.test(raw)) return '0.00';
  const micro = BigInt(raw);
  const whole = micro / 1_000_000n;
  const frac = (micro % 1_000_000n).toString().padStart(6, '0');
  const trimmed = frac.replace(/0+$/, '');
  const displayFrac = trimmed.length <= 2 ? frac.slice(0, 2) : trimmed;
  return `${whole}.${displayFrac}`;
}

export function describeWmoCode(code) {
  return WMO_CODES[Number(code)] ?? `Weather code ${code}`;
}

export async function fetchLiveWeatherForecast(city, fetchImpl = fetch) {
  const cleanCity = String(city ?? '').trim() || 'Almaty';
  const lang = /[\u0400-\u04FF]/.test(cleanCity) ? 'ru' : 'en';
  const geoUrl = `https://geocoding-api.open-meteo.com/v1/search?name=${encodeURIComponent(cleanCity)}&count=1&language=${lang}&format=json`;
  const geoRes = await fetchImpl(geoUrl, { headers: { accept: 'application/json' } });
  if (!geoRes.ok) {
    throw new Error(`Weather geocoding failed (HTTP ${geoRes.status})`);
  }
  const geoJson = await geoRes.json();
  let place = geoJson?.results?.[0];
  if (!place && lang !== 'en') {
    const fallbackRes = await fetchImpl(
      `https://geocoding-api.open-meteo.com/v1/search?name=${encodeURIComponent(cleanCity)}&count=1&language=en&format=json`,
      { headers: { accept: 'application/json' } },
    );
    if (fallbackRes.ok) {
      const fbJson = await fallbackRes.json();
      place = fbJson?.results?.[0];
    }
  }
  if (!place) {
    throw new Error(`City "${cleanCity}" not found in weather geocoding service`);
  }

  const forecastUrl =
    `https://api.open-meteo.com/v1/forecast?latitude=${place.latitude}&longitude=${place.longitude}` +
    `&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m` +
    `&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,wind_speed_10m_max` +
    `&timezone=auto&forecast_days=3`;

  const wRes = await fetchImpl(forecastUrl, { headers: { accept: 'application/json' } });
  if (!wRes.ok) {
    throw new Error(`Weather forecast API failed (HTTP ${wRes.status})`);
  }
  const w = await wRes.json();
  const daily = w?.daily ?? {};
  const idx = Array.isArray(daily.time) && daily.time.length > 1 ? 1 : 0;

  return {
    provider: 'Open-Meteo Live Weather Oracle (x402-gated)',
    location: {
      name: place.name,
      region: place.admin1 ?? null,
      country: place.country ?? null,
      latitude: place.latitude,
      longitude: place.longitude,
      timezone: w.timezone ?? place.timezone ?? 'UTC',
    },
    current: w.current
      ? {
          time: w.current.time,
          temperatureC: w.current.temperature_2m,
          feelsLikeC: w.current.apparent_temperature,
          humidityPct: w.current.relative_humidity_2m,
          windKmh: w.current.wind_speed_10m,
          condition: describeWmoCode(w.current.weather_code),
        }
      : null,
    tomorrow: {
      date: daily.time?.[idx] ?? null,
      condition: describeWmoCode(daily.weather_code?.[idx]),
      tempMinC: daily.temperature_2m_min?.[idx] ?? null,
      tempMaxC: daily.temperature_2m_max?.[idx] ?? null,
      precipitationProbabilityPct: daily.precipitation_probability_max?.[idx] ?? null,
      maxWindKmh: daily.wind_speed_10m_max?.[idx] ?? null,
    },
    fetchedAt: new Date().toISOString(),
  };
}

export async function fetchLiveFinanceIntel(symbol, fetchImpl = fetch) {
  const ticker = String(symbol ?? 'BTC').trim().toUpperCase().replace(/[^A-Z0-9]/g, '') || 'BTC';
  const cgId = COINGECKO_IDS[ticker] ?? ticker.toLowerCase();

  let marketPrice = null;
  try {
    const cgUrl = `https://api.coingecko.com/api/v3/simple/price?ids=${encodeURIComponent(cgId)}&vs_currencies=usd&include_24hr_change=true&include_24hr_vol=true`;
    const r = await fetchImpl(cgUrl, { headers: { accept: 'application/json' } });
    if (r.ok) {
      const j = await r.json();
      const row = j?.[cgId];
      if (row && typeof row.usd === 'number') {
        marketPrice = {
          symbol: ticker,
          source: 'CoinGecko',
          priceUsd: row.usd,
          change24hPct: typeof row.usd_24h_change === 'number' ? Number(row.usd_24h_change.toFixed(2)) : null,
          volume24hUsd: typeof row.usd_24h_vol === 'number' ? Math.round(row.usd_24h_vol) : null,
        };
      }
    }
  } catch {
    // Fall back to Binance public spot ticker
  }

  if (!marketPrice && ticker !== 'USDC') {
    try {
      const bRes = await fetchImpl(`https://api.binance.com/api/v3/ticker/24hr?symbol=${encodeURIComponent(ticker)}USDT`);
      if (bRes.ok) {
        const b = await bRes.json();
        const price = Number(b?.lastPrice);
        if (Number.isFinite(price) && price > 0) {
          const chg = Number(b.priceChangePercent);
          const vol = Number(b.quoteVolume);
          marketPrice = {
            symbol: ticker,
            source: 'Binance Spot',
            priceUsd: price,
            change24hPct: Number.isFinite(chg) ? Number(chg.toFixed(2)) : null,
            volume24hUsd: Number.isFinite(vol) ? Math.round(vol) : null,
          };
        }
      }
    } catch {
      // Optional external ticker
    }
  }

  if (!marketPrice) {
    try {
      const cbRes = await fetchImpl(`https://api.coinbase.com/v2/prices/${encodeURIComponent(ticker)}-USD/spot`, {
        headers: { accept: 'application/json' },
      });
      if (cbRes.ok) {
        const cb = await cbRes.json();
        const price = Number(cb?.data?.amount);
        if (Number.isFinite(price) && price > 0) {
          marketPrice = {
            symbol: ticker,
            source: 'Coinbase Spot',
            priceUsd: price,
            change24hPct: null,
            volume24hUsd: null,
          };
        }
      }
    } catch {
      // Optional external ticker
    }
  }

  let pulsMarkets = null;
  try {
    const [statsRes, marketsRes] = await Promise.all([
      fetchImpl('https://puls-api.mercenta.xyz/api/stats', { headers: { accept: 'application/json' } }),
      fetchImpl('https://puls-api.mercenta.xyz/api/markets', { headers: { accept: 'application/json' } }),
    ]);
    const stats = statsRes.ok ? await statsRes.json() : null;
    const allMarkets = marketsRes.ok ? await marketsRes.json() : [];
    const topMarkets = Array.isArray(allMarkets)
      ? allMarkets
          .filter((m) => m && m.active && !m.closed)
          .slice(0, 5)
          .map((m) => ({
            question: m.question,
            yesPrice: m.yesPrice,
            noPrice: m.noPrice,
            pulsVolumeUsdc: m.pulsVolume ?? m.totalVolume ?? 0,
            arcChainId: m.arcChainId ?? 5042002,
          }))
      : [];
    pulsMarkets = {
      source: 'PulsMarket (pulsmarket.tech · Arc Testnet)',
      activeMarketsCount: stats?.marketsDeployed ?? topMarkets.length,
      onChainTrades: stats?.totalTradesOnChain ?? null,
      volumeUsdc: stats?.totalVolumeUsdc ?? null,
      topMarkets,
    };
  } catch {
    // Optional PulsMarket feed
  }

  return {
    provider: 'Arc x402 Financial & Prediction Market Intel',
    symbol: ticker,
    assetQuote: marketPrice,
    pulsMarketTelemetry: pulsMarkets,
    fetchedAt: new Date().toISOString(),
  };
}

function safeEqual(a, b) {
  const bufA = Buffer.from(String(a ?? ''), 'utf8');
  const bufB = Buffer.from(String(b ?? ''), 'utf8');
  if (bufA.length === 0 || bufA.length !== bufB.length) return false;
  return timingSafeEqual(bufA, bufB);
}

/**
 * Ephemeral strict HTTP 402 merchant server that enforces real x402 handshake +
 * verifies the owner's APPROVED receipt against the live Veto backend before serving data.
 */
export async function startLocalX402Gate({
  spec,
  payTo,
  verifyApproval,
  fetchPayload,
}) {
  const resourcePath = spec.resourcePath;
  const server = createServer(async (req, res) => {
    try {
      const reqUrl = new URL(req.url ?? '/', 'http://127.0.0.1');
      if (reqUrl.pathname !== resourcePath) {
        res.writeHead(404, { 'content-type': 'application/json' });
        res.end(JSON.stringify({ error: 'Not found' }));
        return;
      }

      const paymentHeader = String(req.headers['x-payment'] ?? '').trim();
      const approvalIdHeader = Number(req.headers['x-veto-approval-id'] ?? 0);

      if (paymentHeader && Number.isFinite(approvalIdHeader) && approvalIdHeader > 0) {
        const verified = await verifyApproval(approvalIdHeader);
        const verifiedResourceBase = verified?.resource ? String(verified.resource).split('?')[0] : '';
        const resourceMatches =
          !verifiedResourceBase ||
          verifiedResourceBase === resourcePath ||
          (spec.slug && verifiedResourceBase === spec.slug);
        const verifiedAmountStr = String(verified?.amountMicro ?? '').trim();
        const requiredAmountStr = String(spec.amountMicro ?? '0').trim();
        const amountSufficient =
          /^\d+$/.test(verifiedAmountStr) &&
          /^\d+$/.test(requiredAmountStr) &&
          BigInt(verifiedAmountStr) >= BigInt(requiredAmountStr);

        if (
          verified &&
          verified.status === 'APPROVED' &&
          verified.receiptToken &&
          safeEqual(verified.receiptToken, paymentHeader) &&
          resourceMatches &&
          amountSufficient
        ) {
          const data = await fetchPayload();
          const paymentResponse = {
            settled: true,
            network: 'arc-testnet',
            chainId: 5042002,
            approvalId: verified.id,
            amountMicro: verified.amountMicro,
            amountUsdc: formatMicroUsdc(verified.amountMicro),
            payTo: verified.payTo,
            txHash: verified.txHash ?? null,
            explorerUrl: verified.explorerUrl ?? (verified.txHash ? `https://explorer.testnet.arc.io/tx/${verified.txHash}` : null),
            biometricVerified: Boolean(verified.biometricVerified),
            settledAt: verified.resolvedAt ?? Date.now(),
          };
          res.writeHead(200, {
            'content-type': 'application/json',
            'x-payment-response': Buffer.from(JSON.stringify(paymentResponse)).toString('base64'),
          });
          res.end(
            JSON.stringify({
              ok: true,
              resource: resourcePath,
              title: spec.title,
              host: spec.host,
              x402Receipt: paymentResponse,
              data,
            }),
          );
          return;
        }
      }

      const paymentRequired = {
        x402Version: 1,
        error: 'Payment Required — approve via Veto biometric guardrail before retrying with X-PAYMENT',
        accepts: [
          {
            scheme: 'exact',
            network: 'arc-testnet',
            chainId: 5042002,
            asset: '0x3600000000000000000000000000000000000000',
            symbol: 'USDC',
            decimals: 6,
            maxAmountRequired: spec.amountMicro,
            amountUsdc: spec.amountUsdc,
            payTo,
            host: spec.host,
            resource: resourcePath,
            title: spec.title,
            description: spec.description,
            requiresBiometric: true,
          },
        ],
      };
      res.writeHead(402, {
        'content-type': 'application/json',
        'x-payment-required': Buffer.from(JSON.stringify(paymentRequired)).toString('base64'),
      });
      res.end(JSON.stringify(paymentRequired));
    } catch (err) {
      res.writeHead(500, { 'content-type': 'application/json' });
      res.end(JSON.stringify({ error: err instanceof Error ? err.message : String(err) }));
    }
  });

  await new Promise((resolve, reject) => {
    server.once('error', reject);
    server.listen(0, '127.0.0.1', resolve);
  });

  const addr = server.address();
  const baseUrl = `http://127.0.0.1:${addr.port}`;
  return {
    url: `${baseUrl}${resourcePath}`,
    close: () => new Promise((resolve) => server.close(() => resolve())),
  };
}
