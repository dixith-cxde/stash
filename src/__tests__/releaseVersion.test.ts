// eslint-disable-next-line @typescript-eslint/no-require-imports
const { nextVersion, latestTag, versionCode } = require('../../scripts/release-version.js');

describe('latestTag', () => {
  it('picks the highest vX.Y.Z tag, numerically', () => {
    expect(latestTag(['v1.0.9', 'v1.0.10', 'v1.2.1', 'v1.10.0', 'v1.9.3'])).toBe('v1.10.0');
  });

  it('ignores tags that are not vX.Y.Z', () => {
    expect(latestTag(['nightly', 'v2', 'v1.2.3-beta', '1.5.0', 'v1.2.0'])).toBe('v1.2.0');
  });

  it('is null without release tags', () => {
    expect(latestTag([])).toBeNull();
  });
});

describe('nextVersion', () => {
  it('bumps the minor version after the newest tag', () => {
    expect(nextVersion({ latest: 'v1.3.0', appVersion: '1.3.0' })).toEqual({ version: '1.4.0', code: 1_004_000, skip: false });
  });

  it('drops the patch on a minor bump', () => {
    expect(nextVersion({ latest: 'v2.1.4', appVersion: '2.1.4' }).version).toBe('2.2.0');
  });

  it('[major] in a commit message bumps the major version', () => {
    expect(nextVersion({ latest: 'v1.5.0', appVersion: '1.5.0', messages: ['Redesign [major]'] }).version).toBe('2.0.0');
  });

  it('a manual run with bump=major bumps the major version', () => {
    expect(nextVersion({ latest: 'v1.5.0', appVersion: '1.5.0', bump: 'major' }).version).toBe('2.0.0');
  });

  it('uses app.json as is when it is ahead of the newest tag', () => {
    expect(nextVersion({ latest: 'v1.2.1', appVersion: '1.3.0' }).version).toBe('1.3.0');
    expect(nextVersion({ latest: 'v1.5.0', appVersion: '3.0.0' }).version).toBe('3.0.0');
  });

  it('ignores an app.json version behind the newest tag', () => {
    expect(nextVersion({ latest: 'v1.5.0', appVersion: '1.3.0' }).version).toBe('1.6.0');
  });

  it('first release uses app.json', () => {
    expect(nextVersion({ latest: null, appVersion: '1.0.0' }).version).toBe('1.0.0');
  });

  it('[skip release] skips', () => {
    expect(nextVersion({ latest: 'v1.3.0', appVersion: '1.3.0', messages: ['Docs', 'typo [skip release]'] }).skip).toBe(true);
  });
});

describe('versionCode', () => {
  it('grows with every version and beats the old hand-set codes', () => {
    const order = [
      [1, 3, 0],
      [1, 4, 0],
      [1, 999, 0],
      [2, 0, 0],
      [2, 0, 1],
    ];
    const codes: number[] = order.map(versionCode);
    expect([...codes].sort((a, b) => a - b)).toEqual(codes);
    expect(codes[0]).toBeGreaterThan(17);
  });
});
