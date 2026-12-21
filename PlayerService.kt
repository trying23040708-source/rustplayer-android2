package app.rustplayer

import android.app.*
import android.content.*
import android.graphics.BitmapFactory
import android.media.*
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.IBinder
import android.os.PowerManager
import android.widget.Toast

class PlayerService : Service() {
    companion object {
        var track: Track? = null
        var player: MediaPlayer? = null
        val playing get() = player?.isPlaying == true
        val position get() = player?.currentPosition ?: 0
    }
    private lateinit var store: Store
    private lateinit var session: MediaSession
    private lateinit var focus: AudioFocusRequest
    private var queue = listOf<String>()
    private var index = 0
    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { pause(); show() }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        store = Store(this)
        queue = store.list("queue")
        index = queue.indexOf(store.prefs.getString("last", null)).coerceAtLeast(0)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("play", "Playback", NotificationManager.IMPORTANCE_LOW))
        session = MediaSession(this, "RustPlayer")
        session.setCallback(object : MediaSession.Callback() {
            // A system PLAY command must always start/resume playback; it must not toggle.
            override fun onPlay() { resume(); show() }
            override fun onPause() { pause(); show() }
            override fun onSkipToNext() = command("next")
            override fun onSkipToPrevious() = command("previous")
            override fun onSeekTo(pos: Long) { player?.seekTo(pos.toInt()); show() }
        })
        session.isActive = true
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setOnAudioFocusChangeListener { if (it < 0) { pause(); show() } }.build()
        registerReceiver(noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
    }

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        when (i?.action) {
            "play" -> { queue = store.list("queue"); index = i.getIntExtra("index", 0); open(0) }
            "toggle" -> if (playing) pause() else if (player != null) resume() else open(store.prefs.getInt("position", 0))
            "next" -> skip(true, false)
            "previous" -> skip(false, false)
            "seek" -> player?.seekTo(i.getIntExtra("ms", 0))
        }
        show()
        return START_NOT_STICKY
    }

    private fun command(a: String) { startService(Intent(this, javaClass).setAction(a)) }

    private fun open(at: Int) {
        val uri = queue.getOrNull(index) ?: return
        player?.release()
        player = null
        track = store.describe(uri)

        val p = MediaPlayer()
        try {
            p.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
            p.setDataSource(this, Uri.parse(uri))
            p.setOnPreparedListener { prepared ->
                // Ignore callbacks from a player that has since been replaced.
                if (player !== prepared) return@setOnPreparedListener
                prepared.seekTo(at.coerceAtLeast(0))
                resume()
                show()
            }
            p.setOnCompletionListener { skip(true, true); show() }
            p.setOnErrorListener { failed, _, _ ->
                if (player === failed) {
                    failed.release()
                    player = null
                    track = null
                    Toast.makeText(this, "Cannot play this file", Toast.LENGTH_LONG).show()
                    show()
                }
                true
            }
            player = p
            p.prepareAsync()

            val history = store.list("history").apply { remove(uri); add(0, uri) }
            store.save("history", history.take(50))
            store.prefs.edit().putString("last", uri).apply()
        } catch (e: Exception) {
            p.release()
            if (player === p) player = null
            track = null
            Toast.makeText(this, "Cannot play this file", Toast.LENGTH_LONG).show()
            show()
        }
    }

    private fun resume() {
        if (getSystemService(AudioManager::class.java).requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) player?.start()
    }
    private fun pause() { player?.pause(); remember() }
    private fun remember() { player?.let { store.prefs.edit().putInt("position", it.currentPosition).apply() } }

    private fun skip(forward: Boolean, auto: Boolean) {
        val n = Core.next(index, queue.size, forward, store.prefs.getBoolean("shuffle", false),
            store.prefs.getInt("repeat", 0), auto, (0..1_000_000).random())
        if (n >= 0) { index = n; open(0) } else pause()
    }

    private fun show() {
        val t = track
        val art = t?.let { store.art(it.uri) }?.let {
            BitmapFactory.decodeByteArray(it, 0, it.size, BitmapFactory.Options().apply { inSampleSize = 2 })
        }
        session.setMetadata(android.media.MediaMetadata.Builder()
            .putString("android.media.metadata.TITLE", t?.title ?: "RustPlayer")
            .putString("android.media.metadata.ARTIST", t?.artist ?: "")
            .putLong("android.media.metadata.DURATION", t?.ms ?: 0)
            .putBitmap("android.media.metadata.ALBUM_ART", art).build())
        session.setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO)
            .setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, position.toLong(), 1f).build())
        fun button(icon: Int, name: String, a: String) = Notification.Action.Builder(
            android.graphics.drawable.Icon.createWithResource(this, icon), name,
            PendingIntent.getService(this, a.hashCode(), Intent(this, javaClass).setAction(a), PendingIntent.FLAG_IMMUTABLE)).build()
        startForeground(1, Notification.Builder(this, "play")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(t?.title ?: "RustPlayer").setContentText(t?.artist ?: "").setLargeIcon(art)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .addAction(button(android.R.drawable.ic_media_previous, "Previous", "previous"))
            .addAction(button(if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play, "Play or pause", "toggle"))
            .addAction(button(android.R.drawable.ic_media_next, "Next", "next"))
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1, 2))
            .build())
    }

    override fun onDestroy() {
        remember()
        unregisterReceiver(noisy)
        player?.release()
        player = null
        session.release()
    }
}
