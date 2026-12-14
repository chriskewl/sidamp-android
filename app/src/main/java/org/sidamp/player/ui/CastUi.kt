package org.sidamp.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.sidamp.player.cast.CastHub
import org.sidamp.player.cast.CastState

/** The Cast button at the top right of Now Playing: yellow while casting. */
@Composable
internal fun CastButton(state: CastState, onClick: () -> Unit) {
    val label = when (state.phase) {
        CastState.Phase.IDLE -> "Cast"
        CastState.Phase.CONNECTING -> "Connecting to ${state.deviceName}"
        CastState.Phase.CASTING -> "Casting to ${state.deviceName}"
    }
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        if (state.phase == CastState.Phase.CONNECTING) {
            CircularProgressIndicator(Modifier.size(22.dp), color = C64Yellow, strokeWidth = 2.dp)
        } else {
            Icon(
                if (state.phase == CastState.Phase.CASTING) Icons.Default.CastConnected else Icons.Default.Cast,
                contentDescription = label,
                tint = if (state.phase == CastState.Phase.CASTING) C64Yellow else Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

/** The yellow "Playing on Living Room TV" bar above the tabs. */
@Composable
internal fun CastBar(state: CastState, onClick: () -> Unit) {
    if (!state.active) return
    val text = if (state.phase == CastState.Phase.CASTING) "Playing on ${state.deviceName}" else "Connecting to ${state.deviceName}…"
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier
            .padding(horizontal = 24.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(rs(12.dp))
            .background(C64Yellow.copy(alpha = 0.10f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Icon(Icons.Default.CastConnected, null, tint = C64Yellow, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, color = C64Yellow, fontSize = sz(14), fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/**
 * Tap Cast: pick a TV or speaker, or (while casting) the TV's volume, Stop casting and Switch device.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CastSheet(
    hub: CastHub,
    songTitle: String,
    tvScreen: org.sidamp.player.settings.TvScreen = org.sidamp.player.settings.TvScreen.ALBUM,
    onTvScreen: (org.sidamp.player.settings.TvScreen) -> Unit = {},
    lyricsC64: Boolean = true,
    onLyricsC64: (Boolean) -> Unit = {},
    onDismiss: () -> Unit
) {
    val state by hub.state.collectAsState()
    val devices by hub.discovery.devices.collectAsState()
    var switching by remember { mutableStateOf(false) }
    var choosingScreen by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF1E2030)) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 18.dp)) {
            if (state.active && choosingScreen) {
                Text("TV Screen", fontSize = sz(18), fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp))
                org.sidamp.player.settings.TvScreen.entries.forEach { t ->
                    DeviceRow(Icons.Default.Tv, t.label, t.detail, selected = t == tvScreen) {
                        onTvScreen(t)
                        choosingScreen = false
                    }
                }
            } else if (state.active && !switching) {
                Text(state.deviceName.orEmpty(), fontSize = sz(18), fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp))
                Text(
                    if (state.phase == CastState.Phase.CASTING) "Playing $songTitle" else "Connecting…",
                    fontSize = sz(13), color = ModernText2, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 14.dp)
                )
                if (hub.onSidAmpPage) {
                    DeviceRow(Icons.Default.Tv, "TV Screen", tvScreen.label, selected = false) { choosingScreen = true }
                    // The lyrics' font, on the TV and the phone alike (the same setting as the Lyrics tab's).
                    Row(
                        Modifier.padding(horizontal = 20.dp, vertical = 6.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Lyrics Font", fontSize = sz(15), fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        listOf(false to "Modern", true to "C64").forEach { (c64, label) ->
                            val on = c64 == lyricsC64
                            OutlinedButton(
                                onClick = { onLyricsC64(c64) },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = if (on) C64Yellow else Color.Transparent,
                                    contentColor = if (on) Color.Black else Color.White
                                ),
                                modifier = Modifier.padding(start = 8.dp).height(38.dp)
                            ) { Text(label, fontWeight = FontWeight.SemiBold) }
                        }
                    }
                }
                if (state.volume >= 0) {
                    var vol by remember(state.deviceName) { mutableFloatStateOf(state.volume.toFloat()) }
                    Row(Modifier.padding(horizontal = 20.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("TV Volume", fontSize = sz(15), fontWeight = FontWeight.Medium)
                        Text("${(vol * 100).toInt()}%", fontSize = sz(14), color = ModernText2)
                    }
                    Slider(
                        value = vol,
                        onValueChange = { vol = it },
                        onValueChangeFinished = { hub.setVolume(vol.toDouble()) },
                        colors = SliderDefaults.colors(thumbColor = C64Yellow, activeTrackColor = C64Yellow, inactiveTrackColor = ModernTrack),
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
                Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { hub.disconnect(); onDismiss() },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                        modifier = Modifier.weight(1f).height(44.dp)
                    ) { Text("Stop Casting", fontWeight = FontWeight.SemiBold) }
                    OutlinedButton(onClick = { switching = true }, modifier = Modifier.weight(1f).height(44.dp)) {
                        Text("Switch Device", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }
                Text(
                    "Stop casting brings the song back to this phone at the same spot.",
                    fontSize = sz(13), color = ModernText2, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                )
            } else {
                Text("Cast To", fontSize = sz(18), fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp))
                DeviceRow(Icons.Default.PhoneAndroid, "This Phone", "Speaker or headphones", selected = !state.active) {
                    if (state.active) hub.disconnect()
                    onDismiss()
                }
                devices.forEach { d ->
                    DeviceRow(
                        if (d.isSpeaker) Icons.Default.Speaker else Icons.Default.Tv,
                        d.name, d.model.ifBlank { "Cast device" },
                        selected = state.active && state.deviceName == d.name
                    ) {
                        hub.connect(d)
                        onDismiss()
                    }
                }
                if (devices.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = ModernText2, strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Looking for TVs and speakers on your Wi-Fi…", fontSize = sz(14), color = ModernText2)
                    }
                }
                Text(
                    "SIDAmp plays the song on this phone and sends the sound to the TV or speaker over your Wi-Fi. Nothing leaves your home network.",
                    fontSize = sz(13), lineHeight = lh(19), color = ModernText2,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun DeviceRow(icon: androidx.compose.ui.graphics.vector.ImageVector, name: String, sub: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(40.dp).clip(CircleShape).background(if (selected) C64Yellow.copy(alpha = 0.15f) else Color(0x14FFFFFF))
        ) { Icon(icon, null, tint = if (selected) C64Yellow else Color.White, modifier = Modifier.size(22.dp)) }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = sz(16), fontWeight = FontWeight.Medium, color = if (selected) C64Yellow else Color.White, maxLines = 1)
            Text(sub, fontSize = sz(13), color = ModernText2, maxLines = 1)
        }
        if (selected) Icon(Icons.Default.Check, null, tint = C64Yellow, modifier = Modifier.size(22.dp))
    }
}
