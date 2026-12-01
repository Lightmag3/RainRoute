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
//
// Versions: 1 accounts and saved routes; 2 the day a route was saved; 3 who is logged in.
internal class LocalRainRouteStore(
    context: Context,
    databaseName: String? = "rainroute.db"
) : SQLiteOpenHelper(context, databaseName, null, 3) {
    // Who is logged in. Also kept in the session table, so that it outlasts the app's process.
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
        db.execSQL(SESSION_TABLE)
    }

    // One step per version, so a database of any earlier version is brought up to date.
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        check(oldVersion in 1..2 && newVersion == 3) { "Unsupported RainRoute database migration: $oldVersion to $newVersion" }
        if (oldVersion < 2) db.execSQL("ALTER TABLE saved_route ADD COLUMN saved_on TEXT")
        if (oldVersion < 3) db.execSQL(SESSION_TABLE)
    }

    // The account that was logged in when the app was last open, logged in again. Null when
    // nobody was, or they logged out.
    fun restoreSession(): String? {
        account?.let { return it }
        val name = readableDatabase.query("session", arrayOf("username"), null, null, null, null, null).use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
        account = name
        return name
    }

    private fun remember(username: String) {
        account = username
        val values = ContentValues().apply { put("id", 1); put("username", username) }
        writableDatabase.insertWithOnConflict("session", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun login(username: String, password: String): Boolean {
        if (!credentialsValid(username, password)) return false
        val valid = readableDatabase.query(
            "account", arrayOf("salt", "password_hash"), "username = ?", arrayOf(username), null, null, null
        ).use { cursor ->
            cursor.moveToFirst() && MessageDigest.isEqual(cursor.getBlob(1), hash(password, cursor.getBlob(0)))
        }
        if (valid) remember(username)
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
        if (created) remember(username)
        return created
    }

    // Nobody is logged in from here on. This much needs no storage, so it can be done at
    // once from the screen; `logout` also makes it last.
    fun leave() {
        account = null
    }

    fun logout() {
        leave()
        writableDatabase.delete("session", null, null)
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

    private companion object {
        // At most one row. It goes when its account does.
        val SESSION_TABLE = """
            CREATE TABLE session (
                id INTEGER PRIMARY KEY CHECK (id = 1),
                username TEXT NOT NULL REFERENCES account(username) ON DELETE CASCADE
            )
        """.trimIndent()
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
