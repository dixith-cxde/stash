#!/usr/bin/env node
/**
 * Picks the version for an automatic release (used by .github/workflows/release.yml).
 *
 * Git tags `vX.Y.Z` are the source of truth. Each release is the next minor version after
 * the newest tag (1.3.0 → 1.4.0 → 1.5.0). A major bump happens when:
 *   - a pushed commit message contains `[major]` (1.5.0 → 2.0.0), or
 *   - the workflow is started by hand with bump = major, or
 *   - app.json's version is already higher than the newest tag (`npm run version:bump -- major`
 *     or an exact `x.y.z`): that version is used as it is.
 * A commit message with `[skip release]` skips the release.
 *
 * versionCode = major·1,000,000 + minor·1,000 + patch, so it always grows with the version and
 * nothing has to be committed back to the repo.
 *
 * CLI (in CI): writes the version into app.json + package.json and prints
 * `version=…`, `code=…`, `tag=…`, `previous=…`, `skip=…` lines for $GITHUB_OUTPUT.
 * Env: COMMIT_MESSAGES (JSON array of strings or plain text), BUMP (minor | major).
 */
const { execSync } = require('node:child_process');
const { readFileSync, writeFileSync } = require('node:fs');
const path = require('node:path');

const SEMVER = /^v?(\d+)\.(\d+)\.(\d+)$/;

/** "v1.2.3" / "1.2.3" → [1, 2, 3], or null. */
function parse(v) {
  const m = SEMVER.exec(String(v ?? '').trim());
  return m ? [Number(m[1]), Number(m[2]), Number(m[3])] : null;
}

/** Negative / 0 / positive like a comparator. */
function compare(a, b) {
  for (let i = 0; i < 3; i++) if (a[i] !== b[i]) return a[i] - b[i];
  return 0;
}

/** The newest `vX.Y.Z` tag among `tags`, or null. */
function latestTag(tags) {
  let best = null;
  for (const t of tags) {
    const v = parse(t);
    if (v && /^v/.test(t.trim()) && (!best || compare(v, best.v) > 0)) best = { tag: t.trim(), v };
  }
  return best ? best.tag : null;
}

const versionCode = ([major, minor, patch]) => major * 1_000_000 + minor * 1_000 + patch;

/**
 * @param {{ latest: string | null, appVersion: string, messages?: string[], bump?: string }} input
 * @returns {{ version: string, code: number, skip: boolean }}
 */
function nextVersion({ latest, appVersion, messages = [], bump = 'minor' }) {
  const text = messages.join('\n');
  const skip = /\[skip release\]/i.test(text);
  const app = parse(appVersion);
  const last = parse(latest);
  let next;
  if (!last) next = app ?? [1, 0, 0];
  else if (app && compare(app, last) > 0) next = app;
  else if (bump === 'major' || /\[major\]/i.test(text)) next = [last[0] + 1, 0, 0];
  else next = [last[0], last[1] + 1, 0];
  return { version: next.join('.'), code: versionCode(next), skip };
}

function readMessages(raw) {
  if (!raw) return [];
  try {
    const parsed = JSON.parse(raw);
    if (Array.isArray(parsed)) return parsed.map((m) => (typeof m === 'string' ? m : (m?.message ?? ''))).filter(Boolean);
  } catch {
    // plain text
  }
  return [raw];
}

function main() {
  const root = path.join(__dirname, '..');
  const appPath = path.join(root, 'app.json');
  const pkgPath = path.join(root, 'package.json');
  const app = JSON.parse(readFileSync(appPath, 'utf8'));
  const pkg = JSON.parse(readFileSync(pkgPath, 'utf8'));
  const tags = execSync('git tag --list "v*"', { cwd: root, encoding: 'utf8' }).split('\n').filter(Boolean);
  const latest = latestTag(tags);
  const { version, code, skip } = nextVersion({
    latest,
    appVersion: app.expo.version,
    messages: readMessages(process.env.COMMIT_MESSAGES),
    bump: process.env.BUMP || 'minor',
  });
  if (!skip) {
    app.expo.version = version;
    app.expo.android.versionCode = code;
    pkg.version = version;
    writeFileSync(appPath, JSON.stringify(app, null, 2) + '\n');
    writeFileSync(pkgPath, JSON.stringify(pkg, null, 2) + '\n');
  }
  console.log(`version=${version}\ncode=${code}\ntag=v${version}\nprevious=${latest ?? ''}\nskip=${skip}`);
}

if (require.main === module) main();

module.exports = { nextVersion, latestTag, versionCode, parse };
