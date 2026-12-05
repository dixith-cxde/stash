import { type ComponentRef, forwardRef, type ReactNode, useState } from 'react';
import { type StyleProp, StyleSheet, TextInput, type TextInputProps, type TextStyle, View, type ViewStyle } from 'react-native';
import { useColors } from '@/theme/AppTheme';
import type { IconName } from '@/theme/icons';
import { FONT_FAMILY, Type } from '@/theme/type';

import { Ico } from './Ico';
import { Input } from './Input';

type Props = Omit<TextInputProps, 'style'> & {
  /** Leading icon inside the field. */
  icon?: IconName;
  /** Trailing content (a Paste / Clear button). */
  trailing?: ReactNode;
  /** Type role of the typed text. */
  textVariant?: keyof typeof Type;
  /** Outlined (default) or a filled tonal container. */
  look?: 'outlined' | 'filled';
  style?: StyleProp<ViewStyle>;
  inputStyle?: StyleProp<TextStyle>;
};

/**
 * M3 text field: 56dp pill (taller when multiline), optional leading icon and trailing
 * action. Focus shows a 2dp primary outline. The input itself
 * has no Android font padding, so text sits centered and lines up with the icon.
 */
export const TextField = forwardRef<ComponentRef<typeof TextInput>, Props>(function TextField(
  { icon, trailing, textVariant = 'bodyLarge', look = 'outlined', style, inputStyle, multiline, onFocus, onBlur, ...rest },
  ref,
) {
  const colors = useColors();
  const [focused, setFocused] = useState(false);
  // The 2dp focus outline takes its extra 1dp from the padding, so nothing shifts.
  const outline: ViewStyle = {
    borderColor: focused ? colors.primary : look === 'filled' ? 'transparent' : colors.outline,
    borderWidth: focused ? 2 : 1,
    paddingLeft: focused ? 15 : 16,
    paddingRight: focused ? 3 : 4,
  };
  return (
    <View
      style={[
        styles.field,
        multiline ? styles.multi : null,
        { backgroundColor: look === 'filled' ? colors.surfaceContainerHighest : 'transparent' },
        outline,
        style,
      ]}
    >
      {icon && (
        <View style={multiline ? styles.iconTop : null}>
          <Ico name={icon} size={22} color={focused ? colors.primary : colors.onSurfaceVariant} />
        </View>
      )}
      <Input
        ref={ref}
        multiline={multiline}
        placeholderTextColor={colors.onSurfaceVariant}
        onFocus={(e) => {
          setFocused(true);
          onFocus?.(e);
        }}
        onBlur={(e) => {
          setFocused(false);
          onBlur?.(e);
        }}
        textAlignVertical={multiline ? 'top' : 'center'}
        {...rest}
        style={[
          Type[textVariant],
          styles.input,
          multiline ? styles.inputMulti : null,
          { color: colors.onSurface, paddingLeft: icon ? 12 : 4 },
          inputStyle,
        ]}
      />
      {trailing}
    </View>
  );
});

const styles = StyleSheet.create({
  field: { flexDirection: 'row', alignItems: 'center', minHeight: 56, borderRadius: 28 },
  multi: { alignItems: 'flex-start', borderRadius: 24, paddingVertical: 4 },
  iconTop: { paddingTop: 14 },
  input: { flex: 1, minWidth: 0, fontFamily: FONT_FAMILY, paddingVertical: 14, paddingRight: 12, includeFontPadding: false },
  inputMulti: { paddingTop: 14 },
});
