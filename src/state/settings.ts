import Storage from 'expo-sqlite/kv-store';
import { create } from 'zustand';
import { createJSONStorage, persist } from 'zustand/middleware';

export type ThemeMode = 'system' | 'light' | 'dark';
export type LockAfter = 0 | 60 | 300;
export type HomeLayout = 'cards' | 'compact';
/** Hours between background checks for new feed posts. */
export type FeedNotifyHours = 2 | 4 | 8 | 12;
/** stash = the design's palette · wallpaper = Android dynamic color · seed = TonalSpot scheme from seedColor (see seedPalette). */
export type ColorSource = 'stash' | 'wallpaper' | 'seed';

type Settings = {
  colorSource: ColorSource;
  /** Seed for colorSource 'seed'. */
  seedColor: string | null;
  themeMode: ThemeMode;
  homeLayout: HomeLayout;
  /** Open feed articles and saved links in Stash's reader view instead of the web page. */
  readerMode: boolean;
  /** The welcome pages were seen (first launch). */
  onboarded: boolean;
  /** The Home tour was finished or skipped. */
  tourDone: boolean;
  /** Ask for the fingerprint, face or screen lock before showing the app. */
  appLock: boolean;
  /** Seconds away from the app before it locks again (0 = every time). */
  lockAfter: LockAfter;
  /** Check feeds in the background and notify about new posts (opt-in: costs battery). */
  feedNotify: boolean;
  feedNotifyHours: FeedNotifyHours;
  /** Feed ids left out of the new-posts notification. */
  mutedFeeds: string[];
  /**
   * Keep a copy of the stash in a folder outside the app (survives uninstall). On by default;
   * it starts working once a folder is chosen (vaultUri).
   */
  vaultOn: boolean;
  /** The folder the user picked (Storage Access Framework tree URI). */
  vaultUri: string | null;
  /** Last successful backup (ms since epoch). */
  vaultSavedAt: number | null;
  /** The one-time "keep your stash if you uninstall" prompt was shown. */
  vaultPrompted: boolean;
  setVaultOn: (on: boolean) => void;
  setVaultUri: (uri: string | null) => void;
  setVaultSavedAt: (at: number | null) => void;
  setVaultPrompted: (on: boolean) => void;
  setFeedNotify: (on: boolean) => void;
  setFeedNotifyHours: (h: FeedNotifyHours) => void;
  toggleMutedFeed: (feedId: string) => void;
  setAppLock: (on: boolean) => void;
  setLockAfter: (s: LockAfter) => void;
  setOnboarded: (on: boolean) => void;
  setTourDone: (on: boolean) => void;
  setColorSource: (c: ColorSource) => void;
  setSeedColor: (c: string | null) => void;
  setThemeMode: (m: ThemeMode) => void;
  setHomeLayout: (l: HomeLayout) => void;
  setReaderMode: (on: boolean) => void;
};

export const useSettings = create<Settings>()(
  persist(
    (set) => ({
      colorSource: 'stash',
      seedColor: null,
      setColorSource: (colorSource) => set({ colorSource }),
      themeMode: 'system',
      homeLayout: 'cards',
      readerMode: true,
      onboarded: false,
      tourDone: false,
      appLock: false,
      lockAfter: 0,
      feedNotify: false,
      feedNotifyHours: 4,
      mutedFeeds: [],
      vaultOn: true,
      vaultUri: null,
      vaultSavedAt: null,
      vaultPrompted: false,
      setVaultOn: (vaultOn) => set({ vaultOn }),
      setVaultUri: (vaultUri) => set({ vaultUri }),
      setVaultSavedAt: (vaultSavedAt) => set({ vaultSavedAt }),
      setVaultPrompted: (vaultPrompted) => set({ vaultPrompted }),
      setFeedNotify: (feedNotify) => set({ feedNotify }),
      setFeedNotifyHours: (feedNotifyHours) => set({ feedNotifyHours }),
      toggleMutedFeed: (id) =>
        set((s) => ({ mutedFeeds: s.mutedFeeds.includes(id) ? s.mutedFeeds.filter((m) => m !== id) : [...s.mutedFeeds, id] })),
      setAppLock: (appLock) => set({ appLock }),
      setLockAfter: (lockAfter) => set({ lockAfter }),
      setOnboarded: (onboarded) => set({ onboarded }),
      setTourDone: (tourDone) => set({ tourDone }),
      setSeedColor: (seedColor) => set({ seedColor }),
      setThemeMode: (themeMode) => set({ themeMode }),
      setHomeLayout: (homeLayout) => set({ homeLayout }),
      setReaderMode: (readerMode) => set({ readerMode }),
    }),
    {
      name: 'stash.settings',
      storage: createJSONStorage(() => ({
        getItem: (k) => Storage.getItemSync(k),
        setItem: (k, v) => Storage.setItemSync(k, v),
        removeItem: (k) => Storage.removeItemSync(k),
      })),
    },
  ),
);

