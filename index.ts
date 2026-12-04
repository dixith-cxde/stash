// App entry. Background tasks must be defined when the bundle starts, also when Android starts
// it headless (no UI) for the new-posts check, so they are imported before the router.
import './src/features/feeds/notify';
import 'expo-router/entry';
