package com.example.rainroute.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import org.json.JSONObject

// Accounts, preferences and saved routes on the phone (SQLite). Passwords are kept only as
// salted PBKDF2 hashes. databaseName = null gives a throwaway in-memory database (tests).
internal class LocalRainRouteStore(
    context: Context,
    databaseName: String? = "rainroute.db"
) : SQLiteOpenHelper(context, databaseName, null, 2) {
    @Volatile private var account: String? = null
    private val random = SecureRandom()

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE account (
                username TEXT PRIMARY KEY NOT NULL,
                salt BLOB NOT NULL,
                password_hash BLOB NOT NULL,
                rain_avoidance TEXT NOT NULL DEFAULT 'MEDIUM'
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE saved_route (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                username TEXT NOT NULL REFERENCES account(username) ON DELETE CASCADE,
                name TEXT NOT NULL,
                search_request TEXT NOT NULL,
                route TEXT NOT NULL,
                saved_on TEXT
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX saved_route_owner ON saved_route(username, id)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        check(oldVersion == 1 && newVersion == 2) { "Unsupported RainRoute database migration: $oldVersion to $newVersion" }
        db.execSQL("ALTER TABLE saved_route ADD COLUMN saved_on TEXT")
    }

    fun login(username: String, password: String): Boolean {
        if (!credentialsValid(username, password)) return false
        val valid = readableDatabase.query(
            "account", arrayOf("salt", "password_hash"), "username = ?", arrayOf(username), null, null, null
        ).use { cursor ->
            cursor.moveToFirst() && MessageDigest.isEqual(cursor.getBlob(1), hash(password, cursor.getBlob(0)))
        }
        if (valid) account = username
        return valid
    }

    fun register(username: String, password: String): Boolean {
        if (!credentialsValid(username, password)) return false
        val salt = ByteArray(16).also(random::nextBytes)
        val values = ContentValues().apply {
            put("username", username)
            put("salt", salt)
            put("password_hash", hash(password, salt))
        }
        val created = writableDatabase.insertWithOnConflict("account", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
        if (created) account = username
        return created
    }

    fun logout() {
        account = null
    }

    fun getPreferences(username: String): Preferences {
        if (account != username) return Preferences()
        return readableDatabase.query(
            "account", arrayOf("rain_avoidance"), "username = ?", arrayOf(username), null, null, null
        ).use { cursor ->
            if (cursor.moveToFirst()) Preferences(RainAvoidance.valueOf(cursor.getString(0))) else Preferences()
        }
    }

    fun savePreferences(username: String, preferences: Preferences) {
        if (account != username) return
        val values = ContentValues().apply { put("rain_avoidance", preferences.rainAvoidance.name) }
        writableDatabase.update("account", values, "username = ?", arrayOf(username))
    }

    fun getSavedRoutes(username: String): List<SavedRoute> {
        if (account != username) return emptyList()
        return readableDatabase.query(
            "saved_route", arrayOf("id", "name", "search_request", "route", "saved_on"),
            "username = ?", arrayOf(username), null, null, "id"
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(SavedRoute(
                        cursor.getInt(0),
                        cursor.getString(1),
                        RainRouteJson.request(JSONObject(cursor.getString(2))),
                        RainRouteJson.route(JSONObject(cursor.getString(3))),
                        cursor.getString(4)?.let(java.time.LocalDate::parse)
                    ))
                }
            }
        }
    }

    fun saveRoute(username: String, name: String, request: SearchRequest, route: Route) {
        if (account != username) return
        val values = ContentValues().apply {
            put("username", username)
            put("name", name)
            put("search_request", RainRouteJson.request(request).toString())
            put("route", RainRouteJson.route(route).toString())
            put("saved_on", java.time.LocalDate.now(java.time.ZoneId.of("Asia/Seoul")).toString())
        }
        writableDatabase.insertOrThrow("saved_route", null, values)
    }

    fun renameSavedRoute(username: String, id: Int, newName: String) {
        if (account != username) return
        val values = ContentValues().apply { put("name", newName) }
        writableDatabase.update("saved_route", values, "username = ? AND id = ?", arrayOf(username, id.toString()))
    }

    fun deleteSavedRoute(username: String, id: Int) {
        if (account != username) return
        writableDatabase.delete("saved_route", "username = ? AND id = ?", arrayOf(username, id.toString()))
    }

    private fun credentialsValid(username: String, password: String) =
        username.isNotBlank() && username.length <= 100 && password.isNotBlank() && password.length <= 1024

    private fun hash(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, 210_000, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
