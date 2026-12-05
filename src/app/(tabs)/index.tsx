import { Image } from 'expo-image';
import { router } from 'expo-router';
import { useEffect, useState } from 'react';
import { View } from 'react-native';
import Animated, { useSharedValue } from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { FolderGrid } from '@/features/folders/FolderCards';
import { useDirs } from '@/features/folders/model';
import { Masonry } from '@/features/feed/Masonry';
import { ItemSelection } from '@/features/select/ItemSelection';
import { SelectionScope, useSelectionMode, useSelectionStore } from '@/features/select/store';
import { HomeTour } from '@/features/onboarding/HomeTour';
import { type FeedFilter, matchesFilter } from '@/features/stash/model';
import { useFeed, useTotals } from '@/features/stash/queries';
import { dailyUpdateCheck, installRelease } from '@/features/updates/updates';
import { useChromeScroll } from '@/motion/ScrollChrome';
import { useSettings } from '@/state/settings';
import { useColors } from '@/theme/AppTheme';
import { Layout } from '@/theme/tokens';
import { ButtonGroup } from '@/ui/ButtonGroup';
import { EmptyState } from '@/ui/EmptyState';
import { IconButton } from '@/ui/IconButton';
import { StatusScrim, TopRow } from '@/ui/ScreenHeader';
import { SearchPill } from '@/ui/SearchPill';
import { Text } from '@/ui/Text';
import { showSnackbar } from '@/ui/Snackbar';

const FILTERS: { key: FeedFilter; label: string }[] = [
  { key: 'all', label: 'All' },
  { key: 'links', label: 'Links' },
  { key: 'pdfs', label: 'PDFs' },
  { key: 'notes', label: 'Notes' },
  { key: 'quotes', label: 'Quotes' },
];

export default function Home() {
  const colors = useColors();
  const insets = useSafeAreaInsets();
  const scrollY = useSharedValue(0);
  const onScroll = useChromeScroll(scrollY);
  const { data: totals } = useTotals();
  // Home shows folders (top level); collections live in Library.
  const { data: folders } = useDirs({ parentId: null });
  const { data: feed, loading } = useFeed({});
  const [filter, setFilter] = useState<FeedFilter>('all');
  const visible = feed.filter((f) => matchesFilter(f, filter));
  // Long press a card to start selecting; the selection bar replaces the nav bar meanwhile.
  const selection = useSelectionStore();
  useSelectionMode(selection, visible.map((f) => f.key));
  const shownBookmarks = visible.flatMap((f) => (f.kind === 'bookmark' ? [f.item] : []));
  const shownHighlights = visible.flatMap((f) => (f.kind === 'highlight' ? [f.highlight] : []));
  // First launch: the welcome pages, then a short tour of Home.
  const onboarded = useSettings((s) => s.onboarded);
  const tourDone = useSettings((s) => s.tourDone);
  const setTourDone = useSettings((s) => s.setTourDone);
  useEffect(() => {
    if (onboarded) return;
    const t = setTimeout(() => router.push('/welcome'), 300);
    return () => clearTimeout(t);
  }, [onboarded]);
  // Once a day at most: a quiet look for a newer release on GitHub.
  useEffect(() => {
    if (!onboarded) return;
    let live = true;
    void dailyUpdateCheck().then((r) => {
      if (live && r) showSnackbar(`Stash ${r.version} is available`, {
          label: 'Update',
          // Downloads right here; Settings shows the progress.
          onPress: () => {
            void installRelease(r);
            router.push('/settings');
          },
        });
    });
    return () => {
      live = false;
    };
  }, [onboarded]);

  return (
    <View style={{ flex: 1, backgroundColor: colors.surface }}>
      <>
        <Animated.ScrollView
          onScroll={onScroll}
          scrollEventThrottle={16}
          contentContainerStyle={{ paddingTop: insets.top, paddingBottom: Layout.navBarClearance + insets.bottom }}
        >
          <TopRow leading={<Brand detail={`${totals.all} saved · ${totals.unread} to read`} />} trailing={<SettingsButton />} />
          <SearchPill href="/find" />

          <View style={{ paddingTop: 16 }}>
            <Text variant="titleSmallEmphasized" color="primary" style={{ paddingHorizontal: Layout.gutter + 4, paddingBottom: 10 }}>
              Folders
            </Text>
            <FolderGrid dirs={folders} />
          </View>

          <View style={{ paddingHorizontal: Layout.gutter, paddingTop: 20, paddingBottom: 12 }}>
            <ButtonGroup items={FILTERS} value={filter} onChange={setFilter} accessibilityLabel="Filter by type" />
          </View>

          {visible.length > 0 ? (
            <SelectionScope value={selection}>
              <Masonry items={visible} />
            </SelectionScope>
          ) : loading ? null : (
            <EmptyState
              title={filter === 'all' ? 'Nothing saved yet' : 'Nothing here yet'}
              body={
                filter === 'all'
                  ? 'Share a link, PDF or text to Stash from any app, or tap + to add one.'
                  : 'Items of this type will show up here.'
              }
            />
          )}
        </Animated.ScrollView>
        <StatusScrim scrollY={scrollY} />
      </>
      <ItemSelection store={selection} bookmarks={shownBookmarks} highlights={shownHighlights} />
      {onboarded && !tourDone && <HomeTour onDone={() => setTourDone(true)} />}
    </View>
  );
}

/** The quiet brand line in Home's top row: the loop mark, "Stash" and the counts. */
function Brand({ detail }: { detail: string }) {
  const colors = useColors();
  return (
    <View accessible accessibilityRole="header" accessibilityLabel={`Stash, ${detail}`} style={{ flexDirection: 'row', alignItems: 'center', gap: 8 }}>
      <Image source={require('@/assets/images/splash-icon.png')} tintColor={colors.primary} style={{ width: 24, height: 20 }} contentFit="contain" />
      <Text variant="titleMediumEmphasized" color="onSurface" style={{ fontWeight: '700' }}>
        Stash
      </Text>
      <Text variant="labelMedium" color="onSurfaceVariant" numberOfLines={1}>
        {detail}
      </Text>
    </View>
  );
}

function SettingsButton() {
  return <IconButton icon="settings" accessibilityLabel="Settings" onPress={() => router.push('/settings')} />;
}
