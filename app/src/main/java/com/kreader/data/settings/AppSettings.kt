package com.kreader.data.settings

enum class ThemeMode { LIGHT, DARK, SYSTEM }

/** Page-turn transition. NONE behaves like an e-ink screen: instant page swap. */
enum class PageAnimation { SLIDE, COVER, NONE }

enum class OrientationMode { AUTO, PORTRAIT, LANDSCAPE }

enum class LibrarySort { RECENT, TITLE, ADDED, PROGRESS }

/** Global, app-wide preferences persisted in DataStore. */
data class AppSettings(
    val theme: ThemeMode = ThemeMode.LIGHT,
    val highContrast: Boolean = false,
    val pageAnimation: PageAnimation = PageAnimation.COVER,
    /** Duration of a page turn in milliseconds. */
    val animationSpeedMs: Int = 320,
    val tapToTurn: Boolean = true,
    /** Soft paper sound when a page is turned. */
    val pageSound: Boolean = true,
    val volumeKeysTurn: Boolean = false,
    val keepScreenOn: Boolean = true,
    /** Reader brightness, 0..1. Negative means "follow the system". */
    val brightness: Float = -1f,
    val orientation: OrientationMode = OrientationMode.AUTO,
    val showPageNumber: Boolean = true,
    // Defaults applied to newly imported books (each book then remembers its own values).
    val defaultFontScale: Float = 1.0f,
    val defaultLineSpacing: Float = 1.35f,
    val defaultMarginLevel: Int = 1,
    val defaultSerif: Boolean = true,
    val defaultCropMargins: Boolean = false,
    // Library
    val librarySort: LibrarySort = LibrarySort.RECENT,
    val libraryGrid: Boolean = true,
    /** Book that was open when the app was last closed; reopened on launch. */
    val lastReadingBookId: String? = null,
    // Annotations
    /** Marker mode: dragging over text highlights right away, with no need to press and hold first. */
    val markerMode: Boolean = false,
    /** Last marker color used (a palette key). */
    val markerColor: String = "amber",
)
