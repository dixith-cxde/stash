import * as Notifications from 'expo-notifications';
import { router, useRootNavigationState } from 'expo-router';
import { useEffect, useEffectEvent, useRef } from 'react';
import { Platform } from 'react-native';

type Href = Parameters<typeof router.navigate>[0];

/** Opens the screen a tapped notification points at (`data.url`, e.g. Feeds → New). */
export function NotificationTaps() {
  // On a cold start from a tap the navigator mounts after the response is known.
  const navReady = !!useRootNavigationState()?.key;
  const pending = useRef<string | null>(null);

  const open = useEffectEvent(() => {
    const url = pending.current;
    if (!url || !navReady) return;
    pending.current = null;
    setTimeout(() => router.navigate(url as Href), 0);
  });

  const take = useEffectEvent((response: Notifications.NotificationResponse | null) => {
    if (!response || response.actionIdentifier !== Notifications.DEFAULT_ACTION_IDENTIFIER) return;
    const url = response.notification.request.content.data?.url;
    if (typeof url !== 'string' || !url.startsWith('/')) return;
    Notifications.clearLastNotificationResponse();
    // `at` makes a second tap re-apply the view even if Feeds already has show=new.
    pending.current = `${url}${url.includes('?') ? '&' : '?'}at=${Date.now()}`;
    open();
  });

  useEffect(() => {
    if (Platform.OS === 'web') return;
    take(Notifications.getLastNotificationResponse());
    const sub = Notifications.addNotificationResponseReceivedListener(take);
    return () => sub.remove();
  }, []);

  useEffect(() => {
    if (navReady) open();
  }, [navReady]);

  return null;
}
