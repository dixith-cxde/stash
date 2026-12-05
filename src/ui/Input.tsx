import { type ComponentRef, forwardRef, useLayoutEffect, useState } from 'react';
import { TextInput, type TextInputProps } from 'react-native';

/**
 * Drop-in `TextInput` that owns its own text while you type.
 *
 * A plain controlled `TextInput` (`value` + `onChangeText`) sends every value back to the
 * native field. On Android that echo can land after the next keystroke and reset the text,
 * which throws the caret to the start: typing "http" in front of "site.com" comes out as
 * "ptthsite.com". This one is uncontrolled while typing (the native field keeps its text and
 * caret) and only pushes `value` down when it differs from what was last typed: Clear and
 * Paste buttons, a shared link, an edit that rewrites what was typed (digits only, Markdown
 * list continuation). Use it exactly like `TextInput`.
 */
export const Input = forwardRef<ComponentRef<typeof TextInput>, TextInputProps>(function Input(
  { value, defaultValue, onChangeText, ...rest },
  ref,
) {
  // `base` is what the native field was last given; it only changes when we push a value,
  // so between pushes nothing is sent to the field at all.
  const [base, setBase] = useState(value ?? defaultValue ?? '');
  // The text the field last reported (or we last pushed).
  const [known, setKnown] = useState(base);
  const external = value !== undefined && value !== known;

  useLayoutEffect(() => {
    if (!external || value === undefined) return;
    // The render that just committed passed `value`, so TextInput sent it to the field.
    // Remember it and go back to uncontrolled.
    setKnown(value);
    setBase(value);
  }, [external, value]);

  return (
    <TextInput
      ref={ref}
      {...rest}
      value={external ? value : undefined}
      defaultValue={base}
      onChangeText={(t) => {
        setKnown(t);
        onChangeText?.(t);
      }}
    />
  );
});
