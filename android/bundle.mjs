// Bundles the server and copies the built dashboard into the Android assets.
import { build } from 'esbuild';
import fs from 'node:fs';

const out = 'android/app/src/main/assets/app';
await build({
  entryPoints: ['server/src/index.ts'],
  bundle: true,
  platform: 'node',
  format: 'esm',
  target: 'node22',
  outfile: `${out}/server.mjs`,
  // Native modules: Android uses node:sqlite; image conversion (sharp) is unavailable.
  external: ['better-sqlite3', 'sharp'],
  banner: {
    js: "import { createRequire as __createRequire } from 'node:module'; const require = __createRequire(import.meta.url);",
  },
});
fs.cpSync('client/dist', `${out}/client`, { recursive: true });
