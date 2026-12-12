package com.kreader.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val theme = stringPreferencesKey("theme")
        val highContrast = booleanPreferencesKey("high_contrast")
        val pageAnimation = stringPreferencesKey("page_animation")
        val animationSpeed = intPreferencesKey("animation_speed")
        val tapToTurn = booleanPreferencesKey("tap_to_turn")
        val pageSound = booleanPreferencesKey("page_sound")
        val volumeKeys = booleanPreferencesKey("volume_keys")
        val keepScreenOn = booleanPreferencesKey("keep_screen_on")
        val brightness = floatPreferencesKey("brightness")
        val orientation = stringPreferencesKey("orientation")
        val showPageNumber = booleanPreferencesKey("show_page_number")
        val fontScale = floatPreferencesKey("default_font_scale")
        val lineSpacing = floatPreferencesKey("default_line_spacing")
        val marginLevel = intPreferencesKey("default_margin_level")
        val serif = booleanPreferencesKey("default_serif")
        val cropMargins = booleanPreferencesKey("default_crop_margins")
        val librarySort = stringPreferencesKey("library_sort")
        val libraryGrid = booleanPreferencesKey("library_grid")
        val lastReadingBook = stringPreferencesKey("last_reading_book")
        val markerMode = booleanPreferencesKey("marker_mode")
        val markerColor = stringPreferencesKey("marker_color")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        val d = AppSettings()
        AppSettings(
            theme = enumOr(p[Keys.theme], d.theme),
            highContrast = p[Keys.highContrast] ?: d.highContrast,
            pageAnimation = enumOr(p[Keys.pageAnimation], d.pageAnimation),
            animationSpeedMs = p[Keys.animationSpeed] ?: d.animationSpeedMs,
            tapToTurn = p[Keys.tapToTurn] ?: d.tapToTurn,
            pageSound = p[Keys.pageSound] ?: d.pageSound,
            volumeKeysTurn = p[Keys.volumeKeys] ?: d.volumeKeysTurn,
            keepScreenOn = p[Keys.keepScreenOn] ?: d.keepScreenOn,
            brightness = p[Keys.brightness] ?: d.brightness,
            orientation = enumOr(p[Keys.orientation], d.orientation),
            showPageNumber = p[Keys.showPageNumber] ?: d.showPageNumber,
            defaultFontScale = p[Keys.fontScale] ?: d.defaultFontScale,
            defaultLineSpacing = p[Keys.lineSpacing] ?: d.defaultLineSpacing,
            defaultMarginLevel = p[Keys.marginLevel] ?: d.defaultMarginLevel,
            defaultSerif = p[Keys.serif] ?: d.defaultSerif,
            defaultCropMargins = p[Keys.cropMargins] ?: d.defaultCropMargins,
            librarySort = enumOr(p[Keys.librarySort], d.librarySort),
            libraryGrid = p[Keys.libraryGrid] ?: d.libraryGrid,
            lastReadingBookId = p[Keys.lastReadingBook],
            markerMode = p[Keys.markerMode] ?: d.markerMode,
            markerColor = p[Keys.markerColor] ?: d.markerColor,
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setTheme(v: ThemeMode) = put(Keys.theme, v.name)
    suspend fun setHighContrast(v: Boolean) = put(Keys.highContrast, v)
    suspend fun setPageAnimation(v: PageAnimation) = put(Keys.pageAnimation, v.name)
    suspend fun setAnimationSpeed(v: Int) = put(Keys.animationSpeed, v)
    suspend fun setTapToTurn(v: Boolean) = put(Keys.tapToTurn, v)
    suspend fun setPageSound(v: Boolean) = put(Keys.pageSound, v)
    suspend fun setVolumeKeysTurn(v: Boolean) = put(Keys.volumeKeys, v)
    suspend fun setKeepScreenOn(v: Boolean) = put(Keys.keepScreenOn, v)
    suspend fun setBrightness(v: Float) = put(Keys.brightness, v)
    suspend fun setOrientation(v: OrientationMode) = put(Keys.orientation, v.name)
    suspend fun setShowPageNumber(v: Boolean) = put(Keys.showPageNumber, v)
    suspend fun setDefaultFontScale(v: Float) = put(Keys.fontScale, v)
    suspend fun setDefaultLineSpacing(v: Float) = put(Keys.lineSpacing, v)
    suspend fun setDefaultMarginLevel(v: Int) = put(Keys.marginLevel, v)
    suspend fun setDefaultSerif(v: Boolean) = put(Keys.serif, v)
    suspend fun setDefaultCropMargins(v: Boolean) = put(Keys.cropMargins, v)
    suspend fun setLibrarySort(v: LibrarySort) = put(Keys.librarySort, v.name)
    suspend fun setLibraryGrid(v: Boolean) = put(Keys.libraryGrid, v)
    suspend fun setMarkerMode(v: Boolean) = put(Keys.markerMode, v)
    suspend fun setMarkerColor(v: String) = put(Keys.markerColor, v)

    suspend fun setLastReadingBook(id: String?) {
        context.dataStore.edit { p ->
            if (id == null) p.remove(Keys.lastReadingBook) else p[Keys.lastReadingBook] = id
        }
    }

    private suspend fun <T> put(key: Preferences.Key<T>, value: T) {
        context.dataStore.edit { it[key] = value }
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        name?.let { runCatching { enumValueOf<E>(it) }.getOrNull() } ?: default
}
