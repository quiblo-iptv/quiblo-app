/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package dev.quiblo.tv.ui.sources

import android.app.Application
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.decoder.Decoder
import dev.quiblo.tv.setup.setupPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.util.Locale

/** FEAT-044: what is on the television while it waits for a phone, and what the phone is given. */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvPhoneSetupTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the code is shown once there is a server behind it`() {
        show { InetAddress.getLoopbackAddress() }

        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithDescription(CODE) == 1
        }
        compose.onNodeWithContentDescription(CODE).assertIsDisplayed()
        compose.onNodeWithText("same Wi-Fi", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Nearby devices", substring = true).assertIsDisplayed()
    }

    @Test
    fun `without a home network it says so and offers the form`() {
        show { null }

        compose.onNodeWithText("not on a home network", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Type it here instead").assertIsDisplayed()
        compose.onNodeWithText("Try again").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithDescription(CODE))
    }

    @Test
    fun `the code reads back as the link it was made from`() {
        val link = "http://192.168.1.20:41234/#AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8"

        val modules = qrModules(link)
        val matrix = BitMatrix(modules.width, modules.height)
        for (y in 0 until modules.height) {
            for (x in 0 until modules.width) if (modules.get(x, y).toInt() == 1) matrix.set(x, y)
        }

        assertEquals(link, Decoder().decode(matrix).text)
    }

    /** A page with a brace left in it is a page with a word missing, and nobody sees it but the phone. */
    @Test
    fun `every word of the page is filled in, in either direction`() {
        val resources = ApplicationProvider.getApplicationContext<Application>().resources

        val page = setupPage(resources, Locale.ENGLISH).decodeToString()
        assertFalse("a word was left out", "{{" in page)
        assertTrue("""lang="en" dir="ltr"""" in page)
        assertTrue("The Movie Database key" in page)
        assertTrue("""dir="rtl"""" in setupPage(resources, Locale.forLanguageTag("ar")).decodeToString())
        // The page is served under a policy that lets it load nothing, so it must not try.
        assertFalse("the page loads something", Regex("""(src|@import|url\()""").containsMatchIn(page))
    }

    private fun show(address: () -> InetAddress?) {
        val focusRequester = FocusRequester()
        compose.setContent {
            TvPhoneSetup(
                focusRequester = focusRequester,
                onForm = {},
                onTypeInstead = {},
                address = address,
            )
        }
        compose.waitForIdle()
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithDescription(text: String) =
        onAllNodes(androidx.compose.ui.test.hasContentDescription(text)).fetchSemanticsNodes().size

    private companion object {
        const val CODE = "QR code to open on your phone"
    }
}
