import { useMemo } from 'react';
import { ScrollView, StyleSheet, View } from 'react-native';
import { GestureDetector } from 'react-native-gesture-handler';
import Animated, { useAnimatedStyle } from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { useTransitionClose } from '@/motion/transition/TransitionScreen';
import { MotionSpec } from '@/motion/tokens';
import { usePressMorph } from '@/motion/usePressMorph';
import { type Corners4, cornerStyle, useSelection } from '@/motion/useSelection';
import { useAppTheme } from '@/theme/AppTheme';
import type { IconName } from '@/theme/icons';
import { seedPalette, SEED_COLORS } from '@/theme/palette';
import { Layout } from '@/theme/tokens';
import { BackPill } from '@/ui/BackPill';
import { Ico } from '@/ui/Ico';
import { PressableSurface } from '@/ui/PressableSurface';
import { Text } from '@/ui/Text';

export const plural = (n: number, one: string, many = `${one}s`) => `${n.toLocaleString()} ${n === 1 ? one : many}`;

/** Connected list corners: 24 at the group's ends, 6 where rows meet. */
const OUTER = 24;
const INNER = 6;
const rowCorners = (index: number, count: number): Corners4 => {
  const t = index === 0 ? OUTER : INNER;
  const b = index === count - 1 ? OUTER : INNER;
  return [t, t, b, b];
};

/** Scrolling page shell shared by the Settings index and its sub-pages: back pill, large title, optional intro. */
export function SettingsPage({ title, back, intro, children }: { title: string; back: string; intro?: string; children: React.ReactNode }) {
  const close = useTransitionClose();
  const insets = useSafeAreaInsets();
  return (
    <ScrollView contentContainerStyle={{ paddingTop: insets.top + 12, paddingBottom: insets.bottom + 48 }} showsVerticalScrollIndicator={false}>
      <View style={styles.bar}>
        <BackPill label={back} onPress={close} />
      </View>
      <Text variant="displaySmallEmphasized" accessibilityRole="header" style={styles.title}>
        {title}
      </Text>
      {!!intro && (
        <Text variant="bodyLarge" color="onSurfaceVariant" style={styles.intro}>
          {intro}
        </Text>
      )}
      {children}
    </ScrollView>
  );
}

/** A labelled group of connected rows. `hint` is a line of explanation under the group. */
export function Section({ title, hint, children }: { title: string; hint?: string; children: React.ReactNode }) {
  return (
    <View style={styles.section}>
      <Text variant="titleSmallEmphasized" color="primary" accessibilityRole="header" style={styles.overline}>
        {title}
      </Text>
      <View style={styles.group}>{children}</View>
      {!!hint && (
        <Text variant="bodySmall" color="onSurfaceVariant" style={styles.hint}>
          {hint}
        </Text>
      )}
    </View>
  );
}

type RowProps = {
  icon: IconName;
  title: string;
  supporting?: string;
  index: number;
  count: number;
  trailing?: React.ReactNode;
  /** Content under the title row (button groups, swatches). */
  children?: React.ReactNode;
  onPress?: () => void;
  role?: 'button' | 'switch';
  checked?: boolean;
  /** Larger primary-tinted icon tile, for the category rows on the Settings index. */
  prominent?: boolean;
};

/** A connected-group list row: tonal icon tile, title + supporting text, trailing control. */
export function Row({ icon, title, supporting, index, count, trailing, children, onPress, role = 'button', checked, prominent }: RowProps) {
  const { colors } = useAppTheme();
  const corners = rowCorners(index, count);
  const content = (
    <>
      <View style={styles.rowTop}>
        <View
          style={[
            prominent ? styles.tileLarge : styles.tile,
            { backgroundColor: prominent ? colors.primaryContainer : colors.secondaryContainer },
          ]}
        >
          <Ico name={icon} size={prominent ? 24 : 22} color={prominent ? colors.onPrimaryContainer : colors.onSecondaryContainer} />
        </View>
        <View style={styles.rowText}>
          <Text variant="titleMediumEmphasized">{title}</Text>
          {!!supporting && (
            <Text variant="bodyMedium" color="onSurfaceVariant">
              {supporting}
            </Text>
          )}
        </View>
        {trailing}
      </View>
      {children}
    </>
  );

  if (!onPress) {
    return (
      <View
        accessible={!children}
        style={[
          styles.row,
          {
            backgroundColor: colors.surfaceContainer,
            borderTopLeftRadius: corners[0],
            borderTopRightRadius: corners[1],
            borderBottomRightRadius: corners[2],
            borderBottomLeftRadius: corners[3],
          },
        ]}
      >
        {content}
      </View>
    );
  }
  return (
    <PressRow corners={corners} onPress={onPress} label={title} role={role} checked={checked}>
      {content}
    </PressRow>
  );
}

/** Trailing chevron for rows that open something. */
export function Chevron({ external }: { external?: boolean }) {
  const { colors } = useAppTheme();
  return <Ico name={external ? 'openInNew' : 'chevronRight'} color={colors.onSurfaceVariant} />;
}

function PressRow({
  corners,
  onPress,
  label,
  role,
  checked,
  children,
}: {
  corners: Corners4;
  onPress: () => void;
  label: string;
  role: 'button' | 'switch';
  checked?: boolean;
  children: React.ReactNode;
}) {
  const { colors } = useAppTheme();
  const { gesture, progress } = usePressMorph({ kind: 'card', corner: 0, pressedScale: 0.98, onPress });
  const morph = useAnimatedStyle(() => {
    const p = progress.get();
    return { ...cornerStyle(corners, MotionSpec.cardPressCorner, p), transform: [{ scale: 1 + (0.98 - 1) * p }] };
  });
  return (
    <GestureDetector gesture={gesture}>
      <Animated.View
        accessible
        accessibilityRole={role}
        accessibilityLabel={label}
        accessibilityState={role === 'switch' ? { checked } : undefined}
        accessibilityActions={[{ name: 'activate' }]}
        onAccessibilityAction={(e) => e.nativeEvent.actionName === 'activate' && onPress()}
        style={[styles.row, { backgroundColor: colors.surfaceContainer }, morph]}
      >
        {children}
      </Animated.View>
    </GestureDetector>
  );
}

/** Seed swatches, each previewing the primary it produces in the current theme. */
export function Swatches({ value, onChange }: { value: string; onChange: (seed: string) => void }) {
  const { dark } = useAppTheme();
  const tones = useMemo(() => SEED_COLORS.map((seed) => ({ seed, ...pick(seedPalette(seed, dark)) })), [dark]);
  return (
    <View style={styles.swatches} accessibilityRole="radiogroup" accessibilityLabel="Seed color">
      {tones.map((t, i) => (
        <Swatch
          key={t.seed}
          label={`Seed color ${i + 1}`}
          color={t.primary}
          mark={t.onPrimary}
          selected={t.seed.toLowerCase() === value.toLowerCase()}
          onPress={() => onChange(t.seed)}
        />
      ))}
    </View>
  );
}

const pick = (p: ReturnType<typeof seedPalette>) => ({ primary: p.primary, onPrimary: p.onPrimary });

const SWATCH = 36;

function Swatch({ label, color, mark, selected, onPress }: { label: string; color: string; mark: string; selected: boolean; onPress: () => void }) {
  const sel = useSelection(selected);
  // Selected swatch morphs from a circle to a rounded square and shows a check.
  const shape = useAnimatedStyle(() => ({ borderRadius: SWATCH / 2 - 6 * sel.shape.get() }));
  const check = useAnimatedStyle(() => ({ opacity: sel.color.get(), transform: [{ scale: 0.4 + 0.6 * sel.shape.get() }] }));
  return (
    <PressableSurface
      corner={SWATCH / 2}
      onPress={onPress}
      accessibilityRole="radio"
      accessibilityLabel={label}
      accessibilityState={{ selected }}
      style={styles.swatchHit}
    >
      <Animated.View style={[styles.swatch, { backgroundColor: color }, shape]}>
        <Animated.View style={check}>
          <Ico name="check" size={20} color={mark} />
        </Animated.View>
      </Animated.View>
    </PressableSurface>
  );
}

export const styles = StyleSheet.create({
  bar: { paddingHorizontal: 12 },
  title: { paddingHorizontal: 24, paddingTop: 20, paddingBottom: 8 },
  intro: { paddingHorizontal: 24, paddingBottom: 4 },
  section: { paddingHorizontal: Layout.gutter, paddingTop: 20 },
  overline: { paddingHorizontal: 8, paddingBottom: 10 },
  hint: { paddingHorizontal: 8, paddingTop: 8 },
  group: { gap: 2 },
  row: { paddingHorizontal: 16, paddingVertical: 14, gap: 12, overflow: 'hidden' },
  rowTop: { flexDirection: 'row', alignItems: 'center', gap: 16 },
  rowText: { flex: 1, gap: 2 },
  tile: { width: 40, height: 40, borderRadius: 12, alignItems: 'center', justifyContent: 'center' },
  tileLarge: { width: 48, height: 48, borderRadius: 16, alignItems: 'center', justifyContent: 'center' },
  below: { gap: 12 },
  notes: { borderRadius: 16, paddingHorizontal: 14, paddingVertical: 8 },
  swatches: { flexDirection: 'row', flexWrap: 'wrap', justifyContent: 'space-between', rowGap: 8 },
  swatchHit: { width: SWATCH + 4, height: SWATCH + 4, alignItems: 'center', justifyContent: 'center' },
  swatch: { width: SWATCH, height: SWATCH, alignItems: 'center', justifyContent: 'center' },
});
