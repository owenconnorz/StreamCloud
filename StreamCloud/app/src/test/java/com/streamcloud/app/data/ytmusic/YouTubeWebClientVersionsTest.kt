package com.streamcloud.app.data.ytmusic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeWebClientVersionsTest {
    @Test
    fun parsesCurrentMainSiteWorkerVersion() {
        val worker = """
            self.ytcfg.set({
              "INNERTUBE_CLIENT_NAME":"WEB",
              "INNERTUBE_CONTEXT_CLIENT_VERSION":"2.20261203.03.00"
            });
        """.trimIndent()

        assertEquals(
            "2.20261203.03.00",
            YouTubeWebClientVersions.parseServiceWorker(worker, "WEB"),
        )
    }

    @Test
    fun parsesCurrentMusicWorkerVersion() {
        val worker = """
            "INNERTUBE_CLIENT_NAME":"WEB_REMIX";
            "innertube_context_client_version":"1.20261130.07.00";
        """.trimIndent()

        assertEquals(
            "1.20261130.07.00",
            YouTubeWebClientVersions.parseServiceWorker(worker, "WEB_REMIX"),
        )
    }

    @Test
    fun rejectsWorkerForAnotherClientAndMalformedVersions() {
        assertNull(
            YouTubeWebClientVersions.parseServiceWorker(
                "\"INNERTUBE_CLIENT_NAME\":\"WEB_REMIX\",\"INNERTUBE_CONTEXT_CLIENT_VERSION\":\"1.2.3\"",
                "WEB",
            ),
        )
        assertNull(
            YouTubeWebClientVersions.parseServiceWorker(
                "\"INNERTUBE_CONTEXT_CLIENT_VERSION\":\"2.bad.version\"",
                "WEB",
            ),
        )
    }
}
