package dev.console.launcher.athan

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import dev.console.launcher.R
import dev.console.launcher.data.Prayer
import dev.console.launcher.i18n.tr

/**
 * Plays one athan (or the beep) on the alarm stream, as a media-playback foreground service
 * with a STOP action. Stops by itself when the audio ends, and after 10 minutes at most.
 */
class AthanService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var track: AudioTrack? = null
    private var focus: AudioFocusRequest? = null
    private val finish = Runnable { stopSelf() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == Athan.ACTION_STOP || intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        val prayer = Prayer.entries.getOrNull(intent.getIntExtra(Athan.EXTRA_PRAYER, -1)) ?: Prayer.DHUHR
        val mode = intent.getStringExtra(Athan.EXTRA_MODE) ?: "beep"

        try {
            Athan.ensureChannels(this)
            val n = playingNotification(prayer)
            startForeground(Athan.NOTIF_PLAYING, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } catch (e: Exception) {
            Log.w(TAG, "could not go foreground", e)
            if (intent.getStringExtra(Athan.EXTRA_TAG) == null) {
                AthanLog.add(this, AthanLog.Kind.FAILED, prayer, "COULD NOT START PLAYING (" + e.javaClass.simpleName + ")")
            }
            stopSelf()
            return START_NOT_STICKY
        }

        release()
        Athan.setPlaying(prayer, intent.getStringExtra(Athan.EXTRA_TAG))
        requestFocus()
        val rec = if (mode == "athan") Athan.recordingFor(this, prayer) else null
        val preview = intent.getStringExtra(Athan.EXTRA_TAG) != null
        if (rec != null && playRecording(rec)) {
            if (!preview) AthanLog.add(this, AthanLog.Kind.PLAYED, prayer, "ATHAN")
        } else {
            if (!preview) AthanLog.add(this, AthanLog.Kind.PLAYED, prayer, if (mode == "athan") "BEEP (RECORDING COULD NOT PLAY)" else "BEEP")
            playBeep()
        }
        handler.removeCallbacks(finish)
        handler.postDelayed(finish, MAX_MS)
        return START_NOT_STICKY
    }

    private val attrs: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private fun requestFocus() {
        val am = getSystemService(AudioManager::class.java) ?: return
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { change ->
                // A phone call or another alarm takes over: stop rather than talk over it.
                if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) stopSelf()
            }
            .build()
        focus = req
        am.requestAudioFocus(req)
    }

    private fun playRecording(rec: Athan.Recording): Boolean {
        // Held locally until it is actually playing, so a failed prepare()/start() can never
        // leave a MediaPlayer (and the partial wake lock it holds while started) behind.
        val mp = MediaPlayer()
        return runCatching {
            mp.setAudioAttributes(attrs)
            mp.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
            when (rec) {
                is Athan.Recording.UserFile -> mp.setDataSource(rec.file.path)
                is Athan.Recording.BuiltIn -> resources.openRawResourceFd(rec.resId).use { afd -> mp.setDataSource(afd) }
            }
            mp.setOnCompletionListener { stopSelf() }
            mp.setOnErrorListener { _, _, _ ->
                release()
                playBeep()
                true
            }
            mp.prepare()
            // Starts quiet and rises to full alarm volume over FADE_MS, so it never blasts
            // into a quiet room (or at Fajr). The beep stays instant.
            mp.setVolume(Athan.fadeLevel(0), Athan.fadeLevel(0))
            mp.start()
            player = mp
            val started = android.os.SystemClock.uptimeMillis()
            val step = object : Runnable {
                override fun run() {
                    val p = player ?: return
                    val v = Athan.fadeLevel(android.os.SystemClock.uptimeMillis() - started)
                    runCatching { p.setVolume(v, v) }
                    if (v < 1f) handler.postDelayed(this, 150)
                }
            }
            handler.postDelayed(step, 150)
            true
        }.onFailure {
            Log.w(TAG, "recording failed, beeping instead", it)
            runCatching { mp.reset() }
            mp.release()
        }.getOrDefault(false)
    }

    private fun playBeep() {
        val pcm = Athan.beepPcm()
        runCatching {
            val t = AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(Athan.BEEP_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size * 2)
                .build()
            t.write(pcm, 0, pcm.size)
            t.play()
            track = t
            handler.removeCallbacks(finish)
            handler.postDelayed(finish, pcm.size * 1000L / Athan.BEEP_RATE + 300)
        }.onFailure {
            Log.w(TAG, "beep failed", it)
            stopSelf()
        }
    }

    private fun playingNotification(p: Prayer): Notification {
        val stop = PendingIntent.getService(
            this, 2, Intent(this, AthanService::class.java).setAction(Athan.ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, Athan.CHANNEL_PLAYING)
            .setSmallIcon(R.drawable.ic_stat_prayer)
            .setContentTitle(Athan.title(p))
            .setContentText(Athan.body(p))
            .setCategory(Notification.CATEGORY_ALARM)
            .setOngoing(true)
            .setContentIntent(stop)
            .setDeleteIntent(stop)
            .addAction(Notification.Action.Builder(null, tr("STOP"), stop).build())
            .apply { if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE) }
            .build()
    }

    private fun release() {
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
        track?.let { runCatching { it.stop() }; it.release() }
        track = null
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        release()
        focus?.let { getSystemService(AudioManager::class.java)?.abandonAudioFocusRequest(it) }
        focus = null
        Athan.setPlaying(null)
        getSystemService(NotificationManager::class.java)?.cancel(Athan.NOTIF_PLAYING)
        super.onDestroy()
    }

    private companion object {
        const val TAG = "Console/AthanSvc"
        const val MAX_MS = 10 * 60 * 1000L
    }
}
