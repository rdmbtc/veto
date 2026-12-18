/** Minimal typing for the Bun APIs the backend uses, so the app does not need global bun-types. */
interface BunPluginBuilder {
  onResolve(
    options: { filter: RegExp; namespace?: string },
    callback: (args: { path: string; importer: string; namespace: string }) => { path: string; namespace?: string } | null | undefined,
  ): void;
  onLoad(
    options: { filter: RegExp; namespace?: string },
    callback: (args: { path: string; namespace: string }) => { contents: string; loader?: 'js' | 'ts' | 'json' } | null | undefined,
  ): void;
}

interface BunPlugin {
  name: string;
  setup(build: BunPluginBuilder): void | Promise<void>;
}

declare const Bun: {
  serve(options: {
    port: number;
    hostname?: string;
    idleTimeout?: number;
    fetch(req: Request): Response | Promise<Response>;
  }): unknown;
  build(options: {
    entrypoints: string[];
    target?: 'browser' | 'bun' | 'node';
    format?: 'esm' | 'cjs' | 'iife';
    minify?: boolean;
    plugins?: BunPlugin[];
  }): Promise<{
    success: boolean;
    outputs: Array<{ text(): Promise<string> }>;
    logs: Array<{ message: string }>;
  }>;
};
