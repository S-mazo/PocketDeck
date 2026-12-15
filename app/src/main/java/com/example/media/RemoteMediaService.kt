package com.example.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import com.example.model.MediaTimeline
import com.example.MainActivity
import com.example.R
import com.example.model.CommandRequest
import com.example.model.ConnectionState
import com.example.model.PlaybackStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * A remote Android media session: mirrors confirmed playback on the PC, does not open
 * an audio stream or request local audio focus, and only relays media transport actions.
 */
class RemoteMediaService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    @Volatile private var lease: RemoteMediaBridge.Lease? = null
    private lateinit var session: MediaSession
    private lateinit var remoteVolume: VolumeProvider
    private val volumeRequests = Channel<Pair<RemoteMediaBridge.Lease, RemoteVolumeChange>>(32)
    private lateinit var notifications: NotificationManager
    private var watch: Job? = null
    private var disconnected: Job? = null
    private var current: Presentation? = null
    private var ready = false

    override fun onCreate() {
        super.onCreate()
        notifications = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            notifications.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Multimedia del PC", NotificationManager.IMPORTANCE_LOW)
            )
        }
        session = MediaSession(this, "PocketDeckRemote")
        @Suppress("DEPRECATION")
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS)
        remoteVolume = object : VolumeProvider(VolumeProvider.VOLUME_CONTROL_ABSOLUTE, 100, 0) {
            override fun onAdjustVolume(direction: Int) {
                val step = when (direction) {
                    AudioManager.ADJUST_RAISE -> 5
                    AudioManager.ADJUST_LOWER -> -5
                    else -> return
                }
                lease?.let { volumeRequests.trySend(it to RemoteVolumeChange.Step(step)) }
            }

            override fun onSetVolumeTo(volume: Int) {
                lease?.let { volumeRequests.trySend(it to RemoteVolumeChange.Absolute(volume)) }
            }
        }
        session.setPlaybackToRemote(remoteVolume)
        scope.launch {
            for ((target, change) in volumeRequests) applyRemoteVolume(target, change)
        }
        session.setSessionActivity(openApp())
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = sendMedia("media_play")
            override fun onPause() = sendMedia("media_pause")
            override fun onSkipToNext() = sendMedia("media_next")
            override fun onSkipToPrevious() = sendMedia("media_previous")
            override fun onSeekTo(pos: Long) {
                val timeline = current?.timeline ?: return
                if (timeline.canSeek) sendMedia("media_seek", pos.coerceIn(0, timeline.durationMs))
            }
            override fun onStop() { stopSelf() }
        })
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val target = RemoteMediaBridge.currentLease()
        if (target == null) {
            // A stop could race the initial ForegroundService start.
            if (!ready) startForeground(NOTIFICATION_ID, makeNotification(null))
            stopSelf()
            return START_NOT_STICKY
        }
        if (lease !== target) {
            lease = target
            current = null
            session.isActive = false
            watch?.cancel()
            startForeground(NOTIFICATION_ID, makeNotification(null))
            ready = true
            watch = scope.launch {
                combine(target.transport.connectionState, target.transport.lastConfirmedState) { conn, snapshot ->
                    val active = snapshot?.activeMediaSession?.takeIf {
                        snapshot.capabilities.mediaControlsAvailable
                    }
                    val presentation = active?.let {
                        Presentation(
                            id = it.id,
                            title = it.title.ifBlank { "Multimedia del PC" }.take(240),
                            subtitle = listOf(it.artist, it.appName).filter(String::isNotBlank)
                                .joinToString(" · ").take(180),
                            status = it.playbackStatus,
                            timeline = it.timeline?.takeIf { v -> v.durationMs in 1..MAX_TIMELINE_MS },
                            snapshotTimeMs = snapshot.timestampMs
                        )
                    }
                    Triple(conn, presentation, snapshot?.masterVolume)
                }.collect { (conn, media, masterVolume) ->
                    if (RemoteMediaBridge.currentLease() !== target) return@collect
                    if (conn == ConnectionState.UNAUTHORIZED) {
                        publish(null)
                        RemoteMediaBridge.finish(target)
                        stopSelf()
                    } else if (conn == ConnectionState.CONNECTED) {
                        disconnected?.cancel()
                        disconnected = null
                        masterVolume?.let(::showRemoteVolume)
                        publish(media)
                    } else {
                        publish(null)
                        if (disconnected == null) {
                            disconnected = scope.launch {
                                delay(20_000)
                                RemoteMediaBridge.finish(target)
                                stopSelf()
                            }
                        }
                    }
                }
            }
        }
        when (intent?.action) {
            STOP -> {
                RemoteMediaBridge.finish(target)
                stopSelf()
            }
            PREV -> sendMedia("media_previous")
            NEXT -> sendMedia("media_next")
            TOGGLE -> current?.let {
                sendMedia(if (it.status == PlaybackStatus.PLAYING) "media_pause" else "media_play")
            }
        }
        return START_NOT_STICKY
    }

    private fun showRemoteVolume(volume: Int) {
        val level = volume.coerceIn(0, 100)
        if (remoteVolume.currentVolume != level) remoteVolume.setCurrentVolume(level)
    }

    private suspend fun applyRemoteVolume(target: RemoteMediaBridge.Lease, change: RemoteVolumeChange) {
        val transport = target.transport
        if (current == null || RemoteMediaBridge.currentLease() !== target ||
            transport.connectionState.value != ConnectionState.CONNECTED
        ) return
        val currentVolume = transport.lastConfirmedState.value?.masterVolume ?: return
        val wanted = change.at(currentVolume)
        if (wanted == currentVolume) return
        val ack = transport.sendCommand(CommandRequest(
            requestId = UUID.randomUUID().toString(),
            action = "volume_set_master",
            volumePercent = wanted
        ))
        if (RemoteMediaBridge.currentLease() === target)
            (ack.state?.masterVolume ?: transport.lastConfirmedState.value?.masterVolume)?.let(::showRemoteVolume)
    }

    private fun sendMedia(action: String, positionMs: Long? = null) {
        val target = lease ?: return
        val track = current ?: return
        scope.launch {
            val active = target.transport.lastConfirmedState.value?.activeMediaSession
            if (RemoteMediaBridge.currentLease() !== target ||
                target.transport.connectionState.value != ConnectionState.CONNECTED ||
                active?.id != track.id ||
                (positionMs != null && (active.title != track.title || active.timeline?.canSeek != true))
            ) return@launch
            target.transport.sendCommand(CommandRequest(
                requestId = UUID.randomUUID().toString(),
                action = action,
                sessionId = track.id,
                positionMs = positionMs
            ))
        }
    }

    private fun publish(media: Presentation?) {
        val previous = current
        val presentationChanged = previous?.copy(snapshotTimeMs = 0) != media?.copy(snapshotTimeMs = 0)
        if (!presentationChanged) return
        current = media
        val state = when (media?.status) {
            PlaybackStatus.PLAYING -> PlaybackState.STATE_PLAYING
            PlaybackStatus.PAUSED -> PlaybackState.STATE_PAUSED
            PlaybackStatus.STOPPED -> PlaybackState.STATE_STOPPED
            else -> PlaybackState.STATE_NONE
        }
        session.setMetadata(media?.let {
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, it.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, it.subtitle)
                .apply { it.timeline?.let { line -> putLong(MediaMetadata.METADATA_KEY_DURATION, line.durationMs) } }
                .build()
        })
        val actions = if (media == null) 0L else PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SKIP_TO_NEXT
        val isPlaying = state == PlaybackState.STATE_PLAYING
        val line = media?.timeline
        val cursor = line?.positionAt(media?.snapshotTimeMs ?: 0, isPlaying) ?: PlaybackState.PLAYBACK_POSITION_UNKNOWN
        val rate = if (isPlaying) (line?.rateMilli?.coerceIn(1, 8_000) ?: 1_000) / 1_000f else 0f
        session.setPlaybackState(PlaybackState.Builder()
            .setActions(actions or if (line?.canSeek == true) PlaybackState.ACTION_SEEK_TO else 0L)
            .setState(state, cursor, rate, SystemClock.elapsedRealtime())
            .build())
        session.isActive = media != null
        // Timeline updates don't need to repost the notification or reset its action buttons.
        if (previous?.copy(timeline = null, snapshotTimeMs = 0) != media?.copy(timeline = null, snapshotTimeMs = 0))
            notifications.notify(NOTIFICATION_ID, makeNotification(media))
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun command(action: String, id: Int): PendingIntent = PendingIntent.getService(
        this, id, Intent(this, RemoteMediaService::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun makeNotification(media: Presentation?): Notification {
        @Suppress("DEPRECATION")
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID)
        else Notification.Builder(this)
        builder.setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(media?.title ?: getString(R.string.app_name))
            .setContentText(media?.subtitle ?: "Esperando una sesión multimedia en Windows")
            .setContentIntent(openApp())
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(true)
        val style = Notification.MediaStyle().setMediaSession(session.sessionToken)
        if (media != null) {
            val playing = media.status == PlaybackStatus.PLAYING
            builder.addAction(Notification.Action.Builder(
                android.R.drawable.ic_media_previous, "Anterior", command(PREV, 1)
            ).build())
            builder.addAction(Notification.Action.Builder(
                if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (playing) "Pausar" else "Reproducir", command(TOGGLE, 2)
            ).build())
            builder.addAction(Notification.Action.Builder(
                android.R.drawable.ic_media_next, "Siguiente", command(NEXT, 3)
            ).build())
            style.setShowActionsInCompactView(0, 1, 2)
        }
        builder.addAction(Notification.Action.Builder(
            android.R.drawable.ic_menu_close_clear_cancel, "Desactivar mando", command(STOP, 4)
        ).build())
        return builder.setStyle(style).build()
    }

    override fun onDestroy() {
        volumeRequests.cancel()
        scope.cancel()
        if (::session.isInitialized) session.release()
        lease?.let { RemoteMediaBridge.finish(it) }
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private data class Presentation(
        val id: String, val title: String, val subtitle: String, val status: PlaybackStatus,
        val timeline: MediaTimeline?, val snapshotTimeMs: Long
    )

    private companion object {
        const val CHANNEL_ID = "remote_media"
        const val NOTIFICATION_ID = 3410
        const val STOP = "com.example.media.STOP"
        const val PREV = "com.example.media.PREV"
        const val TOGGLE = "com.example.media.TOGGLE"
        const val NEXT = "com.example.media.NEXT"
    }
}

internal const val MAX_TIMELINE_MS = 7 * 24 * 60 * 60 * 1000L

internal fun MediaTimeline.positionAt(snapshotTimeMs: Long, playing: Boolean): Long {
    val duration = durationMs.coerceIn(0, MAX_TIMELINE_MS)
    val base = positionMs.coerceIn(0, duration)
    val age = updatedAtMs?.takeIf { playing && it > 0 && snapshotTimeMs >= it }
        ?.let { (snapshotTimeMs - it).coerceAtMost(MAX_TIMELINE_MS) } ?: 0L
    return (base + age * rateMilli.coerceIn(1, 8000) / 1000L).coerceAtMost(duration)
}

internal sealed interface RemoteVolumeChange {
    data class Step(val delta: Int) : RemoteVolumeChange
    data class Absolute(val value: Int) : RemoteVolumeChange

    fun at(current: Int): Int = when (this) {
        is Step -> current.coerceIn(0, 100) + delta.coerceIn(-100, 100)
        is Absolute -> value
    }.coerceIn(0, 100)
}
