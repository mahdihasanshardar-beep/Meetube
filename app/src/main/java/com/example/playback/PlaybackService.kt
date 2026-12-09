package com.example.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import androidx.annotation.OptIn
import androidx.core.app.ServiceCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.example.MainActivity
import com.example.R

object MuTubePlayerManager {
    @Volatile
    private var exoPlayer: ExoPlayer? = null

    @Volatile
    var currentTitle: String = "MuTube"
        private set

    @Volatile
    var currentChannel: String = "Streaming"
        private set

    @Volatile
    var onSkipNextRequested: (() -> Unit)? = null

    @OptIn(UnstableApi::class)
    fun getOrCreatePlayer(context: Context): ExoPlayer {
        return exoPlayer ?: synchronized(this) {
            exoPlayer ?: run {
                val audioAttributes = AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .setUsage(C.USAGE_MEDIA)
                    .build()

                ExoPlayer.Builder(context.applicationContext)
                    .setAudioAttributes(audioAttributes, true)
                    .setHandleAudioBecomingNoisy(true)
                    .build()
                    .also { exoPlayer = it }
            }
        }
    }

    fun updateNowPlaying(title: String, channel: String) {
        currentTitle = title
        currentChannel = channel
    }

    fun startForegroundPlaybackService(context: Context) {
        val intent = Intent(context.applicationContext, PlaybackService::class.java)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.applicationContext.startForegroundService(intent)
            } else {
                context.applicationContext.startService(intent)
            }
        }
    }

    fun stopPlaybackService(context: Context) {
        exoPlayer?.stop()
        exoPlayer?.clearMediaItems()
        context.applicationContext.stopService(
            Intent(context.applicationContext, PlaybackService::class.java)
        )
    }

    fun releasePlayer() {
        exoPlayer?.release()
        exoPlayer = null
    }
}

class PlaybackService : Service() {
    companion object {
        private const val CHANNEL_ID = "mutube_media_playback"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_PLAY_PAUSE = "com.example.playback.ACTION_PLAY_PAUSE"
        private const val ACTION_NEXT = "com.example.playback.ACTION_NEXT"
        private const val ACTION_STOP = "com.example.playback.ACTION_STOP"
    }

    private var mediaSession: MediaSession? = null
    private var player: ExoPlayer? = null
    private var isForegroundStarted = false

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            updateMediaSessionState()
            postNotification()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            updateMediaSessionState()
            postNotification()
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        val activePlayer = MuTubePlayerManager.getOrCreatePlayer(this)
        player = activePlayer
        activePlayer.addListener(playerListener)

        mediaSession = MediaSession(this, "MuTubeMediaSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    activePlayer.play()
                }

                override fun onPause() {
                    activePlayer.pause()
                }

                override fun onSkipToNext() {
                    MuTubePlayerManager.onSkipNextRequested?.invoke()
                }

                override fun onSeekTo(pos: Long) {
                    activePlayer.seekTo(pos)
                }

                override fun onStop() {
                    activePlayer.pause()
                    stopSelf()
                }
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> {
                player?.let { if (it.isPlaying) it.pause() else it.play() }
            }
            ACTION_NEXT -> {
                MuTubePlayerManager.onSkipNextRequested?.invoke()
            }
            ACTION_STOP -> {
                player?.pause()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                isForegroundStarted = false
                stopSelf()
                return START_NOT_STICKY
            }
        }
        updateMediaSessionState()
        postNotification()
        return START_NOT_STICKY
    }

    private fun updateMediaSessionState() {
        val activePlayer = player ?: return
        val session = mediaSession ?: return

        val stateCode = when {
            activePlayer.isPlaying -> PlaybackState.STATE_PLAYING
            activePlayer.playbackState == Player.STATE_BUFFERING -> PlaybackState.STATE_BUFFERING
            activePlayer.playbackState == Player.STATE_ENDED -> PlaybackState.STATE_STOPPED
            else -> PlaybackState.STATE_PAUSED
        }

        val playbackState = PlaybackState.Builder()
            .setActions(
                PlaybackState.ACTION_PLAY or
                    PlaybackState.ACTION_PAUSE or
                    PlaybackState.ACTION_PLAY_PAUSE or
                    PlaybackState.ACTION_SKIP_TO_NEXT or
                    PlaybackState.ACTION_SEEK_TO or
                    PlaybackState.ACTION_STOP
            )
            .setState(
                stateCode,
                activePlayer.currentPosition.coerceAtLeast(0L),
                activePlayer.playbackParameters.speed
            )
            .build()

        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, MuTubePlayerManager.currentTitle)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, MuTubePlayerManager.currentChannel)
            .putLong(
                MediaMetadata.METADATA_KEY_DURATION,
                activePlayer.duration.coerceAtLeast(0L)
            )
            .build()

        session.setPlaybackState(playbackState)
        session.setMetadata(metadata)
    }

    private fun postNotification() {
        val activePlayer = player ?: return
        val session = mediaSession ?: return
        val isPlaying = activePlayer.isPlaying

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val playPauseAction = Notification.Action.Builder(
            if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            if (isPlaying) "Pause" else "Play",
            PendingIntent.getService(
                this,
                1,
                Intent(this, PlaybackService::class.java).setAction(ACTION_PLAY_PAUSE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        ).build()

        val nextAction = Notification.Action.Builder(
            android.R.drawable.ic_media_next,
            "Next",
            PendingIntent.getService(
                this,
                2,
                Intent(this, PlaybackService::class.java).setAction(ACTION_NEXT),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        ).build()

        val stopAction = Notification.Action.Builder(
            android.R.drawable.ic_menu_close_clear_cancel,
            "Close",
            PendingIntent.getService(
                this,
                3,
                Intent(this, PlaybackService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        ).build()

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val notification = builder
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(MuTubePlayerManager.currentTitle)
            .setContentText(MuTubePlayerManager.currentChannel)
            .setContentIntent(openAppIntent)
            .setOngoing(isPlaying)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .addAction(stopAction)
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(0, 1)
            )
            .build()

        if (!isForegroundStarted || isPlaying) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
            isForegroundStarted = true
        } else {
            val nm = getSystemService(NotificationManager::class.java)
            nm?.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Media Playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Controls for background video and music playback"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        val activePlayer = player
        if (activePlayer == null || !activePlayer.playWhenReady) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        player?.removeListener(playerListener)
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }
}
