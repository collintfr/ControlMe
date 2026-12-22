package app.controlme

import app.controlme.core.Feed
import com.scrolless.app.core.model.BlockableApp
import org.junit.Assert.assertEquals
import org.junit.Test

/** The core can't see libscrolless, so this keeps the core's feeds the same as the library's. */
class FeedNamesTest {
    @Test fun feedsMatchTheLibrary() {
        assertEquals(BlockableApp.entries.map { it.name }, Feed.entries.map { it.name })
        for (f in Feed.entries) {
            val app = BlockableApp.valueOf(f.name)
            assertEquals(f.name, app.getPackageIds().toSet(), f.packages.toSet())
            assertEquals(f.name, app.getStoriesDetectionMethod() != null, f.hasStories)
            assertEquals(f.name, app.getDmExemptionRule() != null, f.hasMessages)
        }
    }
}
