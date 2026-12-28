package at.quickme.takt

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract.*
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.*
import kotlin.reflect.KClass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val records = listOf(SleepSessionRecord::class, RestingHeartRateRecord::class, HeartRateRecord::class,
    StepsRecord::class, ExerciseSessionRecord::class)
val healthPermissions = records.map { HealthPermission.getReadPermission(it) }.toSet() +
    HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND

private fun Context.calendar(): Map<String, List<Busy>>? {
    if (checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) return null
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    return listOf(today, today.plusDays(1)).associate { date ->
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val uri = Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(uri, start)
        ContentUris.appendId(uri, end)
        val fields = arrayOf(Instances.BEGIN, Instances.END, Instances.AVAILABILITY, Instances.STATUS, Instances.SELF_ATTENDEE_STATUS)
        fun minute(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime().toSecondOfDay() / 60
        val busy = mutableListOf<Busy>()
        contentResolver.query(uri.build(), fields, "${Instances.VISIBLE}=1", null, "${Instances.BEGIN} ASC")?.use {
            while (it.moveToNext()) {
                if (it.getInt(2) == Events.AVAILABILITY_FREE || it.getInt(3) == Events.STATUS_CANCELED ||
                    it.getInt(4) == Attendees.ATTENDEE_STATUS_DECLINED) continue
                val from = it.getLong(0)
                val to = it.getLong(1)
                if (from < end && to > start) busy += Busy(if (from <= start) 0 else minute(from),
                    if (to >= end) 1440 else minute(to + 59999))
            }
        }
        date.toString() to busy.distinct()
    }
}

suspend fun Context.update(store: Store) = withContext(Dispatchers.IO) {
    val busy = runCatching { calendar() }.getOrNull()
    val notes = mutableListOf(if (busy != null) "Kalender verbunden" else "Kein Kalenderzugriff")
    var minutes: Int? = null
    var possible = false
    try {
        if (HealthConnectClient.getSdkStatus(this@update) == HealthConnectClient.SDK_AVAILABLE) {
            val client = HealthConnectClient.getOrCreate(this@update)
            val access = client.permissionController.getGrantedPermissions()
            val now = Instant.now()
            val recent = now.minusSeconds(600)
            suspend fun <T : Record> read(type: KClass<T>, from: Instant): List<T> {
                if (HealthPermission.getReadPermission(type) !in access) return emptyList()
                return client.readRecords(ReadRecordsRequest(type, TimeRangeFilter.between(from, now),
                    ascendingOrder = false, pageSize = 500)).records
            }
            val midnight = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant()
            // Longest completed session ending today. Never replace a full night with a later nap.
            minutes = read(SleepSessionRecord::class, midnight.minusSeconds(18 * 3600)).filter {
                it.endTime >= midnight && it.endTime <= now
            }.maxOfOrNull { session ->
                val awake = session.stages.filter { it.stage in setOf(SleepSessionRecord.STAGE_TYPE_AWAKE,
                    SleepSessionRecord.STAGE_TYPE_OUT_OF_BED, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED) }
                    .sumOf { Duration.between(it.startTime, it.endTime).toMinutes() }
                (Duration.between(session.startTime, session.endTime).toMinutes() - awake).toInt()
            }?.takeIf { it in 90..960 }
            if (HealthPermission.getReadPermission(SleepSessionRecord::class) in access)
                notes += if (minutes != null) "Schlaf erkannt" else "Noch keine abgeschlossene Nacht"
            else notes += "Kein Schlafzugriff"
            if (records.drop(1).all { HealthPermission.getReadPermission(it) in access }) {
                val rest = read(RestingHeartRateRecord::class, now.minusSeconds(7 * 86400)).map { it.beatsPerMinute }.sorted()
                val pulse = read(HeartRateRecord::class, recent.minusSeconds(3600)).flatMap { it.samples }
                    .filter { it.time in recent..now }
                val steps = read(StepsRecord::class, recent.minusSeconds(600)).filter { it.endTime >= recent }
                val moving = read(ExerciseSessionRecord::class, now.minusSeconds(6 * 3600)).any { it.endTime >= now.minusSeconds(1800) }
                val covered = steps.any { it.endTime >= now.minusSeconds(300) } &&
                    pulse.any { it.time >= now.minusSeconds(180) } && pulse.any { it.time <= now.minusSeconds(300) }
                possible = covered && possibleStrain(rest.getOrNull(rest.size / 2)?.toDouble(), pulse.map { it.beatsPerMinute },
                    steps.sumOf { it.count }, moving)
                notes += if (covered) "Bewegungsdaten aktuell" else "Kein aktuelles Ruhesignal"
            }
        } else notes += "Health Connect nicht verfügbar"
    } catch (e: Exception) { notes += "Gesundheitsdaten gerade nicht verfügbar" }
    store.sense(notes.joinToString(" · "), minutes, possible, busy)
    store.refresh()
}
