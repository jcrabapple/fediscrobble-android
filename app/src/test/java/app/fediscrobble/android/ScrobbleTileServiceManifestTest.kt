package app.fediscrobble.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class ScrobbleTileServiceManifestTest {

    @Test
    fun `ScrobbleTileService requires BIND_QUICK_SETTINGS_TILE permission and declares QS_TILE intent filter`() {
        val manifestFile = locateManifest()
        val document = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }.newDocumentBuilder().parse(manifestFile)

        val services = document.getElementsByTagName("service")
        var tileServiceElement: Element? = null
        for (i in 0 until services.length) {
            val element = services.item(i) as? Element ?: continue
            val name = element.getAttributeNS(ANDROID_NS, "name")
            if (name == ".scrobble.ScrobbleTileService" ||
                name == "app.fediscrobble.android.scrobble.ScrobbleTileService"
            ) {
                tileServiceElement = element
                break
            }
        }

        val service = requireNotNull(tileServiceElement) {
            "Expected .scrobble.ScrobbleTileService declaration in ${manifestFile.path}"
        }
        assertNotNull(service)
        assertEquals("true", service.getAttributeNS(ANDROID_NS, "exported"))
        assertEquals(
            "android.permission.BIND_QUICK_SETTINGS_TILE",
            service.getAttributeNS(ANDROID_NS, "permission"),
        )

        val intentFilters = service.getElementsByTagName("intent-filter")
        val actions = mutableListOf<String>()
        for (i in 0 until intentFilters.length) {
            val filter = intentFilters.item(i) as? Element ?: continue
            val actionNodes = filter.getElementsByTagName("action")
            for (j in 0 until actionNodes.length) {
                val action = actionNodes.item(j) as? Element ?: continue
                actions += action.getAttributeNS(ANDROID_NS, "name")
            }
        }

        assertTrue(
            "Expected android.service.quicksettings.action.QS_TILE intent-filter action, found: $actions",
            "android.service.quicksettings.action.QS_TILE" in actions,
        )
    }

    private fun locateManifest(): File =
        listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml"),
        ).firstOrNull { it.isFile }
            ?: error("Could not locate AndroidManifest.xml from ${File("").absolutePath}")

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    }
}
