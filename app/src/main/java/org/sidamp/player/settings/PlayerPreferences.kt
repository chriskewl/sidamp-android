package org.sidamp.player.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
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
    REVERSE("Reverse Bar (C64 RVS Style)"),
    LARGER("Larger (Bigger Active Line)");

    /** Lines already sung turn grey (Highlight and Larger). */
    val dimsPast: Boolean get() = this == HIGHLIGHT || this == LARGER
}

/** The app's look: Modern (default) or Retro (C64 font, square corners, the C64 edition's PETSCII buttons). */
/** What the TV shows while casting to the SIDAmp TV page (design canvas page "Casting"). */
enum class TvScreen(val key: String, val label: String, val detail: String) {
    ALBUM("album", "Album and title", "Cover, title, artist and the SID credit"),
    PICTURE("picture", "Picture", "The whole picture, sharp; the cover for songs without one"),
    PICTURE_LYRICS("piclyrics", "Picture and lyrics", "The picture with the words under it, Sidplayer style; the title card for songs without one"),
    TITLE_CARD("card", "Title card", "The .MUS title card, large"),
    CARD_LYRICS("cardlyrics", "Title card and lyrics", "The title card with the words underneath, in time"),
    BIG_LYRICS("lyrics", "Big lyrics", "The words large, the sung line in your lyric style"),
    SCREENSAVER("screensaver", "Screensaver", "Only the title card, jumping to a new spot")
}

enum class AppTheme(val label: String) {
    MODERN("Modern"),
    RETRO("Retro")
}

/** How song titles and artists written in capitals are shown (display only; files are never changed). */
/** The album art Android Auto and the lock screen get. */
enum class CarCover(val label: String) {
    PICTURE("Picture"),
    TITLE_CARD("Title card"),
    BOTH("Both")
}

/** What a song without a picture shows there. */
enum class NoPictureCover(val label: String) {
    C64_COVER("C64 cover"),
    TITLE_CARD("Title card")
}

enum class SongNameStyle(val label: String) {
    TITLE_CASE("Title Case"),
    AS_WRITTEN("As written")
}

data class SidAmpConfig(
    val sidModel: SidModel = SidModel.MOS_8580,
    val clockPreference: ClockPreference = ClockPreference.AUTO_NTSC,
    val stereoSeparation: Float = 0.75f,
    /** SIDAmp's own volume, 0-100, apart from the phone's. */
    val masterVolume: Int = 75,
    val monoMirrorSecondSid: Boolean = true,
    /** Casting to TVs and speakers: off by default (no Cast button and no network use while off). */
    val castingEnabled: Boolean = false,
    val tvScreen: TvScreen = TvScreen.ALBUM,
    /** The screensaver's title card at twice the size. */
    val screensaverDouble: Boolean = false,
    val gapKillerMode: GapKillerMode = GapKillerMode.NATURAL_1S,
    val lyricFontMode: LyricFontMode = LyricFontMode.C64,
    val lyricColorMode: LyricColorMode = LyricColorMode.MONOCHROME_WHITE,
    val lyricStyle: LyricStyle = LyricStyle.HIGHLIGHT,
    val songNameStyle: SongNameStyle = SongNameStyle.TITLE_CASE,
    val carCover: CarCover = CarCover.PICTURE,
    val noPictureCover: NoPictureCover = NoPictureCover.C64_COVER,
    val appTheme: AppTheme = AppTheme.MODERN,
    val favorites: Set<String> = emptySet(),
    val savedTreeUris: Set<String> = emptySet()
)

class PlayerPreferences(private val context: Context) {
    companion object {
        private val KEY_SID_MODEL = stringPreferencesKey("sid_model")
        private val KEY_CLOCK_PREF = stringPreferencesKey("clock_pref")
        private val KEY_STEREO_SEP = floatPreferencesKey("stereo_separation")
        private val KEY_MASTER_VOLUME = intPreferencesKey("master_volume")
        private val KEY_MONO_MIRROR = booleanPreferencesKey("mono_mirror")
        private val KEY_CASTING = booleanPreferencesKey("casting_enabled")
        private val KEY_TV_SCREEN = stringPreferencesKey("tv_screen")
        private val KEY_SAVER_DOUBLE = booleanPreferencesKey("screensaver_double")
        private val KEY_GAP_MODE = stringPreferencesKey("gap_killer_mode")
        private val KEY_LEGACY_GAPLESS = booleanPreferencesKey("gapless")
        private val KEY_LYRIC_FONT = stringPreferencesKey("lyric_font_mode")
        private val KEY_LYRIC_COLOR = stringPreferencesKey("lyric_color_mode")
        private val KEY_LYRIC_STYLE = stringPreferencesKey("lyric_style")
        private val KEY_SONG_NAMES = stringPreferencesKey("song_name_style")
        private val KEY_CAR_COVER = stringPreferencesKey("car_cover")
        private val KEY_NO_PICTURE = stringPreferencesKey("no_picture_cover")
        private val KEY_APP_THEME = stringPreferencesKey("app_theme")
        private val KEY_FAVORITES = stringSetPreferencesKey("favorites")
        private val KEY_SAVED_TREES = stringSetPreferencesKey("saved_trees")
        private val KEY_SAVED_FILES = stringSetPreferencesKey("saved_files")
        private val KEY_RESUME_ID = stringPreferencesKey("resume_media_id")
        private val KEY_RESUME_POS = longPreferencesKey("resume_position_ms")
        private val KEY_RESUME_QUEUE = stringPreferencesKey("resume_queue")
        private val KEY_RESUME_SHUFFLE = booleanPreferencesKey("resume_shuffle")
        private val KEY_RESUME_REPEAT = intPreferencesKey("resume_repeat")
        private const val REPEAT_ALL = 2 // Player.REPEAT_MODE_ALL
    }

    /**
     * Where the listener left off. [queueIds] null means "the whole library, in library order";
     * otherwise the exact queue (for example a favorites-only queue).
     */
    data class ResumeState(
        val mediaId: String?,
        val positionMs: Long,
        val queueIds: List<String>?,
        val shuffle: Boolean,
        val repeatMode: Int
    )

    suspend fun readResume(): ResumeState {
        val prefs = context.sidAmpDataStore.data.first()
        return ResumeState(
            mediaId = prefs[KEY_RESUME_ID],
            positionMs = (prefs[KEY_RESUME_POS] ?: 0L).coerceAtLeast(0L),
            queueIds = prefs[KEY_RESUME_QUEUE]?.takeIf { it.isNotEmpty() }?.split('\n'),
            shuffle = prefs[KEY_RESUME_SHUFFLE] ?: false,
            repeatMode = prefs[KEY_RESUME_REPEAT] ?: REPEAT_ALL
        )
    }

    suspend fun saveResume(state: ResumeState) {
        context.sidAmpDataStore.edit { prefs ->
            if (state.mediaId != null) prefs[KEY_RESUME_ID] = state.mediaId else prefs.remove(KEY_RESUME_ID)
            prefs[KEY_RESUME_POS] = state.positionMs.coerceAtLeast(0L)
            prefs[KEY_RESUME_QUEUE] = state.queueIds?.joinToString("\n") ?: ""
            prefs[KEY_RESUME_SHUFFLE] = state.shuffle
            prefs[KEY_RESUME_REPEAT] = state.repeatMode
        }
    }

    suspend fun readSavedFileUris(): Set<String> =
        context.sidAmpDataStore.data.first()[KEY_SAVED_FILES] ?: emptySet()

    suspend fun addSavedFileUri(uriString: String) {
        context.sidAmpDataStore.edit { prefs ->
            val cur = prefs[KEY_SAVED_FILES]?.toMutableSet() ?: mutableSetOf()
            cur.add(uriString)
            prefs[KEY_SAVED_FILES] = cur
        }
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
            masterVolume = (prefs[KEY_MASTER_VOLUME] ?: 75).coerceIn(0, 100),
            monoMirrorSecondSid = prefs[KEY_MONO_MIRROR] ?: true,
            castingEnabled = prefs[KEY_CASTING] ?: false,
            tvScreen = TvScreen.entries.firstOrNull { it.key == prefs[KEY_TV_SCREEN] } ?: TvScreen.ALBUM,
            screensaverDouble = prefs[KEY_SAVER_DOUBLE] ?: false,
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
            songNameStyle = runCatching {
                SongNameStyle.valueOf(prefs[KEY_SONG_NAMES] ?: SongNameStyle.TITLE_CASE.name)
            }.getOrDefault(SongNameStyle.TITLE_CASE),
            carCover = runCatching {
                CarCover.valueOf(prefs[KEY_CAR_COVER] ?: CarCover.PICTURE.name)
            }.getOrDefault(CarCover.PICTURE),
            noPictureCover = runCatching {
                NoPictureCover.valueOf(prefs[KEY_NO_PICTURE] ?: NoPictureCover.C64_COVER.name)
            }.getOrDefault(NoPictureCover.C64_COVER),
            appTheme = runCatching {
                AppTheme.valueOf(prefs[KEY_APP_THEME] ?: AppTheme.MODERN.name)
            }.getOrDefault(AppTheme.MODERN),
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

    suspend fun setMasterVolume(volume: Int) {
        context.sidAmpDataStore.edit { it[KEY_MASTER_VOLUME] = volume.coerceIn(0, 100) }
    }

    suspend fun setStereoSeparation(sep: Float) {
        context.sidAmpDataStore.edit { it[KEY_STEREO_SEP] = sep.coerceIn(0f, 1f) }
    }

    suspend fun setTvScreen(screen: TvScreen) {
        context.sidAmpDataStore.edit { it[KEY_TV_SCREEN] = screen.key }
    }

    suspend fun setScreensaverDouble(double: Boolean) {
        context.sidAmpDataStore.edit { it[KEY_SAVER_DOUBLE] = double }
    }

    suspend fun setCastingEnabled(enabled: Boolean) {
        context.sidAmpDataStore.edit { it[KEY_CASTING] = enabled }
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

    suspend fun setAppTheme(theme: AppTheme) {
        context.sidAmpDataStore.edit { it[KEY_APP_THEME] = theme.name }
    }

    suspend fun setCarCover(value: CarCover) {
        context.sidAmpDataStore.edit { it[KEY_CAR_COVER] = value.name }
    }

    suspend fun setNoPictureCover(value: NoPictureCover) {
        context.sidAmpDataStore.edit { it[KEY_NO_PICTURE] = value.name }
    }

    suspend fun setSongNameStyle(style: SongNameStyle) {
        context.sidAmpDataStore.edit { it[KEY_SONG_NAMES] = style.name }
    }

    suspend fun toggleFavorite(mediaId: String) {
        context.sidAmpDataStore.edit { prefs ->
            val cur = prefs[KEY_FAVORITES]?.toMutableSet() ?: mutableSetOf()
            if (!cur.add(mediaId)) cur.remove(mediaId)
            prefs[KEY_FAVORITES] = cur
        }
    }

    suspend fun removeSavedTreeUri(uriString: String) {
        context.sidAmpDataStore.edit { prefs ->
            prefs[KEY_SAVED_TREES] = (prefs[KEY_SAVED_TREES] ?: emptySet()) - uriString
        }
    }

    suspend fun removeSavedFileUri(uriString: String) {
        context.sidAmpDataStore.edit { prefs ->
            prefs[KEY_SAVED_FILES] = (prefs[KEY_SAVED_FILES] ?: emptySet()) - uriString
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
