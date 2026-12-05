import { router } from 'expo-router';
import { useEffect } from 'react';
import { Platform } from 'react-native';

import { useSettings } from '@/state/settings';
import { showSnackbar } from '@/ui/Snackbar';

import { startVault } from './vault';

/**
 * Starts automatic backups, and once (for people who finished the welcome pages before this
 * existed) points at Settings to choose a backup folder, since nothing is kept until one is set.
 */
export function VaultStarter() {
  const needsFolder = useSettings((s) => s.onboarded && s.vaultOn && !s.vaultUri && !s.vaultPrompted);
  useEffect(() => {
    if (Platform.OS === 'android') startVault();
  }, []);
  useEffect(() => {
    if (!needsFolder || Platform.OS !== 'android') return;
    const t = setTimeout(() => {
      useSettings.getState().setVaultPrompted(true);
      showSnackbar('Keep your stash if you uninstall Stash', {
        label: 'Set up',
        onPress: () => router.push('/settings'),
      });
    }, 2500);
    return () => clearTimeout(t);
  }, [needsFolder]);
  return null;
}
