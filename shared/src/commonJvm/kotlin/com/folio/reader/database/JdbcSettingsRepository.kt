package com.folio.reader.database

import com.folio.reader.settings.BookReaderSettings
import com.folio.reader.settings.ReaderSettings
import com.folio.reader.settings.migrateMaterialBackground
import kotlinx.datetime.Clock
import kotlinx.serialization.json.Json
import java.sql.Connection
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged

private val settingsJson = Json { ignoreUnknownKeys = true }

/**
 * JDBC settings repository, split out of JdbcRepositories.kt (§6). The global
 * row is read and written under the database's single write mutex; the merge
 * path additionally performs read + transform + write on one connection so it
 * is atomic against every other local writer.
 */
class JdbcSettingsRepository(
    private val db: Database,
    private val newInstallDefaults: ReaderSettings = ReaderSettings(),
) : SettingsRepository {
    override fun observeReadingExperience() = db.settingsDataRevision.map { getGlobalSettings().readingExperience }.distinctUntilChanged()
    companion object {
        private const val KEY_GLOBAL = "global_reader_settings"
        private fun keyForBook(bookId: String) = Database.bookSettingsKey(bookId)
    }

    override suspend fun getGlobalSettings(): ReaderSettings =
        decodeGlobal(db.getSettings(KEY_GLOBAL))

    override suspend fun saveGlobalSettings(settings: ReaderSettings, emitSyncEvent: Boolean) {
        val encoded = settingsJson.encodeToString(ReaderSettings.serializer(), settings.migrateMaterialBackground())
        db.setSettings(KEY_GLOBAL, encoded)
        if (emitSyncEvent) {
            db.onEntityChanged?.invoke("settings", "global", "UPSERT", encoded)
        }
    }

    override suspend fun mergeGlobalSettings(
        emitSyncEvent: Boolean,
        transform: (ReaderSettings) -> ReaderSettings,
    ): ReaderSettings = db.withConnection { conn ->
        val current = readGlobal(conn)
        val merged = transform(current).migrateMaterialBackground()
        if (merged != current) {
            val encoded = settingsJson.encodeToString(ReaderSettings.serializer(), merged)
            conn.prepareStatement("INSERT OR REPLACE INTO settings (key, value, updated_at) VALUES (?, ?, ?)").use { stmt ->
                stmt.setString(1, KEY_GLOBAL)
                stmt.setString(2, encoded)
                stmt.setLong(3, Clock.System.now().toEpochMilliseconds())
                stmt.executeUpdate()
            }
            if (emitSyncEvent) {
                db.onEntityChanged?.invoke("settings", "global", "UPSERT", encoded)
            }
            db.settingsDataRevision.value += 1
        }
        merged
    }

    private fun readGlobal(conn: Connection): ReaderSettings = decodeGlobal(
        conn.prepareStatement("SELECT value FROM settings WHERE key = ?").use { stmt ->
            stmt.setString(1, KEY_GLOBAL)
            stmt.executeQuery().use { rs -> if (rs.next()) rs.getString("value") else null }
        },
    )

    private fun decodeGlobal(value: String?): ReaderSettings {
        if (value == null) return newInstallDefaults
        // Omitted fields in existing rows still use their serialized defaults.
        return runCatching { settingsJson.decodeFromString(ReaderSettings.serializer(), value).migrateMaterialBackground() }
            .getOrDefault(ReaderSettings())
    }

    override suspend fun getBookSettings(bookId: String): BookReaderSettings? =
        db.getSettings(keyForBook(bookId))?.let {
            runCatching { settingsJson.decodeFromString(BookReaderSettings.serializer(), it) }.getOrNull()
        }

    override suspend fun saveBookSettings(bookId: String, settings: BookReaderSettings) {
        db.setSettings(keyForBook(bookId), settingsJson.encodeToString(BookReaderSettings.serializer(), settings))
    }

    override suspend fun deleteBookSettings(bookId: String) {
        db.withConnection { conn ->
            conn.prepareStatement("DELETE FROM settings WHERE key = ?").use { stmt ->
                stmt.setString(1, keyForBook(bookId))
                stmt.executeUpdate()
            }
        }
    }

    override suspend fun setRaw(key: String, value: String) {
        db.setSettings(key, value)
    }

    override suspend fun getRaw(key: String): String? =
        db.getSettings(key)?.takeIf { it.isNotEmpty() }
}
