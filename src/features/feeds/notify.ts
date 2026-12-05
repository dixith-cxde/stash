/**
 * Opt-in background check for new feed posts (Settings → Notifications, off by default).
 *
 * Android's WorkManager (expo-background-task) runs the check about every N hours, only with a
 * network, and picks the exact time itself; ROMs like vivo's may delay or skip it. The check
 * refreshes the feeds and, when there are new unread articles from unmuted feeds that were not
 * on screen yet, posts (or replaces) one "x new posts" notification. Tapping it opens Feeds → New.
 *
 * `defineTask` must run when the JS bundle starts, also in a headless (no UI) start, so this
 * module is imported from the app entry (`index.ts`), not from a screen.
 */
import * as BackgroundTask from 'expo-background-task';
import * as Notifications from 'expo-notifications';
import { AndroidImportance } from 'expo-notifications';
import Storage from 'expo-sqlite/kv-store';
import * as TaskManager from 'expo-task-manager';
import { Platform } from 'react-native';

import { ensureMigrated } from '@/db/migrate';
import { feedItemsCreatedSince, listFeeds } from '@/db/repo';
import { useSettings } from '@/state/settings';

import { groupByFeed, notificationText, unseenPosts } from './newPosts';
import { refreshFeeds } from './sync';

export const FEED_TASK = 'stash.feed-check';
const CHANNEL = 'new-posts';
/** One notification, replaced by each check until it is opened or dismissed. */
const NOTIFICATION_ID = 'stash.new-posts';
/** Where a tap goes (see `NotificationTaps`). */
export const NEW_POSTS_URL = '/feeds?show=new';
/** Feeds refreshed in the app this recently are not fetched again by the check. */
const FRESH_ENOUGH = 30 * 60 * 1000;

/** kv-store key: last time Feeds was on screen (ms); articles stored before it were seen. */
const SEEN_KEY = 'stash.feedsSeenAt';

const NOTIFY_SUPPORTED = Platform.OS === 'android' || Platform.OS === 'ios';

const seenAt = (): number | null => {
  const v = Number(Storage.getItemSync(SEEN_KEY));
  return Number.isFinite(v) && v > 0 ? v : null;
};

if (NOTIFY_SUPPORTED) {
  // While the app is open, still show the banner (the check may finish in the foreground).
  Notifications.setNotificationHandler({
    handleNotification: async () => ({ shouldShowBanner: true, shouldShowList: true, shouldPlaySound: false, shouldSetBadge: false }),
  });

  TaskManager.defineTask(FEED_TASK, async () => {
    try {
      await checkForNewPosts();
      return BackgroundTask.BackgroundTaskResult.Success;
    } catch {
      return BackgroundTask.BackgroundTaskResult.Failed;
    }
  });
}

/** One background check. Exported for a manual run from the dev tools. */
export async function checkForNewPosts(): Promise<void> {
  const s = useSettings.getState();
  if (!s.feedNotify) return;
  // No permission: skip the network work too (battery).
  if (!(await Notifications.getPermissionsAsync()).granted) return;
  // A headless start may come before the app was opened after an update.
  await ensureMigrated();

  // Battery: muted feeds are not fetched; nothing to tell about means no network at all.
  const { mutedFeeds } = useSettings.getState();
  const feeds = await listFeeds();
  if (!feeds.some((f) => !mutedFeeds.includes(f.id))) return;

  const started = Date.now();
  const added = await refreshFeeds({ olderThan: FRESH_ENOUGH, skip: mutedFeeds });
  if (!added) return;

  const since = seenAt() ?? started;
  const posts = unseenPosts(await feedItemsCreatedSince(new Date(since)), since, mutedFeeds);
  // Only speak up when this check found something; the count includes earlier unopened ones.
  if (!posts.some((p) => p.createdAt >= started)) return;
  const text = notificationText(groupByFeed(posts));
  if (!text) return;

  await ensureChannel();
  await Notifications.scheduleNotificationAsync({
    identifier: NOTIFICATION_ID,
    content: { ...text, data: { url: NEW_POSTS_URL }, sound: false },
    trigger: Platform.OS === 'android' ? { channelId: CHANNEL } : null,
  });
}

async function ensureChannel() {
  if (Platform.OS !== 'android') return;
  await Notifications.setNotificationChannelAsync(CHANNEL, {
    name: 'New posts',
    description: 'New articles from the feeds you follow',
    importance: AndroidImportance.DEFAULT,
  });
}

/**
 * Asks for notification permission (Android 13+ shows the system prompt; older versions have
 * it already). Returns 'granted', 'denied' (may ask again later) or 'blocked' (only Android
 * settings can allow it now).
 */
export async function askNotificationPermission(): Promise<'granted' | 'denied' | 'blocked'> {
  const current = await Notifications.getPermissionsAsync();
  if (current.granted) return 'granted';
  if (!current.canAskAgain) return 'blocked';
  const asked = await Notifications.requestPermissionsAsync();
  if (asked.granted) return 'granted';
  return asked.canAskAgain ? 'denied' : 'blocked';
}

/**
 * Makes the registered background task match the settings: registered with the chosen interval
 * when notifications are on, unregistered when off. `reschedule` re-registers after an interval
 * change. Safe to call at every app start.
 */
export async function syncFeedTask({ reschedule = false } = {}): Promise<void> {
  if (!NOTIFY_SUPPORTED) return;
  const { feedNotify, feedNotifyHours } = useSettings.getState();
  const registered = await TaskManager.isTaskRegisteredAsync(FEED_TASK);
  if (!feedNotify) {
    if (registered) await BackgroundTask.unregisterTaskAsync(FEED_TASK);
    return;
  }
  if (registered && !reschedule) return;
  if (registered) await BackgroundTask.unregisterTaskAsync(FEED_TASK);
  await ensureChannel();
  await BackgroundTask.registerTaskAsync(FEED_TASK, { minimumInterval: feedNotifyHours * 60 });
}

/** Feeds is on screen: everything there is seen, so the notification is stale. */
export function feedsSeen() {
  Storage.setItemSync(SEEN_KEY, String(Date.now()));
  if (NOTIFY_SUPPORTED && useSettings.getState().feedNotify) void Notifications.dismissNotificationAsync(NOTIFICATION_ID).catch(() => {});
}

/** Notifications are on in Stash but blocked for the app in Android settings. */
export async function notificationsBlocked(): Promise<boolean> {
  if (!NOTIFY_SUPPORTED) return false;
  return !(await Notifications.getPermissionsAsync()).granted;
}
