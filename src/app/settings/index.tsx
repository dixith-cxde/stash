import { type Href, router } from 'expo-router';
import { Platform } from 'react-native';

import { COLOR_HINT, HAS_WALLPAPER_COLOR, SETTINGS_SECTIONS, type SettingsSectionKey, THEME_HINT } from '@/features/settings/pages';
import { Chevron, Row, Section, SettingsPage } from '@/features/settings/parts';
import { appVersion } from '@/features/updates/updates';
import { TransitionScreen } from '@/motion/transition/TransitionScreen';
import { useSettings } from '@/state/settings';

export default function SettingsScreen() {
  return (
    <TransitionScreen kind="axisX">
      <SettingsIndex />
    </TransitionScreen>
  );
}

/** Settings home: the categories, grouped, each with a one-line summary of its current state. */
function SettingsIndex() {
  const s = useSettings();
  const source = s.colorSource === 'wallpaper' && !HAS_WALLPAPER_COLOR ? 'stash' : s.colorSource;

  const summary: Record<SettingsSectionKey, string> = {
    appearance: `${THEME_HINT[s.themeMode]} · ${COLOR_HINT[source]}`,
    reading: `Reader mode ${s.readerMode ? 'on' : 'off'} · Notifications ${s.feedNotify ? 'on' : 'off'}`,
    privacy: s.appLock ? 'App lock on' : 'App lock off',
    data:
      Platform.OS === 'android'
        ? `${s.vaultOn && s.vaultUri ? 'Automatic backup on' : 'Automatic backup off'} · Export, import, storage`
        : 'Export, import, storage',
    about: `Version ${appVersion} · Updates, licenses`,
  };

  const group = (title: string, keys: SettingsSectionKey[]) => (
    <Section title={title}>
      {keys.map((key, i) => {
        const meta = SETTINGS_SECTIONS[key];
        return (
          <Row
            key={key}
            prominent
            icon={meta.icon}
            title={meta.title}
            supporting={summary[key]}
            index={i}
            count={keys.length}
            onPress={() => router.push(`/settings/${key}` as Href)}
            trailing={<Chevron />}
          />
        );
      })}
    </Section>
  );

  return (
    <SettingsPage title="Settings" back="Back">
      {group('Personalize', ['appearance', 'reading'])}
      {group('Security & data', ['privacy', 'data'])}
      {group('Stash', ['about'])}
    </SettingsPage>
  );
}
