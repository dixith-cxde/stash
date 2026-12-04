import { groupByFeed, type NewPost, notificationText, unseenPosts } from '@/features/feeds/newPosts';

const post = (feedId: string, feedTitle: string, title: string, createdAt: number, extra: Partial<NewPost> = {}): NewPost => ({
  feedId,
  feedTitle,
  title,
  createdAt,
  ...extra,
});

describe('unseenPosts', () => {
  const list = [
    post('m', 'Meta', 'old', 100),
    post('m', 'Meta', 'new', 300),
    post('m', 'Meta', 'read', 300, { readAt: 350 }),
    post('m', 'Meta', 'hidden', 300, { hiddenAt: 350 }),
    post('v', 'The Verge', 'muted', 300),
  ];

  it('keeps only unread, unhidden posts stored after the last visit', () => {
    expect(unseenPosts(list, 200).map((p) => p.title)).toEqual(['new', 'muted']);
  });

  it('drops muted feeds', () => {
    expect(unseenPosts(list, 200, ['v']).map((p) => p.title)).toEqual(['new']);
  });

  it('a post stored exactly at the last visit counts as seen', () => {
    expect(unseenPosts([post('m', 'Meta', 'edge', 200)], 200)).toEqual([]);
  });
});

describe('groupByFeed', () => {
  it('counts per feed, biggest first, ties by name', () => {
    const groups = groupByFeed([
      post('v', 'The Verge', 'v1', 1),
      post('m', 'Meta', 'm1', 1),
      post('m', 'Meta', 'm2', 2),
      post('a', 'Ars', 'a1', 1),
    ]);
    expect(groups.map((g) => [g.feedTitle, g.count])).toEqual([
      ['Meta', 2],
      ['Ars', 1],
      ['The Verge', 1],
    ]);
  });

  it('top title is the newest by published date, falling back to stored date', () => {
    const [g] = groupByFeed([
      post('m', 'Meta', 'older', 50, { publishedAt: 10 }),
      post('m', 'Meta', 'newest', 40, { publishedAt: 30 }),
      post('m', 'Meta', 'undated', 20),
    ]);
    expect(g.topTitle).toBe('newest');
  });

  it('is empty for no posts', () => {
    expect(groupByFeed([])).toEqual([]);
  });
});

describe('notificationText', () => {
  it('says nothing for nothing (no empty notification)', () => {
    expect(notificationText([])).toBeNull();
    expect(notificationText([{ feedId: 'm', feedTitle: 'Meta', count: 0, topTitle: 'x' }])).toBeNull();
  });

  it('one feed: names it and shows the top title', () => {
    expect(notificationText([{ feedId: 'm', feedTitle: 'Meta', count: 3, topTitle: 'Llama 5' }])).toEqual({
      title: '3 new posts from Meta',
      body: 'Llama 5',
    });
  });

  it('one post is singular', () => {
    expect(notificationText([{ feedId: 'm', feedTitle: 'Meta', count: 1, topTitle: 'Hi' }])?.title).toBe('1 new post from Meta');
  });

  it('several feeds: total in the title, counts per feed in the body', () => {
    expect(
      notificationText([
        { feedId: 'm', feedTitle: 'Meta', count: 4, topTitle: 'a' },
        { feedId: 'v', feedTitle: 'The Verge', count: 3, topTitle: 'b' },
      ]),
    ).toEqual({ title: '7 new posts', body: 'Meta 4, The Verge 3' });
  });

  it('names three feeds at most', () => {
    const groups = ['A', 'B', 'C', 'D', 'E'].map((t) => ({ feedId: t, feedTitle: t, count: 1, topTitle: t }));
    expect(notificationText(groups)).toEqual({ title: '5 new posts', body: 'A 1, B 1, C 1, +2 more' });
  });
});
