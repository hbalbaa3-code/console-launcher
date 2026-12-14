package dev.console.launcher.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.MutableStateFlow
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

@Immutable
data class BatteryReading(
    val percent: Int,
    val charging: Boolean,
    val full: Boolean,
    /** Plugged in but not charging: One UI's Protect battery holding it at 85%, or a hot battery. */
    val held: Boolean = false,
)

/** Internal storage. [totalBytes] is the advertised size (128 GB), as Settings shows it. */
@Immutable
data class StorageReading(val freeBytes: Long, val totalBytes: Long) {
    val usedFraction: Float get() = if (totalBytes <= 0L) 0f else (1f - freeBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
    val freeGb: Float get() = freeBytes / 1e9f
    /** Under 10% or under 2 GB: apps start failing to update. */
    val low: Boolean get() = totalBytes > 0 && (freeBytes < totalBytes / 10 || freeBytes < 2_000_000_000L)
}

enum class NetKind(val label: String) { WIFI("WIFI"), CELL("CELL"), ETH("ETH"), VPN("VPN"), OTHER("LINK"), NONE("NONE") }

@Immutable
data class NetReading(val kind: NetKind, val validated: Boolean, val metered: Boolean, val vpn: Boolean = false)

/**
 * Live device readouts. Battery and network are push-based (broadcast / network callback).
 * Storage has no change callback: it's read when collection starts (each time home becomes
 * visible) and then every 5 minutes, and only while someone is collecting — the UI collects with
 * collectAsStateWithLifecycle, so nothing runs while home is hidden or the screen is off.
 */
class TelemetrySource(context: Context) {
    private val ctx = context.applicationContext
    private val cm = ctx.getSystemService(ConnectivityManager::class.java)

    fun battery(): Flow<BatteryReading> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                trySend(parseBattery(intent))
            }
        }
        val sticky = ContextCompat.registerReceiver(
            ctx, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        sticky?.let { trySend(parseBattery(it)) }
        awaitClose { ctx.unregisterReceiver(receiver) }
    }.distinctUntilChanged()

    private fun parseBattery(i: Intent): BatteryReading {
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        return BatteryReading(
            percent = if (level < 0) 0 else level * 100 / scale,
            charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                (plugged != 0 && status != BatteryManager.BATTERY_STATUS_FULL && status != BatteryManager.BATTERY_STATUS_NOT_CHARGING),
            full = status == BatteryManager.BATTERY_STATUS_FULL,
            held = plugged != 0 && status == BatteryManager.BATTERY_STATUS_NOT_CHARGING,
        )
    }

    fun network(): Flow<NetReading> = callbackFlow {
        fun read(caps: NetworkCapabilities?): NetReading {
            if (caps == null) return NetReading(NetKind.NONE, validated = false, metered = false)
            // Physical link first: a VPN rides on Wi-Fi/cellular and is shown as a flag.
            val kind = when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetKind.WIFI
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetKind.CELL
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetKind.ETH
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> NetKind.VPN
                else -> NetKind.OTHER
            }
            return NetReading(
                kind = kind,
                validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
                vpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
            )
        }

        /** What's active now, ignoring a network that has just been reported lost. */
        fun current(lost: Network? = null): NetReading {
            val active = cm.activeNetwork?.takeIf { it != lost }
            return read(active?.let { cm.getNetworkCapabilities(it) })
        }

        trySend(current())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                trySend(read(caps))
            }

            override fun onLost(network: Network) {
                // Wi-Fi → cellular hand-over can report the loss after the new default is up.
                trySend(current(lost = network))
            }
        }
        cm.registerDefaultNetworkCallback(callback)
        awaitClose { cm.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()

    private val storagePoke = MutableStateFlow(0)

    /**
     * One reading now (disk I/O: call off the main thread). StorageStatsManager gives the same
     * numbers as Settings → Storage and needs no permission; StatFs on /data is the fallback.
     */
    fun readStorage(): StorageReading = runCatching {
        val ssm = ctx.getSystemService(android.app.usage.StorageStatsManager::class.java)
        val uuid = android.os.storage.StorageManager.UUID_DEFAULT
        StorageReading(ssm.getFreeBytes(uuid), ssm.getTotalBytes(uuid))
    }.getOrElse {
        val fs = android.os.StatFs(android.os.Environment.getDataDirectory().path)
        StorageReading(fs.availableBytes, fs.totalBytes)
    }

    /** Makes collectors re-sample immediately (and restart their 5-minute cadence). */
    fun pokeStorage() { storagePoke.value++ }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun storage(): Flow<StorageReading> = storagePoke.flatMapLatest {
        flow {
            while (true) {
                emit(readStorage())
                delay(5 * 60_000L)
            }
        }
    }.flowOn(kotlinx.coroutines.Dispatchers.IO).distinctUntilChanged { a, b ->
        // Ignore churn under 100 MB so the cell doesn't recompose for cache noise.
        a.totalBytes == b.totalBytes && kotlin.math.abs(a.freeBytes - b.freeBytes) < 100_000_000L
    }
}
