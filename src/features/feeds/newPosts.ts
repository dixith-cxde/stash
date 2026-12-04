/**
 * Pure logic for the "new posts" notification: which articles count, how they group by feed,
 * and the words on the notification. No native imports, so it is unit-tested directly.
 */

/** A new article as the background check sees it. */
export type NewPost = {
  feedId: string;
  feedTitle: string;
  title: string;
  /** When Stash stored it (ms). */
  createdAt: number;
  publishedAt?: number | null;
  readAt?: number | null;
  hiddenAt?: number | null;
};

export type FeedGroup = {
  feedId: string;
  feedTitle: string;
  count: number;
  /** Title of the newest article in the group. */
  topTitle: string;
};

/** Feeds named in a multi-feed notification body before "+N more". */
const MAX_NAMED = 3;

/**
 * Articles worth telling about: stored after `since` (the last time Feeds was open, so nothing
 * already shown in the app), not read or hidden, and not from a muted feed.
 */
export function unseenPosts(posts: NewPost[], since: number, muted: readonly string[] = []): NewPost[] {
  const mute = new Set(muted);
  return posts.filter((p) => p.createdAt > since && !p.readAt && !p.hiddenAt && !mute.has(p.feedId));
}

/** Groups articles by feed: biggest group first, ties by feed name. */
export function groupByFeed(posts: NewPost[]): FeedGroup[] {
  const by = new Map<string, { g: FeedGroup; newest: number }>();
  for (const p of posts) {
    const at = p.publishedAt ?? p.createdAt;
    const cur = by.get(p.feedId);
    if (!cur) {
      by.set(p.feedId, { g: { feedId: p.feedId, feedTitle: p.feedTitle, count: 1, topTitle: p.title }, newest: at });
    } else {
      cur.g.count += 1;
      if (at > cur.newest) {
        cur.newest = at;
        cur.g.topTitle = p.title;
      }
    }
  }
  return [...by.values()]
    .map((v) => v.g)
    .sort((a, b) => b.count - a.count || a.feedTitle.localeCompare(b.feedTitle));
}

const posts = (n: number) => `${n} new post${n === 1 ? '' : 's'}`;

/**
 * The notification's words, or null when there is nothing to say (never an empty notification).
 * One feed: "3 new posts from Meta" + the newest title. Several: "7 new posts" +
 * "Meta 4, The Verge 3, +2 more".
 */
export function notificationText(groups: FeedGroup[]): { title: string; body: string } | null {
  const live = groups.filter((g) => g.count > 0);
  if (!live.length) return null;
  if (live.length === 1) {
    const [g] = live;
    return { title: `${posts(g.count)} from ${g.feedTitle}`, body: g.topTitle };
  }
  const total = live.reduce((n, g) => n + g.count, 0);
  const named = live.slice(0, MAX_NAMED).map((g) => `${g.feedTitle} ${g.count}`);
  const rest = live.length - MAX_NAMED;
  return { title: posts(total), body: rest > 0 ? `${named.join(', ')}, +${rest} more` : named.join(', ') };
}
