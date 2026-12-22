package app.stash.bookmarks.domain.feeds

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.stash.bookmarks.MainActivity
import app.stash.bookmarks.R
import app.stash.bookmarks.StashApplication
import app.stash.bookmarks.data.StashDataGraph
import app.stash.bookmarks.data.repo.StashRepository
import app.stash.bookmarks.domain.StashDomainGraph
import app.stash.bookmarks.state.SettingsStore
import java.util.concurrent.TimeUnit

enum class NotificationPermissionStatus {
    GRANTED,
    DENIED,
    BLOCKED,
}

/**
 * Opt-in background check for new feed posts (Settings -> Notifications, off by default).
 *
 * WorkManager runs the check about every N hours with network connectivity, refreshes feeds,
 * and posts/replaces a single "x new posts" notification whose tap deep-links to
 * `stash://feeds?show=new&at=...`.
 */
class FeedNotifyWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val settingsStore = StashApplication.from(applicationContext).settingsStore
            val data = StashDataGraph.get(applicationContext)
            val domain = StashDomainGraph.get(applicationContext)
            FeedNotifier.checkForNewPosts(
                context = applicationContext,
                repo = data.repository,
                settingsStore = settingsStore,
                syncEngine = domain.feedSyncEngine,
            )
            Result.success()
        } catch (_: Throwable) {
            Result.retry()
        }
    }
}

object FeedNotifier {
    const val FEED_TASK = "stash.feed-check"
    const val CHANNEL_ID = "new-posts"
    const val NOTIFICATION_TAG = "stash.new-posts"
    const val NOTIFICATION_ID = 1001
    const val NEW_POSTS_URL = "stash://feeds?show=new"

    /** Feeds refreshed in the app this recently are not fetched again by the check. */
    const val FRESH_ENOUGH = 30L * 60L * 1000L

    private const val PREFS_NAME = "stash.feed_notify"
    private const val SEEN_KEY = "stash.feedsSeenAt"

    private fun seenAt(context: Context): Long? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val v = prefs.getLong(SEEN_KEY, 0L)
        return if (v > 0L) v else null
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val existing = nm.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "New posts",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "New articles from the feeds you follow"
        }
        nm.createNotificationChannel(channel)
    }

    /** One background check. */
    suspend fun checkForNewPosts(
        context: Context,
        repo: StashRepository,
        settingsStore: SettingsStore,
        syncEngine: FeedSyncEngine,
    ) {
        val s = settingsStore.current
        if (!s.feedNotify) return
        // No permission: skip the network work too (battery).
        if (!hasNotificationPermission(context)) return

        // A headless start may come before the app was opened after an update.
        repo.ensureMigrated()

        val muted = s.mutedFeeds
        val feeds = repo.listFeeds()
        if (feeds.none { it.feed.id !in muted }) return

        val started = System.currentTimeMillis()
        val added = syncEngine.refreshFeeds(olderThan = FRESH_ENOUGH, skip = muted)
        if (added <= 0) return

        val since = seenAt(context) ?: started
        val rows = repo.feedItemsCreatedSince(since).map {
            NewPost(
                feedId = it.feedId,
                feedTitle = it.feedTitle,
                title = it.title,
                createdAt = it.createdAt,
                publishedAt = it.publishedAt,
            )
        }
        val posts = NewPosts.unseenPosts(rows, since, muted)
        // Only speak up when this check found something; the count includes earlier unopened ones.
        if (posts.none { it.createdAt >= started }) return
        val text = NewPosts.notificationText(NewPosts.groupByFeed(posts)) ?: return

        ensureChannel(context)
        val deepLink = "$NEW_POSTS_URL&at=${System.currentTimeMillis()}"
        val tapIntent = Intent(Intent.ACTION_VIEW, Uri.parse(deepLink), context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.notification_icon)
            .setContentTitle(text.title)
            .setContentText(text.body)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(NOTIFICATION_TAG, NOTIFICATION_ID, notification)
    }

    /**
     * Makes the registered WorkManager periodic task match the settings: registered with the
     * chosen interval when notifications are on, cancelled when off. `reschedule` updates an
     * existing schedule after an interval change. Safe to call at every app start.
     */
    fun syncFeedTask(
        context: Context,
        settingsStore: SettingsStore,
        reschedule: Boolean = false,
    ) {
        val wm = WorkManager.getInstance(context)
        val s = settingsStore.current
        if (!s.feedNotify) {
            wm.cancelUniqueWork(FEED_TASK)
            return
        }
        ensureChannel(context)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<FeedNotifyWorker>(
            s.feedNotifyHours.toLong(),
            TimeUnit.HOURS,
        )
            .setConstraints(constraints)
            .build()
        val policy = if (reschedule) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP
        wm.enqueueUniquePeriodicWork(FEED_TASK, policy, request)
    }

    /** Feeds is on screen: everything there is seen, so the notification is stale. */
    fun feedsSeen(context: Context, settingsStore: SettingsStore) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(SEEN_KEY, System.currentTimeMillis())
            .apply()
        if (settingsStore.current.feedNotify) {
            runCatching {
                NotificationManagerCompat.from(context).cancel(NOTIFICATION_TAG, NOTIFICATION_ID)
            }
        }
    }

    /** Notifications are on in Stash but blocked for the app in Android settings. */
    fun notificationsBlocked(context: Context): Boolean = !hasNotificationPermission(context)
}
