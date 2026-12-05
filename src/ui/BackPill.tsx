import { useColors } from '@/theme/AppTheme';
import { withAlpha } from '@/theme/palette';

import { Ico } from './Ico';
import { PressableSurface } from './PressableSurface';
import { Text } from './Text';

type Props = {
  label: string;
  onPress: () => void;
  /**
   * Over a hero (image or tone artwork). Any value turns on the hero look: a near-opaque
   * surface pill with a hairline outline and on-surface content, so it reads over any picture.
   */
  onHero?: string;
};

/** Pill/button background and outline over a hero; legible on light and dark pictures. */
function heroSurface(colors: ReturnType<typeof useColors>) {
  return {
    backgroundColor: withAlpha(colors.surfaceContainerHigh, 0.92),
    borderWidth: 1,
    borderColor: withAlpha(colors.outlineVariant, 0.6),
  };
}

/** "← Library" back button (design: 48dp pill). */
export function BackPill({ label, onPress, onHero }: Props) {
  const colors = useColors();
  const fg = colors.onSurface;
  return (
    <PressableSurface
      kind="button"
      corner={24}
      pressedCorner={16}
      onPress={onPress}
      accessibilityLabel={`Back to ${label}`}
      style={{
        height: 48,
        flexDirection: 'row',
        alignItems: 'center',
        gap: 6,
        paddingLeft: 12,
        paddingRight: 18,
        alignSelf: 'flex-start',
        ...(onHero ? heroSurface(colors) : { backgroundColor: colors.surfaceContainerHigh }),
      }}
    >
      <Ico name="arrowBack" size={24} color={fg} />
      <Text variant="labelLargeEmphasized" color={fg}>
        {label}
      </Text>
    </PressableSurface>
  );
}

/** Round icon button for hero toolbars (design: "⋮" over the hero). */
export function HeroIconButton({
  icon,
  label,
  onPress,
  onHero,
}: {
  icon: 'moreVert' | 'share';
  label: string;
  onPress: () => void;
  onHero?: string;
}) {
  const colors = useColors();
  return (
    <PressableSurface
      kind="button"
      corner={24}
      pressedCorner={16}
      onPress={onPress}
      accessibilityLabel={label}
      style={{
        width: 48,
        height: 48,
        alignItems: 'center',
        justifyContent: 'center',
        ...(onHero ? heroSurface(colors) : { backgroundColor: colors.surfaceContainerHigh }),
      }}
    >
      <Ico name={icon} size={24} color={colors.onSurface} />
    </PressableSurface>
  );
}
