package dev.console.launcher.ui

import dev.console.launcher.R

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.console.launcher.data.PrayerConfig
import dev.console.launcher.data.Qibla
import dev.console.launcher.i18n.tr
import dev.console.launcher.ui.theme.LocalType
import dev.console.launcher.ui.theme.Palette
import kotlin.math.roundToInt

/**
 * The qibla in the expanded prayer card: a small live compass whose arrow points at the qibla
 * as the phone turns, with north marked on its ring, next to the bearing, how far to turn and
 * a calibration hint when the compass is unsure. It is only composed while the card is open,
 * so the sensors run only then (and only while home is on screen). A phone with no compass
 * gets the bearing in words instead.
 */
@Composable
internal fun QiblaCard(cfg: PrayerConfig) {
    val type = LocalType.current
    val haptics = rememberHaptics()
    val qibla = remember(cfg.lat, cfg.lng) { Qibla.bearing(cfg.lat, cfg.lng) }
    val km = remember(cfg.lat, cfg.lng) { Qibla.roundedKm(Qibla.distanceKm(cfg.lat, cfg.lng)) }
    val degrees = qibla.roundToInt().toString()
    val h = rememberHeading(cfg.lat, cfg.lng)
    val facing = h.degrees?.let { Qibla.facing(it, qibla) } == true
    // One short buzz each time the phone comes round to the qibla, as on the full screen.
    LaunchedEffect(facing) { if (facing) haptics.confirm() }

    if (h.noSensor) {
        BasicText(tr(R.string.qibla), style = type.readoutLabel)
        HudText(tr(R.string.s_0_from_north_1_km_to_makkah, degrees, km.toString()), style = type.readoutLabel)
        BasicText(
            tr(R.string.this_phone_has_no_compass_face_0_from_north, uiDigits(degrees)),
            style = type.readoutLabel.copy(color = Palette.Text),
        )
        return
    }
    val turn = h.degrees?.let { Qibla.turn(it, qibla) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Dial(
            turn = turn,
            facing = facing,
            heading = h.degrees,
            compact = true,
            modifier = Modifier
                .size(88.dp)
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = when {
                        turn == null -> tr(R.string.waiting_for_the_compass)
                        facing -> tr(R.string.facing_the_qibla)
                        turn < 0 -> tr(R.string.turn_left_0_degrees, (-turn).roundToInt().toString())
                        else -> tr(R.string.turn_right_0_degrees, turn.roundToInt().toString())
                    }
                },
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(tr(R.string.qibla), style = type.readoutLabel)
            HudText(tr(R.string.s_0_from_north_1_km_to_makkah, degrees, km.toString()), style = type.readoutLabel)
            BasicText(
                when {
                    turn == null -> tr(R.string.waiting_for_the_compass_2)
                    facing -> tr(R.string.facing_the_qibla_2)
                    turn < 0 -> uiDigits(tr(R.string.turn_left_0, (-turn).roundToInt().toString()))
                    else -> uiDigits(tr(R.string.turn_right_0, turn.roundToInt().toString()))
                },
                style = type.readout.copy(color = if (facing) Palette.Phosphor else Palette.Text),
            )
            BasicText(
                if (h.unsure) tr(R.string.compass_unsure_short) else tr(R.string.compass_hold_flat_short),
                style = type.readoutLabel.copy(color = if (h.unsure) Palette.Caution else Palette.Faint),
            )
        }
    }
}
