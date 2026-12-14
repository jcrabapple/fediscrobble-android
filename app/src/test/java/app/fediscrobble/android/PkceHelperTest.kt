package app.fediscrobble.android

import app.fediscrobble.android.auth.AuthCallbackResult
import app.fediscrobble.android.auth.PkceHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.URI

@RunWith(RobolectricTestRunner::class)
class PkceHelperTest {

    @Test
    fun `computeS256Challenge matches RFC 7636 Appendix B test vector`() {
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        val expectedChallenge = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"

        assertEquals(expectedChallenge, PkceHelper.computeS256Challenge(verifier))
    }

    @Test
    fun `startSession and buildAuthorizationUrl include encoded PKCE params and optionalHandle`() {
        val sessionA = PkceHelper.startSession("https://fediscrobble.app")
        val sessionB = PkceHelper.startSession("https://fediscrobble.app")

        assertTrue(sessionA.verifier.length >= 43)
        assertTrue(sessionA.state.length >= 16)
        assertNotEquals(sessionA.verifier, sessionB.verifier)
        assertNotEquals(sessionA.state, sessionB.state)

        val urlWithHandle = PkceHelper.buildAuthorizationUrl(sessionA, optionalHandle = "@alice@mastodon.social")
        assertTrue(urlWithHandle.startsWith("https://fediscrobble.app/auth/mobile?"))
        assertTrue(urlWithHandle.contains("%40alice%40mastodon.social"))

        val parsed = URI(urlWithHandle)
        assertEquals("https", parsed.scheme)
        assertEquals("fediscrobble.app", parsed.host)
        assertEquals("/auth/mobile", parsed.path)
        assertTrue(urlWithHandle.contains("code_challenge_method=S256"))
        assertTrue(urlWithHandle.contains("code_challenge=${PkceHelper.computeS256Challenge(sessionA.verifier)}"))
        assertTrue(urlWithHandle.contains("state=${sessionA.state}"))
        assertTrue(urlWithHandle.contains("redirect_uri=fediscrobble%3A%2F%2Fauth%2Fcallback"))

        val urlWithoutHandle = PkceHelper.buildAuthorizationUrl(sessionA, optionalHandle = "   ")
        assertFalse(urlWithoutHandle.contains("handle="))
    }

    @Test
    fun `parseCallbackUri returns Success when scheme, host, path, state, and code match`() {
        val result = PkceHelper.parseCallbackUri(
            rawUri = "fediscrobble://auth/callback?code=auth-code-123&state=state-xyz",
            expectedState = "state-xyz",
        )

        assertTrue(result is AuthCallbackResult.Success)
        val success = result as AuthCallbackResult.Success
        assertEquals("auth-code-123", success.code)
        assertEquals("state-xyz", success.state)
    }

    @Test
    fun `parseCallbackUri rejects mismatched state`() {
        val result = PkceHelper.parseCallbackUri(
            rawUri = "fediscrobble://auth/callback?code=auth-code-123&state=wrong-state",
            expectedState = "expected-state",
        )

        assertTrue(result is AuthCallbackResult.Failure)
    }

    @Test
    fun `parseCallbackUri surfaces error query parameter`() {
        val result = PkceHelper.parseCallbackUri(
            rawUri = "fediscrobble://auth/callback?error=access_denied&error_description=User+denied+access&state=expected-state",
            expectedState = "expected-state",
        )

        assertTrue(result is AuthCallbackResult.Failure)
        val reason = (result as AuthCallbackResult.Failure).reason
        assertTrue(reason.isNotBlank())
    }

    @Test
    fun `parseCallbackUri rejects wrong scheme, host, path, or missing code`() {
        val wrongScheme = PkceHelper.parseCallbackUri(
            rawUri = "https://auth/callback?code=abc&state=s1",
            expectedState = "s1",
        )
        val wrongHost = PkceHelper.parseCallbackUri(
            rawUri = "fediscrobble://evil/callback?code=abc&state=s1",
            expectedState = "s1",
        )
        val wrongPath = PkceHelper.parseCallbackUri(
            rawUri = "fediscrobble://auth/other?code=abc&state=s1",
            expectedState = "s1",
        )
        val missingCode = PkceHelper.parseCallbackUri(
            rawUri = "fediscrobble://auth/callback?state=s1",
            expectedState = "s1",
        )

        assertTrue(wrongScheme is AuthCallbackResult.Failure)
        assertTrue(wrongHost is AuthCallbackResult.Failure)
        assertTrue(wrongPath is AuthCallbackResult.Failure)
        assertTrue(missingCode is AuthCallbackResult.Failure)
    }
}
