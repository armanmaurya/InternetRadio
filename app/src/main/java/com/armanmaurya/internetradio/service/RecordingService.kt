package com.armanmaurya.internetradio.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.text.format.DateUtils
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.controller.RecordingController
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.armanmaurya.internetradio.domain.model.RecordingFailure
import com.armanmaurya.internetradio.domain.model.RecordingSession
import com.armanmaurya.internetradio.ui.mobile.MobileActivity
import com.google.gson.Gson
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

@AndroidEntryPoint
class RecordingService : Service() {
    @Inject
    lateinit var recordingController: RecordingController

    private val notificationManager by lazy { getSystemService(NotificationManager::class.java) }
    private val activeNotificationIds = mutableSetOf<Int>()
    private val notificationTurns = NotificationTurns()

    private var notificationJob: Job? = null
    private var updateTickerJob: Job? = null
    private var failureJob: Job? = null
    /** Immediate, so that it already listens for failures when the first recording starts. */
    private val scope = CoroutineScope(Dispatchers.Main.immediate)

    /** With the screen off and nothing playing, the phone would fall asleep and stop reading the stream. */
    private val wakeLock by lazy {
        getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "InternetRadio:Recording")
    }

    @SuppressLint("WakelockTimeout") // It's held for as long as the recording takes
    override fun onCreate() {
        super.onCreate()
        wakeLock.acquire()
        createNotificationChannel()
        failureJob = recordingController.recordingFailedEvent.onEach { failure ->
            val message = when (failure.reason) {
                RecordingFailure.Reason.FILE_DELETED -> R.string.recording_file_deleted_message
                RecordingFailure.Reason.CANT_SAVE -> R.string.recording_cant_save_message
                RecordingFailure.Reason.CANT_CONNECT -> R.string.recording_cant_connect_message
                RecordingFailure.Reason.UNSUPPORTED -> R.string.recording_unsupported_message
            }
            showStoppedNotification(R.string.recording_stopped_title, getString(message, failure.station.name))
        }.launchIn(scope)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val stationJson = intent.getStringExtra("STATION_JSON")
                val station = if (stationJson != null) {
                    Gson().fromJson(stationJson, RadioStation::class.java)
                } else null
                val fileNamePrefix = intent.getStringExtra(EXTRA_FILE_NAME_PREFIX).orEmpty()
                if (!enterForeground()) {
                    // Without the foreground service, Android would kill the recording part-way through
                    showStoppedNotification(R.string.recording_not_started_title, getString(R.string.recording_not_started_message))
                    if (recordingController.activeSessions.value.isEmpty()) stopSelf()
                    return START_NOT_STICKY
                }
                station?.let { recordingController.startRecordingStream(it, fileNamePrefix) }
                observeSessions()
            }
            ACTION_STOP -> {
                val uuid = intent.getStringExtra("UUID") ?: return START_NOT_STICKY
                recordingController.stopRecording(uuid)
                if (recordingController.activeSessions.value.isEmpty()) stopSelf()
            }
        }
        // When Android closes the app, the recordings end there and don't start again by themselves
        return START_NOT_STICKY
    }

    /**
     * False when Android refuses to let the recording run in the foreground, as it can when the
     * app is in the background; recording on without it would be killed part-way through.
     */
    private fun enterForeground(): Boolean = try {
        ServiceCompat.startForeground(
            this,
            NOTIF_ID,
            buildGroupSummaryNotification(recordingController.activeSessions.value),
            // specialUse has no daily time limit, unlike dataSync (6 hours a day on Android 15+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
        )
        true
    } catch (e: Exception) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && e is ForegroundServiceStartNotAllowedException) {
            Log.w(TAG, "Not allowed to record in the background now", e)
            false
        } else {
            throw e
        }
    }

    /**
     * Android ran out of time for this service. specialUse has no limit today, but if Android ever
     * calls this the service must stop within seconds or the app crashes, which would also leave
     * the recordings unfinished. Stopping them saves what they have.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "Recording time limit reached; stopping and saving recordings")
        recordingController.stopAllRecordings()
        updateTickerJob?.cancel()
        cancelAllNotifications()
        stopForeground(STOP_FOREGROUND_REMOVE)
        showStoppedNotification(R.string.recording_stopped_title, getString(R.string.recording_stopped_message))
        stopSelf()
    }

    /** Says that recording stopped or couldn't start. */
    private fun showStoppedNotification(@StringRes title: Int, message: String) {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MobileActivity::class.java).apply {
                putExtra("open_tab", "recordings")
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.media3_notification_small_icon)
            .setContentTitle(getString(title))
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()
        notificationManager?.notify(LIMIT_NOTIF_ID, notification)
    }

    private fun observeSessions() {
        if (notificationJob != null) return
        notificationJob = recordingController.activeSessions.onEach { sessions ->
            if (sessions.isEmpty()) {
                updateTickerJob?.cancel()
                cancelAllNotifications()
                stopSelf()
            } else {
                cancelStoppedNotifications(sessions)

                if (updateTickerJob?.isActive != true) {
                    updateTickerJob = scope.launch {
                        while (isActive) {
                            updateNextNotification(recordingController.activeSessions.value)
                            delay(NotificationTurns.TURN_MS)
                        }
                    }
                }
            }
        }.launchIn(scope)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Active Recording",
                NotificationManager.IMPORTANCE_LOW
            )
            notificationManager?.createNotificationChannel(channel)
        }
    }

    private fun buildGroupSummaryNotification(sessions: Map<String, RecordingSession>): Notification {
        val contentIntent = Intent(this, MobileActivity::class.java).apply {
            putExtra("open_tab", "recordings")
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            contentIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.media3_notification_small_icon)
            .setOngoing(true)
            .setGroup(GROUP_RECORDINGS)
            .setGroupSummary(true)
            .setContentTitle(summaryTitle(sessions))
            .setWhen(sessions.values.minOfOrNull { it.startTimeMs } ?: System.currentTimeMillis())
            .setContentIntent(contentPendingIntent)
            .build()
    }

    private fun summaryTitle(sessions: Map<String, RecordingSession>): String = if (sessions.isEmpty()) {
        "Preparing recording..."
    } else {
        "Recording ${sessions.size} station(s)"
    }

    private fun buildChildNotification(session: RecordingSession): Notification {
        val stopIntent = Intent(this, RecordingService::class.java).apply {
            action = ACTION_STOP
            putExtra("UUID", session.station.stationUuid)
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            session.station.stationUuid.hashCode(),
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val contentIntent = Intent(this, MobileActivity::class.java).apply {
            putExtra("open_tab", "recordings")
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            contentIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val (title, contentText) = childText(session)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.media3_notification_small_icon)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setGroup(GROUP_RECORDINGS)
            .setContentTitle(title)
            .setContentText(contentText)
            .setWhen(session.startTimeMs)
            .setContentIntent(contentPendingIntent)
            .setUsesChronometer(false)
            .addAction(0, "Stop", stopPendingIntent)
            .build()
    }

    /** The title and text of a recording's notification. */
    private fun childText(session: RecordingSession): Pair<String, String> {
        val sizeMb = session.bytesWritten / (1024f * 1024f)
        val sizeText = String.format(Locale.US, "%.2f MB", sizeMb)
        val timeText = DateUtils.formatElapsedTime(session.durationSeconds.value)
        val statsText = "$timeText • $sizeText"

        return if (session.isReconnecting.value) {
            "Recording: ${session.station.name} (${getString(R.string.recording_reconnecting)})" to
                getString(R.string.recording_notification_reconnecting, statsText)
        } else {
            "Recording: ${session.station.name}" to statsText
        }
    }

    private fun updateNextNotification(sessions: Map<String, RecordingSession>) {
        if (sessions.isEmpty()) return
        val sessionsById = sessions.values.associateBy { it.station.stationUuid.hashCode() }
        val contents = sessionsById.mapValues { childText(it.value) } + (NOTIF_ID to summaryTitle(sessions))
        val id = notificationTurns.next(contents, SystemClock.elapsedRealtime()) ?: return

        val session = sessionsById[id]
        if (session != null) activeNotificationIds.add(id)
        notificationManager?.notify(id, session?.let(::buildChildNotification) ?: buildGroupSummaryNotification(sessions))
    }

    private fun cancelStoppedNotifications(sessions: Map<String, RecordingSession>) {
        val stoppedIds = activeNotificationIds - sessions.keys.map { it.hashCode() }.toSet()
        stoppedIds.forEach { notificationManager?.cancel(it) }
        activeNotificationIds.removeAll(stoppedIds)
    }

    private fun cancelAllNotifications() {
        activeNotificationIds.forEach { notificationManager?.cancel(it) }
        activeNotificationIds.clear()
        notificationTurns.clear()
        notificationManager?.cancel(NOTIF_ID)
    }

    override fun onDestroy() {
        updateTickerJob?.cancel()
        notificationJob?.cancel()
        failureJob?.cancel()
        recordingController.stopAllRecordings()
        cancelAllNotifications()
        wakeLock.release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.armanmaurya.internetradio.REC_START"
        const val EXTRA_FILE_NAME_PREFIX = "FILE_NAME_PREFIX"
        const val ACTION_STOP  = "com.armanmaurya.internetradio.REC_STOP"
        const val NOTIF_ID     = 3001
        private const val LIMIT_NOTIF_ID = 3002
        private const val TAG = "RecordingService"
        private const val CHANNEL_ID = "recording_channel"
        private const val GROUP_RECORDINGS = "GROUP_RECORDINGS"
    }
}