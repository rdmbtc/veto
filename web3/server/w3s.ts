import { existsSync, mkdirSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

let cachedBundle: string | null = null;
let pendingBundle: Promise<string> | null = null;

/**
 * Bundles `@circle-fin/w3s-pw-web-sdk` into a single browser script exposing `window.CircleW3SSdk`
 * so the Android WebView can execute live Circle User-Controlled Wallet challenges (PIN setup,
 * wallet creation, and contract execution signing) without needing private GitHub Package tokens.
 */
export async function getW3sBrowserSdkBundle(): Promise<string> {
  if (cachedBundle !== null) return cachedBundle;
  if (pendingBundle !== null) return pendingBundle;

  pendingBundle = (async () => {
    const entryDir = join(tmpdir(), 'veto-w3s-entry');
    mkdirSync(entryDir, { recursive: true });
    const entryPath = join(entryDir, 'w3s-browser-entry.ts');
    const sdkEntry = fileURLToPath(
      new URL('../node_modules/@circle-fin/w3s-pw-web-sdk/dist/src/index.js', import.meta.url),
    );
    if (!existsSync(sdkEntry)) {
      throw new Error('Circle W3S Web SDK is not installed in web3/node_modules');
    }
    const normalizedPath = sdkEntry.replace(/\\/g, '/');
    writeFileSync(
      entryPath,
      `import { W3SSdk } from ${JSON.stringify(normalizedPath)};\n(window as unknown as { CircleW3SSdk: typeof W3SSdk }).CircleW3SSdk = W3SSdk;\n`,
      'utf8',
    );

    const built = await Bun.build({
      entrypoints: [entryPath],
      target: 'browser',
      format: 'iife',
      minify: true,
      plugins: [
        {
          name: 'w3s-browser-shims',
          setup(build) {
            // @circle-fin/w3s-pw-web-sdk imports Node-only jsonwebtoken and firebase/* solely for optional
            // Apple/Google social login. Shim them cleanly for browser/WebView so W3SSdk.execute() runs
            // with zero Node global (process/Buffer) ReferenceErrors and a tiny ~12 KB bundle.
            build.onResolve({ filter: /^(jsonwebtoken|firebase\/app|firebase\/auth)$/ }, (args) => ({
              path: args.path,
              namespace: 'w3s-shim',
            }));
            build.onLoad({ filter: /.*/, namespace: 'w3s-shim' }, (args) => {
              if (args.path === 'jsonwebtoken') {
                return {
                  loader: 'js',
                  contents: `
                    export function decode(token) {
                      try {
                        const parts = String(token || '').split('.');
                        if (parts.length < 2) return null;
                        const b64 = parts[1].replace(/-/g, '+').replace(/_/g, '/');
                        return JSON.parse(atob(b64));
                      } catch { return null; }
                    }
                    export default { decode };
                  `,
                };
              }
              if (args.path === 'firebase/app') {
                return {
                  loader: 'js',
                  contents: `
                    export class FirebaseError extends Error {}
                    export function getApps() { return []; }
                    export function initializeApp() { return {}; }
                  `,
                };
              }
              return {
                loader: 'js',
                contents: `
                  export class OAuthProvider { static credentialFromResult() { return null; } }
                  export function getAuth() { return {}; }
                  export function signInWithPopup() { return Promise.reject(new Error('Social login disabled')); }
                  export function getRedirectResult() { return Promise.resolve(null); }
                `,
              };
            });
          },
        },
      ],
    });

    const output = built.outputs[0];
    if (!built.success || !output) {
      const msg = built.logs.map((l: { message: string }) => l.message).join('; ') || 'Bundle failed';
      throw new Error(`Failed to bundle Circle W3S Web SDK: ${msg}`);
    }

    const bundleText = await output.text();
    cachedBundle = bundleText;
    return bundleText;
  })().finally(() => {
    pendingBundle = null;
  });

  return pendingBundle;
}

export function renderW3sChallengeHtml(): string {
  return `<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no" />
  <title>Veto · Circle W3S Signing</title>
  <style>
    :root {
      color-scheme: light;
    }
    * { box-sizing: border-box; }
    html, body {
      margin: 0;
      padding: 0;
      width: 100%;
      height: 100%;
      background: #F1F0ED;
      color: #171719;
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
      overflow: hidden;
    }
    iframe, #sdkIframe {
      border: 0 !important;
      margin: 0 !important;
      padding: 0 !important;
      width: 100% !important;
      height: 100% !important;
      display: block;
      background: #F1F0ED;
    }
    .shell {
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      height: 100%;
      padding: 24px;
      text-align: center;
    }
    .spinner {
      width: 34px;
      height: 34px;
      border: 3px solid #E1E0DD;
      border-top-color: #FD581A;
      border-radius: 50%;
      animation: spin 0.8s linear infinite;
      margin-bottom: 14px;
    }
    @keyframes spin { to { transform: rotate(360deg); } }
    .title {
      font-size: 16px;
      font-weight: 600;
      letter-spacing: -0.2px;
      margin-bottom: 6px;
    }
    .sub {
      font-size: 12.5px;
      color: #636260;
      max-width: 280px;
      line-height: 1.45;
    }
    .err {
      margin-top: 12px;
      font-size: 12px;
      color: #D84A4A;
      max-width: 300px;
    }
  </style>
  <script src="/w3s/sdk.js"></script>
</head>
<body>
  <div class="shell" id="statusShell">
    <div class="spinner"></div>
    <div class="title" id="statusTitle">Connecting to Circle MPC…</div>
    <div class="sub" id="statusSub">Preparing encrypted owner wallet challenge on Arc Testnet.</div>
    <div class="err" id="statusErr"></div>
  </div>
  <script>
    (function () {
      var settled = false;

      function bridge() {
        return window.VetoCircleBridge || null;
      }

      function reportCancel() {
        if (settled) return;
        settled = true;
        var b = bridge();
        if (b && typeof b.onCancel === 'function') b.onCancel();
      }

      function reportError(code, message) {
        if (settled) return;
        settled = true;
        var el = document.getElementById('statusErr');
        if (el) el.textContent = message || 'Circle challenge failed';
        var b = bridge();
        if (b && typeof b.onError === 'function') {
          b.onError(String(code == null ? -1 : code), String(message || 'Circle challenge failed'));
        }
      }

      // Circle W3S Web SDK handles iframe onClose by removing the iframe WITHOUT invoking onCompleted.
      // Observe trusted pw-auth.circle.com postMessages directly so closing the modal never hangs on the spinner.
      window.addEventListener('message', function (event) {
        if (event.origin !== 'https://pw-auth.circle.com' || !event.data) return;
        if (event.data.showUi) {
          var shell = document.getElementById('statusShell');
          if (shell) shell.style.display = 'none';
          var b = bridge();
          if (b && typeof b.onUiShown === 'function') b.onUiShown();
        } else if (event.data.onClose) {
          setTimeout(function () {
            if (!settled) reportCancel();
          }, 120);
        }
      }, false);

      window.startCircleChallenge = function (rawJson) {
        try {
          settled = false;
          var cfg = typeof rawJson === 'string' ? JSON.parse(rawJson) : rawJson;
          if (!window.CircleW3SSdk) {
            reportError(-1, 'Circle W3S SDK failed to load');
            return;
          }
          if (!cfg || !cfg.appId || !cfg.userToken || !cfg.encryptionKey || !cfg.challengeId) {
            reportError(2, 'Missing Circle challenge parameters');
            return;
          }

          var sdk = new window.CircleW3SSdk({
            appSettings: { appId: cfg.appId },
            authentication: {
              userToken: cfg.userToken,
              encryptionKey: cfg.encryptionKey
            }
          });

          if (typeof sdk.setOnForgotPin === 'function') {
            sdk.setOnForgotPin(function () {
              reportError('FORGOT_PIN', 'Use Circle PIN recovery to reset your owner PIN');
            }, true);
          }

          sdk.setThemeColor({
            bg: '#F1F0ED',
            backdrop: '#171719',
            backdropOpacity: 0.45,
            divider: '#E9E8E5',
            textMain: '#171719',
            textMain2: '#636260',
            textAuxiliary: '#8B8A87',
            textInteractive: '#FD581A',
            mainBtnBg: '#171719',
            mainBtnBgOnHover: '#2B2B2E',
            mainBtnText: '#FFFFFF',
            secondBtnBorder: '#E1E0DD',
            secondBtnText: '#171719',
            pinDotBase: '#FFFFFF',
            pinDotBaseBorder: '#D0CFCB',
            pinDotActivated: '#FD581A',
            enteredPinText: '#171719',
            inputText: '#171719',
            inputBg: '#FFFFFF',
            inputBorderFocused: '#FD581A',
            plainBtnText: '#171719',
            textSummary: '#171719',
            textSummaryHighlight: '#FD581A',
            titleGradients: ['#FD581A', '#FF6D33'],
            success: '#3E9C5C',
            error: '#D84A4A'
          });

          var titleEl = document.getElementById('statusTitle');
          if (titleEl) titleEl.textContent = 'Opening Circle PIN…';

          sdk.execute(cfg.challengeId, function (error, result) {
            var b = bridge();
            if (error) {
              if (error.code === 155701) {
                reportCancel();
                return;
              }
              reportError(error.code, error.message || 'Circle signing failed');
              return;
            }
            if (settled) return;
            settled = true;
            var payload = JSON.stringify({
              type: (result && result.type) || 'UNKNOWN',
              status: (result && result.status) || 'COMPLETE',
              txHash: (result && result.data && result.data.txHash) || '',
              signature: (result && result.data && result.data.signature) || ''
            });
            if (b && typeof b.onComplete === 'function') {
              b.onComplete(payload);
            }
          });
        } catch (err) {
          reportError(-1, err && err.message ? err.message : String(err));
        }
      };

      var b = bridge();
      if (b && typeof b.onReady === 'function') {
        b.onReady();
      }
    })();
  </script>
</body>
</html>`;
}
