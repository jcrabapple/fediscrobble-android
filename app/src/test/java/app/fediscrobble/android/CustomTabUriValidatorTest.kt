package app.fediscrobble.android

import app.fediscrobble.android.data.remote.SearchResultsDto
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CustomTabUriValidatorTest {

    @Test
    fun `accepts valid https and http urls`() {
        assertEquals("https://example.com/@valid", parseSafeWebUri("https://example.com/@valid"))
        assertEquals("http://example.com/", parseSafeWebUri("http://example.com"))
        assertEquals(
            "http://localhost:3000/auth/mobile?state=abc#done",
            parseSafeWebUri("http://localhost:3000/auth/mobile?state=abc#done"),
        )
    }

    @Test
    fun `normalizes mixed-case schemes and trims surrounding whitespace`() {
        assertEquals("https://example.com/@valid", parseSafeWebUri("  HTTPS://example.com/@valid  "))
        assertEquals("http://example.com/path?q=1", parseSafeWebUri("\tHtTp://EXAMPLE.COM/path?q=1\n"))
    }

    @Test
    fun `rejects non-http and non-https schemes`() {
        val disallowed = listOf(
            "tel:5550100",
            "sms:5550100",
            "file:///etc/hosts",
            "content://com.example.provider/secret",
            "javascript:alert(1)",
            "intent://scan/#Intent;scheme=zxing;package=com.google.zxing.client.android;end",
            "fediscrobble://auth/callback?error=test",
            "mailto:user@example.com",
            "data:text/html,<script>alert(1)</script>",
            "ftp://example.com/file.txt",
        )
        for (url in disallowed) {
            assertNull("Expected scheme to be rejected: $url", parseSafeWebUri(url))
        }
    }

    @Test
    fun `rejects blank, schemeless, hostless, and malformed urls`() {
        val invalid = listOf(
            "",
            "   ",
            "https://",
            "http://",
            "//example.com",
            "example.com",
            "https:///path-only",
            "https:example.com",
            "https:/example.com",
            "https://\\example.com",
            "https://:8080/path",
            "http://[::1",
            "https://exa mple.com",
            "https://example.com/foo\r\nbar",
        )
        for (url in invalid) {
            assertNull("Expected invalid URL to be rejected: $url", parseSafeWebUri(url))
        }
    }

    @Test
    fun `filters remote SearchResultsDto actor urls to allow only http and https`() {
        val remoteJson = """
            {
              "actors": [
                {"handle": "valid@example.com", "display_name": "Valid", "url": "https://example.com/@valid"},
                {"handle": "inert1@example.com", "display_name": "InertTel", "url": "tel:5550100"},
                {"handle": "inert2@example.com", "display_name": "InertDeepLink", "url": "fediscrobble://auth/callback?error=test"}
              ]
            }
        """.trimIndent()
        val parsed = Json.decodeFromString(SearchResultsDto.serializer(), remoteJson)

        assertEquals(3, parsed.actors.size)
        assertNotNull(parseSafeWebUri(parsed.actors[0].url))
        assertEquals("https://example.com/@valid", parseSafeWebUri(parsed.actors[0].url))
        assertNull(parseSafeWebUri(parsed.actors[1].url))
        assertNull(parseSafeWebUri(parsed.actors[2].url))
    }
}
