package app.controlme

import app.controlme.update.Updater
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.security.MessageDigest
import kotlin.random.Random

/** An update must arrive whole, with the right SHA-256, before ControlMe hands it to Android. */
@RunWith(RobolectricTestRunner::class)
class UpdaterTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun downloadsAreSavedAndHashed() = MockWebServer().use { server ->
        val bytes = Random(1).nextBytes(300_000)
        server.enqueue(MockResponse.Builder().code(302).addHeader("Location", "/file").build())
        server.enqueue(MockResponse.Builder().body(okio.Buffer().write(bytes)).build())
        server.start()
        val file = folder.newFile()
        val sha = Updater.save(server.url("/").toString(), file)
        assertEquals(MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }, sha)
        assertEquals(true, bytes.contentEquals(file.readBytes()))
    }

    @Test fun aServerErrorIsNotSavedAsAnUpdate() = MockWebServer().use { server ->
        server.enqueue(MockResponse.Builder().code(503).body("busy").build())
        server.start()
        assertThrows(IOException::class.java) { Updater.save(server.url("/").toString(), folder.newFile()) }
        Unit
    }
}
