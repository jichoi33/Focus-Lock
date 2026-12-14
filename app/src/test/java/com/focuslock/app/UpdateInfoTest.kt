package com.focuslock.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UpdateInfoTest {
    private val release = JSONObject("""{
        "tag_name": "v1.2.3", "body": "### Updates\n- **App filters**",
        "assets": [{"name":"Focus-Lock-1.2.3.apk","digest":"sha256:${"a".repeat(64)}","size":300,
        "browser_download_url":"https://github.com/jichoi33/Focus-Lock/releases/download/v1.2.3/Focus-Lock-1.2.3.apk"}]
    }""")

    @Test fun notesAreAvailableBeforeAndAfterInstalling() {
        val info = readUpdate(release, "1.2.2")
        assertEquals("1.2.3", info.update?.version)
        assertEquals("Updates\n• App filters", info.notes)
        assertNull(readUpdate(release, "1.2.3").update)
        assertEquals(info.notes, readUpdate(release, "1.2.3").notes)
        assertTrue(readUpdate(release, "1.2.4").notes.isEmpty())
        assertTrue(readUpdate(release.put("body", JSONObject.NULL), "1.2.2").notes.isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun notesCannotOverrideTheDownloadLocation() {
        release.getJSONArray("assets").getJSONObject(0).put("browser_download_url", "https://example.org/")
        readUpdate(release, "1.2.2")
    }
}
