package com.example

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.KeyForgeDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DatabaseMigrationTest {

    @Test
    fun migration2To3PreservesExistingRowsAndAppliesDefaultColumns() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val dbName = "migration_v2_to_v3_test.db"
        context.deleteDatabase(dbName)

        val callback = object : SupportSQLiteOpenHelper.Callback(2) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS games (
                        packageName TEXT NOT NULL PRIMARY KEY,
                        displayName TEXT NOT NULL,
                        category TEXT NOT NULL,
                        lastPlayedAt INTEGER NOT NULL,
                        activeProfileId INTEGER NOT NULL,
                        isFavorite INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS profiles (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        gamePackageName TEXT NOT NULL,
                        name TEXT NOT NULL,
                        description TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        overlayOpacity REAL NOT NULL,
                        showKeyLabels INTEGER NOT NULL,
                        isActive INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS key_nodes (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        profileId INTEGER NOT NULL,
                        componentType TEXT NOT NULL,
                        label TEXT NOT NULL,
                        hotkeyCode INTEGER NOT NULL,
                        hotkeyLabel TEXT NOT NULL,
                        xRatio REAL NOT NULL,
                        yRatio REAL NOT NULL,
                        endXRatio REAL NOT NULL,
                        endYRatio REAL NOT NULL,
                        radiusDp REAL NOT NULL,
                        touchType TEXT NOT NULL,
                        crazyTapCps INTEGER NOT NULL,
                        loopIntervalMs INTEGER NOT NULL DEFAULT 80,
                        loopTapDurationMs INTEGER NOT NULL DEFAULT 35,
                        loopMaxDurationMs INTEGER NOT NULL DEFAULT 0,
                        resetViewFinger INTEGER NOT NULL,
                        resetJoystick INTEGER NOT NULL,
                        switchMouseDisplay INTEGER NOT NULL,
                        colorTag TEXT NOT NULL,
                        switchMouseHotkey TEXT NOT NULL,
                        resetViewHotkey TEXT NOT NULL,
                        mouseDisplayPosition TEXT NOT NULL,
                        customViewFrame INTEGER NOT NULL,
                        sensitivityX INTEGER NOT NULL,
                        sensitivityY INTEGER NOT NULL,
                        linkSensitivity INTEGER NOT NULL,
                        switchSensitivityHotkey TEXT NOT NULL,
                        switchSensitivityMode TEXT NOT NULL,
                        switchedSensitivityX INTEGER NOT NULL,
                        switchedSensitivityY INTEGER NOT NULL,
                        onlyReleaseAtEdge INTEGER NOT NULL,
                        releaseDelayMs INTEGER NOT NULL,
                        pressDelayMs INTEGER NOT NULL,
                        counterAcceleration REAL NOT NULL,
                        preventViewFreeze INTEGER NOT NULL,
                        smoothAimCurve INTEGER NOT NULL,
                        swipeDurationMs INTEGER NOT NULL,
                        macroStepsJson TEXT NOT NULL,
                        FOREIGN KEY(profileId) REFERENCES profiles(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "INSERT INTO games VALUES ('com.dts.freefiremax', 'Free Fire MAX', 'Battle Royale', 1000, 1, 1)"
                )
                db.execSQL(
                    "INSERT INTO profiles (id, gamePackageName, name, description, createdAt, updatedAt, overlayOpacity, showKeyLabels, isActive) VALUES (1, 'com.dts.freefiremax', 'Default Pro', 'Saved user layout', 1000, 2000, 0.72, 1, 1)"
                )
                db.execSQL(
                    """
                    INSERT INTO key_nodes (
                        id, profileId, componentType, label, hotkeyCode, hotkeyLabel,
                        xRatio, yRatio, endXRatio, endYRatio, radiusDp, touchType,
                        crazyTapCps, loopIntervalMs, loopTapDurationMs, loopMaxDurationMs,
                        resetViewFinger, resetJoystick, switchMouseDisplay, colorTag,
                        switchMouseHotkey, resetViewHotkey, mouseDisplayPosition,
                        customViewFrame, sensitivityX, sensitivityY, linkSensitivity,
                        switchSensitivityHotkey, switchSensitivityMode, switchedSensitivityX,
                        switchedSensitivityY, onlyReleaseAtEdge, releaseDelayMs, pressDelayMs,
                        counterAcceleration, preventViewFreeze, smoothAimCurve, swipeDurationMs,
                        macroStepsJson
                    ) VALUES (
                        10, 1, 'FPS_VIEW', 'VIEW', -3, 'Mouse-M',
                        0.72, 0.46, 0.80, 0.50, 32.0, 'TAP',
                        10, 80, 35, 0,
                        0, 0, 0, 'CYAN',
                        'Mouse-M', 'Return', 'CENTER',
                        0, 120, 130, 0,
                        '', 'LONG_PRESS', 300,
                        300, 0, 0, 15,
                        6.0, 1, 1, 180,
                        '[]'
                    )
                    """.trimIndent()
                )
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(callback)
                .build()
        )
        val db = helper.writableDatabase

        // Run the real Room migration under test
        KeyForgeDatabase.MIGRATION_2_3.migrate(db)

        // Verify game and profile survived intact
        db.query("SELECT packageName, displayName FROM games").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("com.dts.freefiremax", c.getString(0))
            assertEquals("Free Fire MAX", c.getString(1))
        }
        db.query("SELECT id, name FROM profiles").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1L, c.getLong(0))
            assertEquals("Default Pro", c.getString(1))
        }

        // Verify key_node survived with all 7 newly added v3 columns defaulted accurately
        db.query(
            """
            SELECT label, sensitivityX, enabled, nodeOpacity, mouseAcceleration,
                   viewFrameLeft, viewFrameTop, viewFrameRight, viewFrameBottom
            FROM key_nodes WHERE id = 10
            """.trimIndent()
        ).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("VIEW", c.getString(0))
            assertEquals(120, c.getInt(1))
            assertEquals(1, c.getInt(2))
            assertEquals(1.0f, c.getFloat(3), 0.001f)
            assertEquals(0.0f, c.getFloat(4), 0.001f)
            assertEquals(0.53f, c.getFloat(5), 0.001f)
            assertEquals(0.14f, c.getFloat(6), 0.001f)
            assertEquals(0.95f, c.getFloat(7), 0.001f)
            assertEquals(0.86f, c.getFloat(8), 0.001f)
        }

        db.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun migration3To4PreservesExistingRowsAndAddsConfigJsonColumn() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val dbName = "migration_v3_to_v4_test.db"
        context.deleteDatabase(dbName)

        val callback = object : SupportSQLiteOpenHelper.Callback(3) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS key_nodes (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        profileId INTEGER NOT NULL,
                        componentType TEXT NOT NULL,
                        label TEXT NOT NULL,
                        hotkeyCode INTEGER NOT NULL,
                        hotkeyLabel TEXT NOT NULL,
                        xRatio REAL NOT NULL,
                        yRatio REAL NOT NULL,
                        endXRatio REAL NOT NULL,
                        endYRatio REAL NOT NULL,
                        radiusDp REAL NOT NULL,
                        touchType TEXT NOT NULL,
                        crazyTapCps INTEGER NOT NULL,
                        loopIntervalMs INTEGER NOT NULL DEFAULT 80,
                        loopTapDurationMs INTEGER NOT NULL DEFAULT 35,
                        loopMaxDurationMs INTEGER NOT NULL DEFAULT 0,
                        resetViewFinger INTEGER NOT NULL,
                        resetJoystick INTEGER NOT NULL,
                        switchMouseDisplay INTEGER NOT NULL,
                        colorTag TEXT NOT NULL,
                        switchMouseHotkey TEXT NOT NULL,
                        resetViewHotkey TEXT NOT NULL,
                        mouseDisplayPosition TEXT NOT NULL,
                        customViewFrame INTEGER NOT NULL,
                        sensitivityX INTEGER NOT NULL,
                        sensitivityY INTEGER NOT NULL,
                        linkSensitivity INTEGER NOT NULL,
                        switchSensitivityHotkey TEXT NOT NULL,
                        switchSensitivityMode TEXT NOT NULL,
                        switchedSensitivityX INTEGER NOT NULL,
                        switchedSensitivityY INTEGER NOT NULL,
                        onlyReleaseAtEdge INTEGER NOT NULL,
                        releaseDelayMs INTEGER NOT NULL,
                        pressDelayMs INTEGER NOT NULL,
                        counterAcceleration REAL NOT NULL,
                        preventViewFreeze INTEGER NOT NULL,
                        smoothAimCurve INTEGER NOT NULL,
                        swipeDurationMs INTEGER NOT NULL,
                        macroStepsJson TEXT NOT NULL,
                        enabled INTEGER NOT NULL DEFAULT 1,
                        nodeOpacity REAL NOT NULL DEFAULT 1.0,
                        mouseAcceleration REAL NOT NULL DEFAULT 0.0,
                        viewFrameLeft REAL NOT NULL DEFAULT 0.53,
                        viewFrameTop REAL NOT NULL DEFAULT 0.14,
                        viewFrameRight REAL NOT NULL DEFAULT 0.95,
                        viewFrameBottom REAL NOT NULL DEFAULT 0.86
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO key_nodes (
                        id, profileId, componentType, label, hotkeyCode, hotkeyLabel,
                        xRatio, yRatio, endXRatio, endYRatio, radiusDp, touchType,
                        crazyTapCps, loopIntervalMs, loopTapDurationMs, loopMaxDurationMs,
                        resetViewFinger, resetJoystick, switchMouseDisplay, colorTag,
                        switchMouseHotkey, resetViewHotkey, mouseDisplayPosition,
                        customViewFrame, sensitivityX, sensitivityY, linkSensitivity,
                        switchSensitivityHotkey, switchSensitivityMode, switchedSensitivityX,
                        switchedSensitivityY, onlyReleaseAtEdge, releaseDelayMs, pressDelayMs,
                        counterAcceleration, preventViewFreeze, smoothAimCurve, swipeDurationMs,
                        macroStepsJson
                    ) VALUES (
                        20, 1, 'JOYSTICK', 'WASD', 0, 'WASD',
                        0.18, 0.72, 0.18, 0.72, 54.0, 'TAP',
                        10, 80, 35, 0,
                        0, 0, 0, 'CYAN',
                        '', '', 'CENTER',
                        0, 100, 100, 0,
                        '', 'LONG_PRESS', 250,
                        250, 0, 0, 0,
                        6.0, 1, 1, 180,
                        '[]'
                    )
                    """.trimIndent()
                )
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(callback)
                .build()
        )
        val db = helper.writableDatabase
        KeyForgeDatabase.MIGRATION_3_4.migrate(db)

        db.query("SELECT label, componentType, configJson FROM key_nodes WHERE id = 20").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("WASD", c.getString(0))
            assertEquals("JOYSTICK", c.getString(1))
            assertEquals("", c.getString(2))
        }

        db.close()
        context.deleteDatabase(dbName)
    }
}
