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
    AUTO_NTSC("Auto (.SAX header, fallback NTSC 1.023 MHz)"),
    AUTO_PAL("Auto (.SAX header, fallback PAL 0.985 MHz)"),
    FORCE_NTSC("Force NTSC Crystal (60 Hz / 1,022,727 Hz)"),
    FORCE_PAL("Force PAL Crystal (60 Hz CIA / 985,248 Hz)")
}

enum class GapKillerMode(val label: String, val subtitle: String, val postTailSeconds: Double) {
    SMART_STRICT(
        "Strict Gapless (0.0s)",
        "Waits for final note envelope & filter tail to decay, then advances immediately",
        0.0
    ),
    NATURAL_1S(
        "Natural (+1.0s)",
        "Lets the last note finish ringing out completely, plus a 1-second album pause",
        1.0
    ),
    RELAXED_2S(
        "Relaxed (+2.0s)",
        "Lets the last note finish ringing out completely, plus a 2-second breather",
        2.0
    ),
    OFF_FULL_HLT(
        "Off (Play Full HLT)",
        "Disables gap killer and plays every trailing score rest until HLT",
        -1.0
    )
}

enum class LyricFontMode(val label: String) {
    C64("C64 (PETSCII 40-Column)"),
    MODERN("Modern")
}

enum class LyricColorMode(val label: String) {
    MONOCHROME_WHITE("Monochrome (White)"),
    ORIGINAL_C64("Original C64 Colors")
}

enum class LyricStyle(val label: String) {
    HIGHLIGHT("Highlight (Yellow Active Line)"),
    MARKERS("Markers (> Song Colors <)"),
    REVERSE("Reverse Bar (C64 RVS Style)")
}

data class SidAmpConfig(
    val sidModel: SidModel = SidModel.MOS_8580,
    val clockPreference: ClockPreference = ClockPreference.AUTO_NTSC,
    val stereoSeparation: Float = 0.75f,
    val monoMirrorSecondSid: Boolean = true,
    val gapKillerMode: GapKillerMode = GapKillerMode.NATURAL_1S,
    val lyricFontMode: LyricFontMode = LyricFontMode.C64,
    val lyricColorMode: LyricColorMode = LyricColorMode.MONOCHROME_WHITE,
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
        private val KEY_GAP_MODE = stringPreferencesKey("gap_killer_mode")
        private val KEY_LEGACY_GAPLESS = booleanPreferencesKey("gapless")
        private val KEY_LYRIC_FONT = stringPreferencesKey("lyric_font_mode")
        private val KEY_LYRIC_COLOR = stringPreferencesKey("lyric_color_mode")
        private val KEY_LYRIC_STYLE = stringPreferencesKey("lyric_style")
        private val KEY_FAVORITES = stringSetPreferencesKey("favorites")
        private val KEY_SAVED_TREES = stringSetPreferencesKey("saved_trees")
    }

    val configFlow: Flow<SidAmpConfig> = context.sidAmpDataStore.data.map { prefs ->
        val defaultGap = if (prefs[KEY_LEGACY_GAPLESS] == false) {
            GapKillerMode.OFF_FULL_HLT
        } else {
            GapKillerMode.NATURAL_1S
        }
        SidAmpConfig(
            sidModel = runCatching {
                SidModel.valueOf(prefs[KEY_SID_MODEL] ?: SidModel.MOS_8580.name)
            }.getOrDefault(SidModel.MOS_8580),
            clockPreference = runCatching {
                ClockPreference.valueOf(prefs[KEY_CLOCK_PREF] ?: ClockPreference.AUTO_NTSC.name)
            }.getOrDefault(ClockPreference.AUTO_NTSC),
            stereoSeparation = (prefs[KEY_STEREO_SEP] ?: 0.75f).coerceIn(0f, 1f),
            monoMirrorSecondSid = prefs[KEY_MONO_MIRROR] ?: true,
            gapKillerMode = runCatching {
                prefs[KEY_GAP_MODE]?.let { GapKillerMode.valueOf(it) } ?: defaultGap
            }.getOrDefault(GapKillerMode.NATURAL_1S),
            lyricFontMode = runCatching {
                LyricFontMode.valueOf(prefs[KEY_LYRIC_FONT] ?: LyricFontMode.C64.name)
            }.getOrDefault(LyricFontMode.C64),
            lyricColorMode = runCatching {
                LyricColorMode.valueOf(prefs[KEY_LYRIC_COLOR] ?: LyricColorMode.MONOCHROME_WHITE.name)
            }.getOrDefault(LyricColorMode.MONOCHROME_WHITE),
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

    suspend fun setGapKillerMode(mode: GapKillerMode) {
        context.sidAmpDataStore.edit { it[KEY_GAP_MODE] = mode.name }
    }

    suspend fun setLyricFontMode(mode: LyricFontMode) {
        context.sidAmpDataStore.edit { it[KEY_LYRIC_FONT] = mode.name }
    }

    suspend fun setLyricColorMode(mode: LyricColorMode) {
        context.sidAmpDataStore.edit { it[KEY_LYRIC_COLOR] = mode.name }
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
