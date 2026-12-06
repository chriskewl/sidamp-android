package org.sidamp.player.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.sidAmpDataStore: DataStore<Preferences> by preferencesDataStore(name = "sidamp_settings")

enum class SidModel(val label: String, val subtitle: String) {
    MOS_6581(
        "MOS 6581 (Classic C64)",
        "Warm nonlinear S-curve analog filter, rich saturation & vintage combined waveforms"
    ),
    MOS_8580(
        "MOS 8580 (C64C / C128D)",
        "Crisp exponential filter curve, clean headroom & strong combined waveforms"
    )
}

enum class ClockPreference(val label: String) {
    AUTO_NTSC("Auto (.SAX header, fallback 60 Hz NTSC)"),
    AUTO_PAL("Auto (.SAX header, fallback 50 Hz PAL)"),
    FORCE_NTSC("Force 60 Hz NTSC"),
    FORCE_PAL("Force 50 Hz PAL")
}

enum class LyricStyle(val label: String) {
    HIGHLIGHT("Highlight (Yellow Active Line)"),
    MARKERS("Markers (> Song Colors <)"),
    REVERSE("Reverse Bar (C64 RVS Style)")
}

data class SidAmpConfig(
    val sidModel: SidModel = SidModel.MOS_8580,
    val clockPreference: ClockPreference = ClockPreference.AUTO_NTSC,
    val stereoSeparation: Float = 0.75f, // 0f = mono mix, 1f = hard L/R pan
    val monoMirrorSecondSid: Boolean = true,
    val gaplessPlayback: Boolean = true,
    val lyricStyle: LyricStyle = LyricStyle.HIGHLIGHT,
    val favorites: Set<String> = emptySet(),
    val savedTreeUris: Set<String> = emptySet()
)

class PlayerPreferences(private val context: Context) {
    companion object {
        private val KEY_SID_MODEL = stringPreferencesKey("sid_model")
        private val KEY_CLOCK_PREF = stringPreferencesKey("clock_pref")
        private val KEY_STEREO_SEP = floatPreferencesKey("stereo_separation")
        private val KEY_MONO_MIRROR = booleanPreferencesKey("mono_mirror")
        private val KEY_GAPLESS = booleanPreferencesKey("gapless")
        private val KEY_LYRIC_STYLE = stringPreferencesKey("lyric_style")
        private val KEY_FAVORITES = stringSetPreferencesKey("favorites")
        private val KEY_SAVED_TREES = stringSetPreferencesKey("saved_trees")
    }

    val configFlow: Flow<SidAmpConfig> = context.sidAmpDataStore.data.map { prefs ->
        SidAmpConfig(
            sidModel = runCatching {
                SidModel.valueOf(prefs[KEY_SID_MODEL] ?: SidModel.MOS_6581.name)
            }.getOrDefault(SidModel.MOS_6581),
            clockPreference = runCatching {
                ClockPreference.valueOf(prefs[KEY_CLOCK_PREF] ?: ClockPreference.AUTO_NTSC.name)
            }.getOrDefault(ClockPreference.AUTO_NTSC),
            stereoSeparation = (prefs[KEY_STEREO_SEP] ?: 0.75f).coerceIn(0f, 1f),
            monoMirrorSecondSid = prefs[KEY_MONO_MIRROR] ?: true,
            gaplessPlayback = prefs[KEY_GAPLESS] ?: true,
            lyricStyle = runCatching {
                LyricStyle.valueOf(prefs[KEY_LYRIC_STYLE] ?: LyricStyle.HIGHLIGHT.name)
            }.getOrDefault(LyricStyle.HIGHLIGHT),
            favorites = prefs[KEY_FAVORITES] ?: emptySet(),
            savedTreeUris = prefs[KEY_SAVED_TREES] ?: emptySet()
        )
    }

    suspend fun setSidModel(model: SidModel) {
        context.sidAmpDataStore.edit { it[KEY_SID_MODEL] = model.name }
    }

    suspend fun setClockPreference(pref: ClockPreference) {
        context.sidAmpDataStore.edit { it[KEY_CLOCK_PREF] = pref.name }
    }

    suspend fun setStereoSeparation(sep: Float) {
        context.sidAmpDataStore.edit { it[KEY_STEREO_SEP] = sep.coerceIn(0f, 1f) }
    }

    suspend fun setMonoMirror(enabled: Boolean) {
        context.sidAmpDataStore.edit { it[KEY_MONO_MIRROR] = enabled }
    }

    suspend fun setGapless(enabled: Boolean) {
        context.sidAmpDataStore.edit { it[KEY_GAPLESS] = enabled }
    }

    suspend fun setLyricStyle(style: LyricStyle) {
        context.sidAmpDataStore.edit { it[KEY_LYRIC_STYLE] = style.name }
    }

    suspend fun toggleFavorite(mediaId: String) {
        context.sidAmpDataStore.edit { prefs ->
            val cur = prefs[KEY_FAVORITES]?.toMutableSet() ?: mutableSetOf()
            if (!cur.add(mediaId)) cur.remove(mediaId)
            prefs[KEY_FAVORITES] = cur
        }
    }

    suspend fun addSavedTreeUri(uriString: String) {
        context.sidAmpDataStore.edit { prefs ->
            val cur = prefs[KEY_SAVED_TREES]?.toMutableSet() ?: mutableSetOf()
            cur.add(uriString)
            prefs[KEY_SAVED_TREES] = cur
        }
    }
}
