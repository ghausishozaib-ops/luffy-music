package com.shozaib.zoro.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import org.json.JSONArray
import com.shozaib.zoro.MainActivity
import com.shozaib.zoro.R
import com.shozaib.zoro.ui.YtWebHolder

class WebAudioService : Service() {

    companion object {
        const val CHANNEL_ID = "zoro_web_audio"
        const val NOTIF_ID = 2026
        const val ACTION_START = "com.shozaib.zoro.WEB_START"
        const val ACTION_PREV = "com.shozaib.zoro.WEB_PREV"
        const val ACTION_TOGGLE = "com.shozaib.zoro.WEB_TOGGLE"
        const val ACTION_NEXT = "com.shozaib.zoro.WEB_NEXT"
        const val ACTION_STOP = "com.shozaib.zoro.WEB_STOP"

        fun start(context: Context) {
            val intent = Intent(context, WebAudioService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun sendAction(context: Context, action: String) {
            val intent = Intent(context, WebAudioService::class.java).setAction(action)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WebAudioService::class.java))
        }
    }

    private var wakeLock: PowerManager.WakeLock? = null
    private lateinit var session: MediaSession
    private val handler = Handler(Looper.getMainLooper())
    private var playing = false
    private var title = "LUFFY · YT Music"
    private var artist = ""
    private var alive = false

    private val poll = object : Runnable {
        override fun run() {
            YtWebHolder.readState { onState(it) }
            handler.postDelayed(this, 1000L)
        }
    }

    // Pause when earphones are unplugged or Bluetooth disconnects.
    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            YtWebHolder.pause()
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Zoro::WebAudioLock").apply {
            setReferenceCounted(false)
            acquire(6 * 60 * 60 * 1000L)
        }
        session = MediaSession(this, "LuffyWeb").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = YtWebHolder.play()
                override fun onPause() = YtWebHolder.pause()
                override fun onStop() = YtWebHolder.pause()
                override fun onSkipToNext() = YtWebHolder.nextTrack()
                override fun onSkipToPrevious() = YtWebHolder.previousTrack()
                override fun onSeekTo(pos: Long) = YtWebHolder.seekTo(pos / 1000.0)
            })
            isActive = true
        }
        setPlaybackState(0L)
        ContextCompat.registerReceiver(
            this,
            noisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        alive = true
        handler.post(poll)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground()
        when (intent?.action) {
            ACTION_PREV -> YtWebHolder.previousTrack()
            ACTION_TOGGLE -> YtWebHolder.togglePlayPause()
            ACTION_NEXT -> YtWebHolder.nextTrack()
            ACTION_STOP -> {
                YtWebHolder.pause()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    private fun goForeground() {
        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun onState(json: String) {
        if (!alive || json == "null") return
        try {
            val a = JSONArray(json)
            val nowPlaying = !a.getBoolean(0)
            val position = (a.optDouble(1, 0.0) * 1000).toLong()
            val duration = (a.optDouble(2, 0.0) * 1000).toLong()
            val newTitle = a.optString(3).trim()
            val newArtist = a.optString(4).trim()
            val changed = nowPlaying != playing || newTitle != title || newArtist != artist
            playing = nowPlaying
            title = newTitle
            artist = newArtist
            session.setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, duration)
                    .build(),
            )
            setPlaybackState(position)
            if (changed) {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIF_ID, buildNotification())
            }
        } catch (_: Exception) {
        }
    }

    private fun setPlaybackState(position: Long) {
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or
                        PlaybackState.ACTION_PAUSE or
                        PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_SKIP_TO_NEXT or
                        PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                        PlaybackState.ACTION_SEEK_TO or
                        PlaybackState.ACTION_STOP,
                )
                .setState(
                    if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    position,
                    if (playing) 1f else 0f,
                )
                .build(),
        )
    }

    private fun serviceAction(icon: Int, label: String, action: String, code: Int): Notification.Action {
        val pending = PendingIntent.getService(
            this, code,
            Intent(this, WebAudioService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Action.Builder(Icon.createWithResource(this, icon), label, pending).build()
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val toggleIcon = if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(artist)
            .setContentIntent(openIntent)
            .setOngoing(playing)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(serviceAction(android.R.drawable.ic_media_previous, "Prev", ACTION_PREV, 3))
            .addAction(serviceAction(toggleIcon, "Play/Pause", ACTION_TOGGLE, 1))
            .addAction(serviceAction(android.R.drawable.ic_media_next, "Next", ACTION_NEXT, 4))
            .addAction(serviceAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", ACTION_STOP, 2))
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2),
            )
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "LUFFY Web Playback",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Keeps YT Music Web playing in the background"
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        alive = false
        handler.removeCallbacks(poll)
        unregisterReceiver(noisyReceiver)
        session.release()
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
