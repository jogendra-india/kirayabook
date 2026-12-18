package com.kirayabook.app.ui

import android.app.Application
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The squeeze check catches the old layout, and the new button row passes it. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class ActionRowTest {
    @get:Rule val compose = createComposeRule()

    private fun big(content: @androidx.compose.runtime.Composable () -> Unit) = compose.setContent {
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(d.density, 1.6f)) { content() }
    }

    @Test fun oldThreeButtonRowIsCaught() {
        big {
            Row(Modifier.width(260.dp)) {
                listOf("Received", "Remind", "Receipt").forEach { Button({}, Modifier.weight(1f)) { Text(it) } }
            }
        }
        assertTrue("the check should catch squeezed labels", brokenWords(compose).isNotEmpty())
    }

    @Test fun actionRowNeverSqueezes() {
        val width = mutableIntStateOf(200)
        big {
            ActionRow(
                listOf(
                    KAction(Icons.Filled.Payments, "Received", KAction.Kind.PRIMARY) {},
                    KAction(Icons.AutoMirrored.Filled.Send, "Remind", KAction.Kind.TONAL) {},
                    KAction(Icons.AutoMirrored.Filled.ReceiptLong, "Receipt", KAction.Kind.OUTLINED) {},
                ),
                Modifier.width(width.intValue.dp),
            )
        }
        for (w in listOf(200, 260, 320, 400)) {
            compose.runOnIdle { width.intValue = w }
            compose.waitForIdle()
            val broken = brokenWords(compose)
            assertTrue("width $w: $broken", broken.isEmpty())
        }
    }
}
