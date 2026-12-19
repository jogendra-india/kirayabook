package com.kirayabook.app.data

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kirayabook.app.AppContainer
import com.kirayabook.app.ui.TestKirayaApp
import kotlinx.coroutines.isActive
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

/**
 * When an app ends, its live views stop and its database closes, so nothing from one test
 * keeps querying while the next one runs (the flaky "Illegal connection pointer" failure).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestKirayaApp::class)
class ContainerCloseTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun closeStopsTheScopeAndClosesTheDatabase() {
        val db = KirayaDb.inMemory(ctx)
        val c = AppContainer(
            ctx,
            db,
            SettingsStore(ctx, PreferenceDataStoreFactory.create(produceFile = { File(ctx.filesDir, "t-${UUID.randomUUID()}.preferences_pb") })),
        )
        db.openHelper.writableDatabase // open it, as the live view does
        assertTrue(c.scope.isActive)
        assertTrue(db.isOpen)

        c.close()

        assertFalse(c.scope.isActive)
        assertFalse(db.isOpen)
    }

    @Test
    fun endingTheTestAppClosesItsContainer() {
        val app = ApplicationProvider.getApplicationContext<TestKirayaApp>()
        val c = app.container
        app.onTerminate()
        assertFalse(c.scope.isActive)
        assertFalse(c.db.isOpen)
    }
}
