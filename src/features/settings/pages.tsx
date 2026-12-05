import Constants from 'expo-constants';
import { router } from 'expo-router';
import * as WebBrowser from 'expo-web-browser';
import { useEffect, useState } from 'react';
import { AppState, Linking, Platform, View } from 'react-native';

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
import { relativeTime } from '@/lib/format';
import { LoadingIndicator } from '@/shapes/LoadingIndicator';
import { type ColorSource, type FeedNotifyHours, type LockAfter, type ThemeMode, useSettings } from '@/state/settings';
import { useAppTheme } from '@/theme/AppTheme';
import type { IconName } from '@/theme/icons';
import { DEFAULT_SEED } from '@/theme/palette';
import { Button } from '@/ui/Button';
import { ButtonGroup, type GroupItem } from '@/ui/ButtonGroup';
import { ProgressBar } from '@/ui/ProgressBar';
import { showSnackbar } from '@/ui/Snackbar';
import { Switch } from '@/ui/Switch';

import { Chevron, plural, Row, Section, styles, Swatches } from './parts';

/* ───────────────────────── Appearance ───────────────────────── */

const THEME_ITEMS: GroupItem<ThemeMode>[] = [
  { key: 'system', label: 'System' },
  { key: 'light', label: 'Light' },
  { key: 'dark', label: 'Dark' },
];

/** Dynamic color needs Android 12 (API 31). */
export const HAS_WALLPAPER_COLOR = Platform.OS === 'android' && Number(Platform.Version) >= 31;

const COLOR_ITEMS: GroupItem<ColorSource>[] = [
  { key: 'stash', label: 'Stash' },
  ...(HAS_WALLPAPER_COLOR ? [{ key: 'wallpaper' as const, label: 'Wallpaper' }] : []),
  { key: 'seed', label: 'Custom' },
];

export const COLOR_HINT: Record<ColorSource, string> = {
  stash: 'Stash palette',
  wallpaper: 'From your wallpaper',
  seed: 'Custom seed color',
};

export const THEME_HINT: Record<ThemeMode, string> = {
  system: 'Follows your device',
  light: 'Always light',
  dark: 'Always dark',
};

export function AppearancePage() {
  const s = useSettings();
  const source: ColorSource = s.colorSource === 'wallpaper' && !HAS_WALLPAPER_COLOR ? 'stash' : s.colorSource;
  return (
    <>
      <Section title="Theme">
        <Row icon="contrast" title="Light or dark" supporting={THEME_HINT[s.themeMode]} index={0} count={1}>
          <View style={styles.below}>
            <ButtonGroup items={THEME_ITEMS} value={s.themeMode} onChange={s.setThemeMode} accessibilityLabel="Theme" />
          </View>
        </Row>
      </Section>
      <Section title="Color">
        <Row icon={source === 'wallpaper' ? 'wallpaper' : 'palette'} title="Color source" supporting={COLOR_HINT[source]} index={0} count={1}>
          <View style={styles.below}>
            <ButtonGroup items={COLOR_ITEMS} value={source} onChange={s.setColorSource} accessibilityLabel="Color source" />
            {source === 'seed' && <Swatches value={s.seedColor ?? DEFAULT_SEED} onChange={s.setSeedColor} />}
          </View>
        </Row>
      </Section>
    </>
  );
}

/* ───────────────────────── Reading & feeds ───────────────────────── */

export function ReadingPage() {
  const readerMode = useSettings((s) => s.readerMode);
  const setReaderMode = useSettings((s) => s.setReaderMode);
  return (
    <>
      <Section title="Reading">
        <Row
          icon="menuBook"
          title="Open articles in reader mode"
          supporting="Clean text view instead of the web page"
          index={0}
          count={1}
          onPress={() => setReaderMode(!readerMode)}
          role="switch"
          checked={readerMode}
          trailing={<Switch value={readerMode} onValueChange={setReaderMode} decorative />}
        />
      </Section>
      <Section title="Feeds">
        <Row icon="rssFeed" title="Check feeds" supporting="When you open Feeds, at most every 3 hours" index={0} count={1} />
      </Section>
      <FeedNotifySections />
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
 * Split into the switch + timing group and, when on, a per-feed group.
 */
function FeedNotifySections() {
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
  const count = on ? (warn ? 3 : 2) : 1;
  return (
    <>
      <Section
        title="New post notifications"
        hint={on ? 'Each check uses a little battery and data.' : undefined}
      >
        <Row
          icon={on ? 'notifications' : 'notificationsOff'}
          title="Notify me about new posts"
          supporting="Checks your feeds in the background and tells you when there are new posts"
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
            index={count - 1}
            count={count}
          >
            <View style={styles.below}>
              <ButtonGroup items={NOTIFY_HOURS_ITEMS} value={`${hours}`} onChange={changeHours} accessibilityLabel="Check about every" />
            </View>
          </Row>
        )}
      </Section>
      {on && feeds.length > 0 && (
        <Section title="Notify for these feeds" hint="Muted feeds still update in Feeds; they just don't notify.">
          {feeds.map((f, i) => {
            const notify = !muted.includes(f.id);
            return (
              <Row
                key={f.id}
                icon="rssFeed"
                title={f.title}
                supporting={notify ? 'Included' : 'Muted'}
                index={i}
                count={feeds.length}
                onPress={() => toggleMuted(f.id)}
                role="switch"
                checked={notify}
                trailing={<Switch value={notify} onValueChange={() => toggleMuted(f.id)} decorative />}
              />
            );
          })}
        </Section>
      )}
    </>
  );
}

/* ───────────────────────── Privacy ───────────────────────── */

const LOCK_AFTER_ITEMS: GroupItem<`${LockAfter}`>[] = [
  { key: '0', label: 'Right away' },
  { key: '60', label: '1 min' },
  { key: '300', label: '5 min' },
];

/**
 * "Lock app": the system prompt (fingerprint, face, or the screen lock PIN / pattern /
 * password) guards opening Stash. Turning it on or off asks once, so nobody else can change it.
 */
export function PrivacyPage() {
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
      <Section title="App lock">
        <Row
          icon="lock"
          title="Lock app"
          supporting="Unlock with your fingerprint, face or screen lock"
          index={0}
          count={1}
          onPress={() => void toggle()}
          role="switch"
          checked={appLock}
          trailing={<Switch value={appLock} onValueChange={() => void toggle()} decorative />}
        />
      </Section>
      {appLock && (
        <Section title="Timing">
          <Row icon="fingerprint" title="Lock after leaving" supporting="How long Stash can be in the background before it locks" index={0} count={1}>
            <View style={styles.below}>
              <ButtonGroup
                items={LOCK_AFTER_ITEMS}
                value={`${lockAfter}`}
                onChange={(k) => setLockAfter(Number(k) as LockAfter)}
                accessibilityLabel="Lock after leaving"
              />
            </View>
          </Row>
        </Section>
      )}
    </>
  );
}

/* ───────────────────────── Backup & data ───────────────────────── */

export function DataPage() {
  const { data: totals } = useTotals();
  const { data: feedCount } = useDbQuery(async () => (await listFeeds()).length, [], 0);
  const [busy, setBusy] = useState(false);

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
    <>
      {Platform.OS === 'android' && <VaultSection />}

      <Section title="Export">
        <Row
          icon="upload"
          title="Export backup"
          supporting="Everything as a Stash JSON file"
          index={0}
          count={2}
          onPress={() => run(exportJson, 'Backup exported', "Couldn't export the backup")}
          trailing={<Chevron />}
        />
        <Row
          icon="bookmarks"
          title="Export bookmarks"
          supporting="Links as browser bookmarks HTML"
          index={1}
          count={2}
          onPress={() => run(exportHtml, 'Bookmarks exported', "Couldn't export bookmarks")}
          trailing={<Chevron />}
        />
      </Section>

      <Section title="Import">
        <Row
          icon="download"
          title="Import backup"
          supporting="Stash JSON or browser bookmarks HTML"
          index={0}
          count={1}
          onPress={onImport}
          trailing={<Chevron />}
        />
      </Section>

      <Section title="Library">
        <Row
          icon="link"
          title="Check saved links"
          supporting="Find links that no longer load"
          index={0}
          count={2}
          onPress={() => router.push('/links-check')}
          trailing={<Chevron />}
        />
        <Row
          icon="database"
          title="Storage"
          supporting={`${plural(totals.all, 'item')} · ${plural(totals.highlights, 'highlight')} · ${plural(feedCount, 'feed')}`}
          index={1}
          count={2}
        />
      </Section>
    </>
  );
}

/**
 * Backups that survive uninstalling (on by default). Android deletes the app's data on
 * uninstall; with this on, Stash keeps a copy in a folder the user picks and can restore it.
 */
function VaultSection() {
  const on = useSettings((s) => s.vaultOn);
  const uri = useSettings((s) => s.vaultUri);
  const savedAt = useSettings((s) => s.vaultSavedAt);
  const setOn = useSettings((s) => s.setVaultOn);
  const busy = useVault((v) => v.busy);
  const error = useVault((v) => v.error);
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
    <Section title="Keep after uninstall">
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
          trailing={<Chevron />}
        />
      )}
    </Section>
  );
}

/* ───────────────────────── About ───────────────────────── */

export function AboutPage() {
  const appName = Constants.expoConfig?.name ?? 'Stash';
  return (
    <>
      <Section title="App">
        <Row icon="info" title={appName} supporting={`Version ${appVersion}${buildNumber ? ` (build ${buildNumber})` : ''}`} index={0} count={2} />
        <Row icon="bookmark" title="Made to read & remember" supporting="Local-only: your stash never leaves this phone" index={1} count={2} />
      </Section>

      <Section title="Updates">
        <UpdateRow index={0} count={2} />
        <Row
          icon="history"
          title="Release history"
          supporting="Every version and what changed"
          index={1}
          count={2}
          onPress={() => void WebBrowser.openBrowserAsync(RELEASES_URL)}
          trailing={<Chevron external />}
        />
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
            trailing={<Chevron external />}
          />
        ))}
      </Section>
    </>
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

/** Check GitHub Releases for a newer version; when there is one, tap to download and install it in-app. */
function UpdateRow({ index, count }: { index: number; count: number }) {
  const { colors } = useAppTheme();
  // Opening About looks once, so an update shows without an extra tap.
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
          <Chevron />
        )
      }
    >
      {busy && dl.phase === 'downloading' ? <ProgressBar value={dl.progress ?? 0} wavy accessibilityLabel="Update download" /> : null}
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

/* ───────────────────────── Registry ───────────────────────── */

export type SettingsSectionKey = 'appearance' | 'reading' | 'privacy' | 'data' | 'about';

export const SETTINGS_SECTIONS: Record<SettingsSectionKey, { title: string; icon: IconName; intro: string; Page: () => React.ReactNode }> = {
  appearance: { title: 'Appearance', icon: 'palette', intro: 'How Stash looks: light or dark, and its colors.', Page: AppearancePage },
  reading: { title: 'Reading & feeds', icon: 'menuBook', intro: 'How articles open, and when feeds tell you about new posts.', Page: ReadingPage },
  privacy: { title: 'Privacy', icon: 'lock', intro: 'Keep Stash locked behind your fingerprint, face or screen lock.', Page: PrivacyPage },
  data: { title: 'Backup & data', icon: 'database', intro: 'Keep your stash safe, move it in or out, and tidy it up.', Page: DataPage },
  about: { title: 'About', icon: 'info', intro: 'Version, updates, and the work Stash is built on.', Page: AboutPage },
};

export const isSettingsSection = (key: unknown): key is SettingsSectionKey => typeof key === 'string' && key in SETTINGS_SECTIONS;
