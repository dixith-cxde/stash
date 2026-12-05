import Constants from 'expo-constants';
import { router } from 'expo-router';
import * as WebBrowser from 'expo-web-browser';
import { useEffect, useMemo, useState } from 'react';
import { AppState, Linking, Platform, ScrollView, StyleSheet, View } from 'react-native';
import { GestureDetector } from 'react-native-gesture-handler';
import Animated, { useAnimatedStyle } from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { useDbQuery } from '@/db/hooks';
import { listFeeds } from '@/db/repo';
import { exportHtml, exportJson, importBackup } from '@/features/backup/backup';
import { askNotificationPermission, notificationsBlocked, syncFeedTask } from '@/features/feeds/notify';
import { authenticate, canLock } from '@/features/lock/lock';
import { MarkdownView } from '@/features/notes/MarkdownView';
import { useTotals } from '@/features/stash/queries';
import { folderLabel } from '@/features/vault/manifest';
import { backupNow, chooseFolder, restoreFrom, setBackupFolder, useVault } from '@/features/vault/vault';
import { appVersion, buildNumber, findUpdate, installRelease, type Release, RELEASES_URL, SOURCE_URL, useUpdate } from '@/features/updates/updates';
import { TransitionScreen, useTransitionClose } from '@/motion/transition/TransitionScreen';
import { MotionSpec } from '@/motion/tokens';
import { usePressMorph } from '@/motion/usePressMorph';
import { type Corners4, cornerStyle, useSelection } from '@/motion/useSelection';
import { LoadingIndicator } from '@/shapes/LoadingIndicator';
import { type ColorSource, type FeedNotifyHours, type LockAfter, type ThemeMode, useSettings } from '@/state/settings';
import { useAppTheme } from '@/theme/AppTheme';
import type { IconName } from '@/theme/icons';
import { DEFAULT_SEED, seedPalette, SEED_COLORS } from '@/theme/palette';
import { Layout } from '@/theme/tokens';
import { BackPill } from '@/ui/BackPill';
import { Button } from '@/ui/Button';
import { ButtonGroup, type GroupItem } from '@/ui/ButtonGroup';
import { Ico } from '@/ui/Ico';
import { PressableSurface } from '@/ui/PressableSurface';
import { ProgressBar } from '@/ui/ProgressBar';
import { relativeTime } from '@/lib/format';
import { showSnackbar } from '@/ui/Snackbar';
import { Switch } from '@/ui/Switch';
import { Text } from '@/ui/Text';

export default function SettingsScreen() {
  return (
    <TransitionScreen kind="axisX">
      <Settings />
    </TransitionScreen>
  );
}

const THEME_ITEMS: GroupItem<ThemeMode>[] = [
  { key: 'system', label: 'System' },
  { key: 'light', label: 'Light' },
  { key: 'dark', label: 'Dark' },
];

/** Dynamic color needs Android 12 (API 31). */
const HAS_WALLPAPER_COLOR = Platform.OS === 'android' && Number(Platform.Version) >= 31;

const COLOR_ITEMS: GroupItem<ColorSource>[] = [
  { key: 'stash', label: 'Stash' },
  ...(HAS_WALLPAPER_COLOR ? [{ key: 'wallpaper' as const, label: 'Wallpaper' }] : []),
  { key: 'seed', label: 'Custom' },
];

const COLOR_HINT: Record<ColorSource, string> = {
  stash: 'Stash palette',
  wallpaper: 'From your wallpaper',
  seed: 'Custom seed color',
};

const THEME_HINT: Record<ThemeMode, string> = {
  system: 'Follows your device',
  light: 'Always light',
  dark: 'Always dark',
};

/** Connected list corners: 24 at the group's ends, 6 where rows meet. */
const OUTER = 24;
const INNER = 6;
const rowCorners = (index: number, count: number): Corners4 => {
  const t = index === 0 ? OUTER : INNER;
  const b = index === count - 1 ? OUTER : INNER;
  return [t, t, b, b];
};

const plural = (n: number, one: string, many = `${one}s`) => `${n.toLocaleString()} ${n === 1 ? one : many}`;

function Settings() {
  const close = useTransitionClose();
  const insets = useSafeAreaInsets();
  const s = useSettings();
  const { colors } = useAppTheme();
  const { data: totals } = useTotals();
  const { data: feedCount } = useDbQuery(async () => (await listFeeds()).length, [], 0);
  const [busy, setBusy] = useState(false);

  const source: ColorSource = s.colorSource === 'wallpaper' && !HAS_WALLPAPER_COLOR ? 'stash' : s.colorSource;
  const appName = Constants.expoConfig?.name ?? 'Stash';

  const run = async (task: () => Promise<void>, ok: string, fail: string) => {
    if (busy) return;
    setBusy(true);
    try {
      await task();
      showSnackbar(ok);
    } catch {
      showSnackbar(fail);
    } finally {
      setBusy(false);
    }
  };

  const onImport = async () => {
    if (busy) return;
    setBusy(true);
    try {
      const added = await importBackup();
      if (added != null) showSnackbar(added > 0 ? `Imported ${plural(added, 'item')}` : 'Nothing new to import');
    } catch {
      showSnackbar("Couldn't import that file");
    } finally {
      setBusy(false);
    }
  };

  return (
    <ScrollView
      contentContainerStyle={{ paddingTop: insets.top + 12, paddingBottom: insets.bottom + 48 }}
      showsVerticalScrollIndicator={false}
    >
      <View style={styles.bar}>
        <BackPill label="Back" onPress={close} />
      </View>
      <Text variant="displaySmallEmphasized" accessibilityRole="header" style={styles.title}>
        Settings
      </Text>

      <Section title="Appearance">
        <Row icon="contrast" title="Theme" supporting={THEME_HINT[s.themeMode]} index={0} count={2}>
          <View style={styles.below}>
            <ButtonGroup items={THEME_ITEMS} value={s.themeMode} onChange={s.setThemeMode} accessibilityLabel="Theme" />
          </View>
        </Row>
        <Row icon={source === 'wallpaper' ? 'wallpaper' : 'palette'} title="Color" supporting={COLOR_HINT[source]} index={1} count={2}>
          <View style={styles.below}>
            <ButtonGroup items={COLOR_ITEMS} value={source} onChange={s.setColorSource} accessibilityLabel="Color source" />
            {source === 'seed' && <Swatches value={s.seedColor ?? DEFAULT_SEED} onChange={s.setSeedColor} />}
          </View>
        </Row>
      </Section>

      <Section title="Reading & feeds">
        <Row
          icon="menuBook"
          title="Open articles in reader mode"
          supporting="Clean text view instead of the web page"
          index={0}
          count={2}
          onPress={() => s.setReaderMode(!s.readerMode)}
          role="switch"
          checked={s.readerMode}
          trailing={<Switch value={s.readerMode} onValueChange={s.setReaderMode} decorative />}
        />
        <Row icon="rssFeed" title="Check feeds" supporting="When you open Feeds, at most every 3 hours" index={1} count={2} />
      </Section>

      <Section title="Notifications">
        <FeedNotifyRows />
      </Section>

      <Section title="Privacy">
        <AppLockRows />
      </Section>

      {Platform.OS === 'android' && (
        <Section title="Keep after uninstall">
          <VaultRows />
        </Section>
      )}

      <Section title="Data">
        <Row
          icon="upload"
          title="Export backup"
          supporting="Everything as a Stash JSON file"
          index={0}
          count={5}
          onPress={() => run(exportJson, 'Backup exported', "Couldn't export the backup")}
          trailing={<Ico name="chevronRight" color={colors.onSurfaceVariant} />}
        />
        <Row
          icon="bookmarks"
          title="Export bookmarks"
          supporting="Links as browser bookmarks HTML"
          index={1}
          count={5}
          onPress={() => run(exportHtml, 'Bookmarks exported', "Couldn't export bookmarks")}
          trailing={<Ico name="chevronRight" color={colors.onSurfaceVariant} />}
        />
        <Row
          icon="download"
          title="Import backup"
          supporting="Stash JSON or browser bookmarks HTML"
          index={2}
          count={5}
          onPress={onImport}
          trailing={<Ico name="chevronRight" color={colors.onSurfaceVariant} />}
        />
        <Row
          icon="link"
          title="Check saved links"
          supporting="Find links that no longer load"
          index={3}
          count={5}
          onPress={() => router.push('/links-check')}
          trailing={<Ico name="chevronRight" color={colors.onSurfaceVariant} />}
        />
        <Row
          icon="database"
          title="Storage"
          supporting={`${plural(totals.all, 'item')} · ${plural(totals.highlights, 'highlight')} · ${plural(feedCount, 'feed')}`}
          index={4}
          count={5}
        />
      </Section>

      <Section title="About">
        <Row icon="info" title={appName} supporting={`Version ${appVersion}${buildNumber ? ` (build ${buildNumber})` : ''}`} index={0} count={4} />
        <UpdateRow index={1} count={4} />
        <Row
          icon="history"
          title="Release history"
          supporting="Every version and what changed"
          index={2}
          count={4}
          onPress={() => void WebBrowser.openBrowserAsync(RELEASES_URL)}
          trailing={<Ico name="openInNew" color={colors.onSurfaceVariant} />}
        />
        <Row icon="bookmark" title="Made to read & remember" supporting="Local-only: your stash never leaves this phone" index={3} count={4} />
      </Section>

      <Section title="Credits & licenses">
        {CREDITS.map((c, i) => (
          <Row
            key={c.title}
            icon={c.icon}
            title={c.title}
            supporting={c.detail}
            index={i}
            count={CREDITS.length}
            onPress={() => void WebBrowser.openBrowserAsync(c.url)}
            trailing={<Ico name="openInNew" color={colors.onSurfaceVariant} />}
          />
        ))}
      </Section>
    </ScrollView>
  );
}

/** Third-party work Stash ships or relies on, with the license each is used under. */
const CREDITS: { icon: IconName; title: string; detail: string; url: string }[] = [
  { icon: 'title', title: 'Google Sans Flex', detail: 'Typeface by the Google Sans Flex Authors · SIL Open Font License 1.1', url: 'https://github.com/googlefonts/googlesans-flex' },
  { icon: 'apps', title: 'Material Symbols', detail: 'Icons by Google · Apache License 2.0', url: 'https://github.com/google/material-design-icons' },
  { icon: 'palette', title: 'Material 3 Expressive', detail: 'Shapes (ported from AndroidX) and Material Color Utilities by Google · Apache License 2.0', url: 'https://github.com/material-foundation/material-color-utilities' },
  { icon: 'pictureAsPdf', title: 'PDF.js', detail: 'PDF viewer by Mozilla · Apache License 2.0', url: 'https://github.com/mozilla/pdf.js' },
  { icon: 'public', title: 'Site icons', detail: "Website icons come from Google's favicon service", url: 'https://www.google.com/s2/favicons?domain=github.com' },
  {
    icon: 'code',
    title: 'Open-source libraries',
    detail: 'React Native, Expo, Reanimated, Gesture Handler, Skia, FlashList, Keyboard Controller, WebView, SVG, Drizzle ORM, marked, Zustand · MIT / Apache 2.0, by their authors',
    url: 'https://github.com/dixith-cxde/stash/blob/main/package.json',
  },
  { icon: 'description', title: 'Stash', detail: 'Source code · CC BY-NC-SA 4.0', url: SOURCE_URL },
];

const LOCK_AFTER_ITEMS: GroupItem<`${LockAfter}`>[] = [
  { key: '0', label: 'Right away' },
  { key: '60', label: '1 min' },
  { key: '300', label: '5 min' },
];

/**
 * "Lock app": the system prompt (fingerprint, face, or the screen lock PIN / pattern /
 * password) guards opening Stash. Turning it on or off asks once, so nobody else can change it.
 */
/**
 * Backups that survive uninstalling (on by default). Android deletes the app's data on
 * uninstall; with this on, Stash keeps a copy in a folder the user picks and can restore it.
 */
function VaultRows() {
  const on = useSettings((s) => s.vaultOn);
  const uri = useSettings((s) => s.vaultUri);
  const savedAt = useSettings((s) => s.vaultSavedAt);
  const setOn = useSettings((s) => s.setVaultOn);
  const busy = useVault((v) => v.busy);
  const error = useVault((v) => v.error);
  const { colors } = useAppTheme();
  // Re-render "Saved 3 min ago" once a minute while the page is open.
  const [, tick] = useState(0);
  useEffect(() => {
    const t = setInterval(() => tick((n) => n + 1), 60_000);
    return () => clearInterval(t);
  }, []);

  const restore = async (from: string) => {
    try {
      const n = await restoreFrom(from);
      showSnackbar(n ? `Restored ${plural(n, 'item')}` : 'Restored your stash');
    } catch (e) {
      showSnackbar(e instanceof Error && e.message ? e.message : "Couldn't restore that backup");
    }
  };

  const choose = async () => {
    const picked = await chooseFolder();
    if (!picked) return;
    // A backup from before a reinstall: restore it first; the folder is only used after that.
    if (picked.backup && !uri) {
      showSnackbar(`Found a backup from ${relativeTime(new Date(picked.backup.savedAt))}`, {
        label: 'Restore',
        onPress: () => void restore(picked.uri).then(() => setBackupFolder(picked.uri)),
      });
      return;
    }
    setBackupFolder(picked.uri);
    showSnackbar('Backing up to this folder');
  };

  const toggle = () => {
    setOn(!on);
    if (on) showSnackbar('Backups paused. The copy already in the folder stays there.');
    else if (uri) void backupNow();
  };

  const count = on ? (uri ? 4 : 2) : 1;
  const status =
    busy === 'saving'
      ? 'Saving…'
      : busy === 'restoring'
        ? 'Restoring…'
        : (error ?? (savedAt ? `Saved ${relativeTime(new Date(savedAt))}` : 'Not saved yet'));

  return (
    <>
      <Row
        icon="database"
        title="Keep a copy outside the app"
        supporting={
          on
            ? 'Items, notes and files are copied to a folder you choose, so reinstalling Stash can bring them back'
            : 'Off: uninstalling Stash deletes everything in it'
        }
        index={0}
        count={count}
        onPress={toggle}
        role="switch"
        checked={on}
        trailing={<Switch value={on} onValueChange={toggle} decorative />}
      />
      {on && (
        <Row
          icon="folderOpen"
          title="Backup folder"
          supporting={uri ? folderLabel(uri) : 'Not chosen yet. Nothing is kept until you choose one (for example Documents).'}
          index={1}
          count={count}
          trailing={<Button label={uri ? 'Change' : 'Choose'} variant={uri ? 'text' : 'filled'} size="s" height={40} onPress={() => void choose()} />}
        />
      )}
      {on && uri && (
        <Row
          icon="cloudDone"
          title="Last backup"
          supporting={status}
          index={2}
          count={count}
          trailing={<Button label="Back up now" variant="text" size="s" height={40} onPress={() => void backupNow()} />}
        />
      )}
      {on && uri && (
        <Row
          icon="history"
          title="Restore from a backup"
          supporting="Brings back items from a Stash backup folder. Nothing here is deleted."
          index={3}
          count={count}
          onPress={() =>
            void chooseFolder().then((picked) => {
              if (!picked) return;
              if (!picked.backup) showSnackbar("There's no Stash backup in that folder");
              else void restore(picked.uri);
            })
          }
          trailing={<Ico name="chevronRight" color={colors.onSurfaceVariant} />}
        />
      )}
    </>
  );
}

function AppLockRows() {
  const appLock = useSettings((s) => s.appLock);
  const lockAfter = useSettings((s) => s.lockAfter);
  const setAppLock = useSettings((s) => s.setAppLock);
  const setLockAfter = useSettings((s) => s.setLockAfter);

  const toggle = async () => {
    if (!appLock && !(await canLock())) {
      showSnackbar('Set a screen lock in Android settings first');
      return;
    }
    if (await authenticate(appLock ? 'Turn off app lock' : 'Turn on app lock')) setAppLock(!appLock);
  };

  return (
    <>
      <Row
        icon="lock"
        title="Lock app"
        supporting="Unlock with your fingerprint, face or screen lock"
        index={0}
        count={appLock ? 2 : 1}
        onPress={() => void toggle()}
        role="switch"
        checked={appLock}
        trailing={<Switch value={appLock} onValueChange={() => void toggle()} decorative />}
      />
      {appLock && (
        <Row icon="fingerprint" title="Lock after leaving" supporting="How long Stash can be in the background before it locks" index={1} count={2}>
          <View style={styles.below}>
            <ButtonGroup items={LOCK_AFTER_ITEMS} value={`${lockAfter}`} onChange={(k) => setLockAfter(Number(k) as LockAfter)} accessibilityLabel="Lock after leaving" />
          </View>
        </Row>
      )}
    </>
  );
}

const NOTIFY_HOURS_ITEMS: GroupItem<`${FeedNotifyHours}`>[] = [
  { key: '2', label: '2 h' },
  { key: '4', label: '4 h' },
  { key: '8', label: '8 h' },
  { key: '12', label: '12 h' },
];

/**
 * "New post notifications" (opt-in, off by default): a background check every few hours that
 * says "x new posts". Turning it on asks for notification permission (Android 13+).
 */
function FeedNotifyRows() {
  const on = useSettings((s) => s.feedNotify);
  const hours = useSettings((s) => s.feedNotifyHours);
  const muted = useSettings((s) => s.mutedFeeds);
  const setOn = useSettings((s) => s.setFeedNotify);
  const setHours = useSettings((s) => s.setFeedNotifyHours);
  const toggleMuted = useSettings((s) => s.toggleMutedFeed);
  const { data: feeds } = useDbQuery(listFeeds, [], []);
  const [busy, setBusy] = useState(false);
  // On in Stash but blocked in Android settings (checked again on return from there).
  const [blocked, setBlocked] = useState(false);
  useEffect(() => {
    if (!on) return;
    const look = () => void notificationsBlocked().then(setBlocked, () => {});
    look();
    const sub = AppState.addEventListener('change', (st) => st === 'active' && look());
    return () => sub.remove();
  }, [on]);

  const toggle = async () => {
    if (busy) return;
    setBusy(true);
    try {
      if (!on) {
        const permission = await askNotificationPermission();
        if (permission === 'blocked') {
          showSnackbar('Notifications are off for Stash', { label: 'Settings', onPress: () => void Linking.openSettings() });
          return;
        }
        if (permission === 'denied') return;
      }
      setOn(!on);
      await syncFeedTask();
    } catch {
      showSnackbar("Couldn't change notifications");
    } finally {
      setBusy(false);
    }
  };

  const changeHours = (k: `${FeedNotifyHours}`) => {
    setHours(Number(k) as FeedNotifyHours);
    void syncFeedTask({ reschedule: true }).catch(() => {});
  };

  const warn = on && blocked;
  const first = warn ? 2 : 1;
  const count = on ? first + 1 + feeds.length : 1;
  return (
    <>
      <Row
        icon={on ? 'notifications' : 'notificationsOff'}
        title="New post notifications"
        supporting="Checks your feeds in the background and tells you when there are new posts. Each check uses a little battery and data."
        index={0}
        count={count}
        onPress={() => void toggle()}
        role="switch"
        checked={on}
        trailing={<Switch value={on} onValueChange={() => void toggle()} decorative />}
      />
      {warn && (
        <Row
          icon="notificationsOff"
          title="Blocked in Android settings"
          supporting="Stash can't show notifications, so it doesn't check. Tap to allow them."
          index={1}
          count={count}
          onPress={() => void Linking.openSettings()}
        />
      )}
      {on && (
        <Row
          icon="schedule"
          title="Check about every"
          supporting="Timing is approximate: Android picks the moment and waits for a network. Phones that close background apps (vivo, Xiaomi, Oppo…) may check late or skip; allowing Stash to run in the background in battery settings helps."
          index={first}
          count={count}
        >
          <View style={styles.below}>
            <ButtonGroup items={NOTIFY_HOURS_ITEMS} value={`${hours}`} onChange={changeHours} accessibilityLabel="Check about every" />
          </View>
        </Row>
      )}
      {on &&
        feeds.map((f, i) => {
          const notify = !muted.includes(f.id);
          return (
            <Row
              key={f.id}
              icon="rssFeed"
              title={f.title}
              supporting={notify ? 'Included' : 'Muted'}
              index={first + 1 + i}
              count={count}
              onPress={() => toggleMuted(f.id)}
              role="switch"
              checked={notify}
              trailing={<Switch value={notify} onValueChange={() => toggleMuted(f.id)} decorative />}
            />
          );
        })}
    </>
  );
}

/** Check GitHub Releases for a newer version; when there is one, tap to download and install it in-app. */
function UpdateRow({ index, count }: { index: number; count: number }) {
  const { colors } = useAppTheme();
  // Opening Settings looks once, so an update shows without an extra tap.
  const [state, setState] = useState<'idle' | 'checking' | 'latest' | 'failed'>('checking');
  const [update, setUpdate] = useState<Release | null>(null);

  const look = () =>
    findUpdate().then(
      (r) => {
        setUpdate(r);
        setState(r ? 'idle' : 'latest');
      },
      () => setState('failed'),
    );
  const check = () => {
    if (state === 'checking') return;
    setState('checking');
    void look();
  };

  useEffect(() => {
    void look();
  }, []);

  const dl = useUpdate();
  const busy = !!update && dl.version === update.version && dl.phase !== 'idle';
  const pct = dl.progress == null ? null : Math.round(dl.progress * 100);

  const supporting = busy
    ? dl.phase === 'downloading'
      ? pct == null ? 'Downloading…' : `Downloading · ${pct}%`
      : dl.phase === 'permission'
        ? 'Allow "Install unknown apps" for Stash, then come back'
        : dl.phase === 'installing'
          ? 'Installing… confirm in the Android prompt'
          : dl.phase === 'failed'
            ? `${dl.path ? 'Install' : 'Download'} failed${dl.error ? ` (${dl.error})` : ''} · tap to try again`
            : dl.cancelled
              ? 'Install cancelled · tap to install'
              : 'Downloaded · tap to install'
    : update
      ? `Version ${update.version} is ready · tap to download and install`
      : state === 'checking'
        ? 'Checking…'
        : state === 'latest'
          ? 'You have the latest version'
          : state === 'failed'
            ? "Couldn't reach GitHub · tap to try again"
            : 'Tap to check for a newer version';

  return (
    <Row
      icon={update ? 'download' : 'cloudDone'}
      title={update ? 'Update available' : 'Check for updates'}
      supporting={supporting}
      index={index}
      count={count}
      onPress={() => (update ? void installRelease(update) : check())}
      trailing={
        state === 'checking' || (busy && (dl.phase === 'downloading' || dl.phase === 'installing')) ? (
          <LoadingIndicator size={28} accessibilityLabel={busy ? (dl.phase === 'installing' ? 'Installing' : 'Downloading') : 'Checking'} />
        ) : (
          <Ico name="chevronRight" color={colors.onSurfaceVariant} />
        )
      }
    >
      {busy && dl.phase === 'downloading' ? (
        <ProgressBar value={dl.progress ?? 0} wavy accessibilityLabel="Update download" />
      ) : null}
      {update && update.notes.trim() ? (
        <View style={[styles.notes, { backgroundColor: colors.surfaceContainerHigh }]}>
          <MarkdownView markdown={releaseNotes(update.notes)} compact />
        </View>
      ) : null}
    </Row>
  );
}

/** Just the "What's new" part of a release body (the install notes are for the web page). */
const releaseNotes = (body: string) => body.split(/\n## Install/i)[0].trim();

function Section({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <View style={styles.section}>
      <Text variant="titleSmallEmphasized" color="primary" accessibilityRole="header" style={styles.overline}>
        {title}
      </Text>
      <View style={styles.group}>{children}</View>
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
};

/** A connected-group list row: tonal icon tile, title + supporting text, trailing control. */
function Row({ icon, title, supporting, index, count, trailing, children, onPress, role = 'button', checked }: RowProps) {
  const { colors } = useAppTheme();
  const corners = rowCorners(index, count);
  const content = (
    <>
      <View style={styles.rowTop}>
        <View style={[styles.tile, { backgroundColor: colors.secondaryContainer }]}>
          <Ico name={icon} size={22} color={colors.onSecondaryContainer} />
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
function Swatches({ value, onChange }: { value: string; onChange: (seed: string) => void }) {
  const { dark } = useAppTheme();
  const tones = useMemo(
    () => SEED_COLORS.map((seed) => ({ seed, ...pick(seedPalette(seed, dark)) })),
    [dark],
  );
  return (
    <View style={styles.swatches} accessibilityRole="radiogroup" accessibilityLabel="Seed color">
      {tones.map((t, i) => (
        <Swatch key={t.seed} label={`Seed color ${i + 1}`} color={t.primary} mark={t.onPrimary} selected={t.seed.toLowerCase() === value.toLowerCase()} onPress={() => onChange(t.seed)} />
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

const styles = StyleSheet.create({
  bar: { paddingHorizontal: 12 },
  title: { paddingHorizontal: 24, paddingTop: 20, paddingBottom: 8 },
  section: { paddingHorizontal: Layout.gutter, paddingTop: 20 },
  overline: { paddingHorizontal: 8, paddingBottom: 10 },
  group: { gap: 2 },
  row: { paddingHorizontal: 16, paddingVertical: 14, gap: 12, overflow: 'hidden' },
  rowTop: { flexDirection: 'row', alignItems: 'center', gap: 16 },
  rowText: { flex: 1, gap: 2 },
  tile: { width: 40, height: 40, borderRadius: 12, alignItems: 'center', justifyContent: 'center' },
  below: { gap: 12 },
  notes: { borderRadius: 16, paddingHorizontal: 14, paddingVertical: 8 },
  swatches: { flexDirection: 'row', flexWrap: 'wrap', justifyContent: 'space-between', rowGap: 8 },
  swatchHit: { width: SWATCH + 4, height: SWATCH + 4, alignItems: 'center', justifyContent: 'center' },
  swatch: { width: SWATCH, height: SWATCH, alignItems: 'center', justifyContent: 'center' },
});
