import { migrate } from 'drizzle-orm/expo-sqlite/migrator';
import { useEffect, useState } from 'react';

import migrations from '../../drizzle/migrations';
import { db } from './client';

let running: Promise<void> | null = null;

/**
 * Brings the database schema up to date, once per JS runtime. The app start and the background
 * new-posts check share this one promise, so two migrations never run at the same time.
 */
export function ensureMigrated(): Promise<void> {
  running ??= migrate(db, migrations).catch((e: unknown) => {
    running = null;
    throw e;
  });
  return running;
}

/** `useMigrations` on top of the shared `ensureMigrated()`. */
export function useDbMigrations(): { success: boolean; error: Error | null } {
  const [state, setState] = useState<{ success: boolean; error: Error | null }>({ success: false, error: null });
  useEffect(() => {
    ensureMigrated().then(
      () => setState({ success: true, error: null }),
      (e: unknown) => setState({ success: false, error: e instanceof Error ? e : new Error(String(e)) }),
    );
  }, []);
  return state;
}
