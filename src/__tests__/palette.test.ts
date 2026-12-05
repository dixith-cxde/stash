import { argbFromHex, Hct } from '@material/material-color-utilities';

import { type ColorRole, roleTones, SEED_COLORS, seedPalette, STASH_PALETTE, STASH_SEED } from '@/theme/palette';

const hct = (hex: string) => Hct.fromInt(argbFromHex(hex));
const hueGap = (a: number, b: number) => {
  const d = Math.abs(a - b) % 360;
  return d > 180 ? 360 - d : d;
};

/** The Settings swatches plus seeds as loud as a color picker can make them. */
const SEEDS = [...SEED_COLORS, '#FF0000', '#00FF00', '#0000FF', '#FF00FF', '#FFFF00', '#8000FF'];
const CASES = SEEDS.flatMap((seed) => [true, false].map((dark) => [seed, dark ? 'dark' : 'light', dark] as const));

const SURFACES: ColorRole[] = [
  'background', 'surface', 'surfaceDim', 'surfaceBright', 'surfaceContainerLowest', 'surfaceContainerLow',
  'surfaceContainer', 'surfaceContainerHigh', 'surfaceContainerHighest', 'inverseSurface',
];

describe('seedPalette (Settings → Color → Custom)', () => {
  test('the Stash seed gives exactly the default Stash palette', () => {
    expect(seedPalette(STASH_SEED, true)).toEqual(STASH_PALETTE.dark);
    expect(seedPalette(STASH_SEED, false)).toEqual(STASH_PALETTE.light);
    expect(seedPalette(STASH_SEED.toLowerCase(), true)).toEqual(STASH_PALETTE.dark);
  });

  test.each(CASES)('%s %s: surfaces stay near-neutral', (seed, _theme, dark) => {
    const p = seedPalette(seed, dark);
    expect(SURFACES.filter((role) => hct(p[role]).chroma > 10)).toEqual([]);
    expect(hct(p.surfaceVariant).chroma).toBeLessThanOrEqual(12);
    expect(hct(p.outlineVariant).chroma).toBeLessThanOrEqual(12);
    expect(hct(p.onSurface).chroma).toBeLessThanOrEqual(10);
  });

  test.each(CASES)('%s %s: primary carries the seed, secondary is muted, tertiary is its own hue', (seed, _theme, dark) => {
    const p = seedPalette(seed, dark);
    const s = hct(seed);
    const primary = hct(p.primary);
    const secondary = hct(p.secondary);
    const tertiary = hct(p.tertiary);
    // Primary keeps the seed's hue (a sky-blue seed must not turn violet).
    expect(hueGap(primary.hue, s.hue)).toBeLessThan(15);
    // Only primary is colorful; secondary is a quiet version of it.
    expect(secondary.chroma).toBeLessThan(primary.chroma);
    expect(secondary.chroma).toBeLessThanOrEqual(20);
    expect(hueGap(secondary.hue, primary.hue)).toBeLessThan(15);
    // Tertiary is a distinct accent, not another copy of the seed and not far off the wheel.
    expect(hueGap(tertiary.hue, primary.hue)).toBeGreaterThan(40);
    expect(hueGap(tertiary.hue, primary.hue)).toBeLessThan(80);
    expect(tertiary.chroma).toBeLessThan(primary.chroma + 1);
    // The three accent roles are different colors, and the tertiary container stands apart.
    // (Light primary/secondary containers can meet at tone 90 for reds: standard TonalSpot.)
    expect(new Set([p.primary, p.secondary, p.tertiary]).size).toBe(3);
    expect(p.tertiaryContainer).not.toBe(p.primaryContainer);
    expect(p.tertiaryContainer).not.toBe(p.secondaryContainer);
  });

  test.each(CASES)('%s %s: containers are tonal fills, not bright seed copies', (seed, _theme, dark) => {
    const p = seedPalette(seed, dark);
    for (const role of ['primaryContainer', 'secondaryContainer', 'tertiaryContainer'] as const) {
      const tone = hct(p[role]).tone;
      if (dark) expect(tone).toBeLessThan(45);
      else expect(tone).toBeGreaterThan(80);
    }
  });

  test('a sky-blue seed gets no pink or violet roles', () => {
    for (const dark of [true, false]) {
      const p = seedPalette(STASH_SEED, dark);
      for (const role of ['primary', 'secondary', 'secondaryContainer', 'surface', 'surfaceContainer'] as const) {
        expect(hueGap(hct(p[role]).hue, 232)).toBeLessThan(20);
      }
    }
  });
});

describe('roleTones (smart view pages)', () => {
  test('uses the theme role pair, so the page matches the theme', () => {
    const p = seedPalette('#B3261E', true);
    const t = roleTones(p, 'tertiary', true);
    expect(t.container).toBe(p.tertiaryContainer);
    expect(t.onContainer).toBe(p.onTertiaryContainer);
    expect(hueGap(hct(t.accent).hue, hct(p.tertiary).hue)).toBeLessThan(10);
    expect(t.accent).not.toBe(t.container);
  });
});
