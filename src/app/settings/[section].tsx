import { useLocalSearchParams } from 'expo-router';

import { isSettingsSection, SETTINGS_SECTIONS } from '@/features/settings/pages';
import { SettingsPage } from '@/features/settings/parts';
import { TransitionScreen } from '@/motion/transition/TransitionScreen';

export default function SettingsSectionScreen() {
  return (
    <TransitionScreen kind="axisX">
      <SettingsSection />
    </TransitionScreen>
  );
}

/** One Settings category (Appearance, Privacy, …), its options split into labelled groups. */
function SettingsSection() {
  const { section } = useLocalSearchParams<{ section: string }>();
  const key = isSettingsSection(section) ? section : 'appearance';
  const { title, intro, Page } = SETTINGS_SECTIONS[key];
  return (
    <SettingsPage title={title} back="Settings" intro={intro}>
      <Page />
    </SettingsPage>
  );
}
