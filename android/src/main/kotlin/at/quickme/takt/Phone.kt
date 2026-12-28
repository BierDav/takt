package at.quickme.takt

import android.Manifest
import android.app.*
import android.app.job.*
import android.appwidget.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.RemoteViews
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import kotlinx.coroutines.*

class TaktApplication : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    var requestAccess: () -> Unit = {}
    val store by lazy { Store(filesDir, requestAccess = { requestAccess() }) }
    private var alarmAt = 0L
    override fun onCreate() {
        super.onCreate()
        loadUpdates(filesDir.resolve("updates").apply { mkdirs() }.path, false)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("steps", "Takt und Pausen", NotificationManager.IMPORTANCE_DEFAULT))
        val jobs = getSystemService(JobScheduler::class.java)
        if (jobs.getPendingJob(712) == null)
            jobs.schedule(JobInfo.Builder(712, ComponentName(this, UpdateJob::class.java))
                .setPeriodic(15 * 60_000L).setPersisted(true).build())
        store.changed = { b ->
            showWidget(b)
            val next = b.focus?.until ?: 0L
            if (next != alarmAt) {
                val alarm = getSystemService(AlarmManager::class.java)
                val p = PendingIntent.getBroadcast(this, 7, Intent(this, Wake::class.java), PendingIntent.FLAG_IMMUTABLE)
                alarmAt = next
                if (next > b.time.now) alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, p) else alarm.cancel(p)
            }
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
                store.notification()?.let { message ->
                    val n = Notification.Builder(this, "steps").setSmallIcon(R.drawable.ic_stat_takt)
                        .setContentTitle("Takt").setContentText(message).setStyle(Notification.BigTextStyle().bigText(message))
                        .setContentIntent(launch()).setVisibility(Notification.VISIBILITY_PRIVATE).setLocalOnly(false)
                        .setAutoCancel(true).build()
                    getSystemService(NotificationManager::class.java).notify(712, n)
                }
            }
        }
        store.tick()
    }
    private fun launch() = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
    fun showWidget(b: Book) {
        val manager = AppWidgetManager.getInstance(this)
        val ids = manager.getAppWidgetIds(ComponentName(this, TaktWidget::class.java))
        if (ids.isEmpty()) return
        val view = RemoteViews(packageName, R.layout.takt_widget)
        val info = if (b.resting) "Pause" else if (b.focus != null) "Fokus" else b.plan().firstOrNull()?.time.orEmpty()
        view.setTextViewText(R.id.time, "Takt   $info")
        view.setTextViewText(R.id.title, if (b.resting) "Durchatmen" else b.next?.title ?: "Zeit für dich")
        view.setTextViewText(R.id.count, "${b.wins.size} diese Woche geschafft")
        view.setOnClickPendingIntent(R.id.open, launch())
        manager.updateAppWidget(ids, view)
    }
}

class TaktWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
        (c.applicationContext as TaktApplication).store.tick()
    }
}

class Wake : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { (c.applicationContext as TaktApplication).store.tick() }
}

class UpdateJob : JobService() {
    private var run: Job? = null
    override fun onStartJob(params: JobParameters): Boolean {
        val app = application as TaktApplication
        run = app.scope.launch {
            try { app.update(app.store) } finally { jobFinished(params, false) }
        }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean { run?.cancel(); return true }
}

class MainActivity : ComponentActivity() {
    private val app get() = application as TaktApplication
    private var loop: Job? = null
    private val health = registerForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        app.scope.launch { app.update(app.store) }
    }
    private val standard = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (HealthConnectClient.getSdkStatus(this) == HealthConnectClient.SDK_AVAILABLE) health.launch(healthPermissions)
        else app.scope.launch { app.update(app.store) }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.insetsController?.setSystemBarsAppearance(android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS, android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS)
        setContent { NativeTakt(app.store, phone = true) }
    }
    override fun onStart() {
        super.onStart()
        app.requestAccess = { standard.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.READ_CALENDAR)) }
        loop = app.scope.launch {
            while (isActive) {
                app.update(app.store)
                repeat(6) { delay(10_000); app.store.tick() }
            }
        }
    }
    override fun onStop() {
        loop?.cancel()
        app.requestAccess = {}
        super.onStop()
    }
}

class Privacy : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(TextView(this).apply {
            textSize = 18f
            setPadding(48, 96, 48, 48)
            setText(R.string.privacy)
        })
    }
}
