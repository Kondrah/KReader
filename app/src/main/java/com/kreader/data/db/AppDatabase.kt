package com.kreader.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [BookEntity::class, BookmarkEntity::class, HighlightEntity::class, NoteEntity::class],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun highlightDao(): HighlightDao
    abstract fun noteDao(): NoteDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "kreader.db")
                .addMigrations(MIGRATION_1_2)
                .build()

        /** Adds highlights and notes; existing bookmarks become favorite pages, untouched. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `bookmarks` ADD COLUMN `comment` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `bookmarks` ADD COLUMN `section` TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `highlights` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `bookId` TEXT NOT NULL, " +
                        "`kind` TEXT NOT NULL DEFAULT 'highlight', `color` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                        ANCHOR_COLUMNS +
                        "FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_highlights_bookId` ON `highlights` (`bookId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_highlights_bookId_chapter` ON `highlights` (`bookId`, `chapter`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `notes` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `bookId` TEXT NOT NULL, " +
                        "`highlightId` INTEGER, `title` TEXT NOT NULL DEFAULT '', `body` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                        ANCHOR_COLUMNS +
                        "FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                        "FOREIGN KEY(`highlightId`) REFERENCES `highlights`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_notes_bookId` ON `notes` (`bookId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_notes_highlightId` ON `notes` (`highlightId`)")
            }
        }

        private const val ANCHOR_COLUMNS =
            "`chapter` INTEGER NOT NULL, `chapterRef` TEXT NOT NULL DEFAULT '', `section` TEXT NOT NULL DEFAULT '', " +
                "`startOffset` INTEGER NOT NULL, `endOffset` INTEGER NOT NULL, `quote` TEXT NOT NULL DEFAULT '', " +
                "`prefix` TEXT NOT NULL DEFAULT '', `suffix` TEXT NOT NULL DEFAULT '', `pageHint` INTEGER NOT NULL, " +
                "`rects` TEXT NOT NULL DEFAULT '', "
    }
}
