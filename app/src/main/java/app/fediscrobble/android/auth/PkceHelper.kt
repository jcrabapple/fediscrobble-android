package app.fediscrobble.android.auth

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

data class PkceSession(
    val verifier: String,
    val challenge: String,
    val state: String,
    val origin: String,
)

sealed interface AuthCallbackResult {
    data class Success(val code: String, val state: String) : AuthCallbackResult
    data class Failure(val reason: String) : AuthCallbackResult
}

object PkceHelper {
    const val REDIRECT_URI = "fediscrobble://auth/callback"
    private val secureRandom = SecureRandom()
    private val verifierCharset = Regex("^[A-Za-z0-9._~-]{43,128}$")

    fun generateVerifier(): String {
        val bytes = ByteArray(48)
        secureRandom.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun generateState(): String {
        val bytes = ByteArray(24)
        secureRandom.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun computeS256Challenge(verifier: String): String {
        require(verifierCharset.matches(verifier)) { "Invalid PKCE code_verifier" }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(verifier.toByteArray(StandardCharsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    fun startSession(origin: String): PkceSession {
        val cleanOrigin = origin.trim().trimEnd('/')
        val verifier = generateVerifier()
        return PkceSession(
            verifier = verifier,
            challenge = computeS256Challenge(verifier),
            state = generateState(),
            origin = cleanOrigin,
        )
    }

    fun buildAuthorizationUrl(session: PkceSession, optionalHandle: String? = null): String {
        val enc = { s: String -> URLEncoder.encode(s, StandardCharsets.UTF_8.name()) }
        val query = buildList {
            add("code_challenge=${enc(session.challenge)}")
            add("code_challenge_method=S256")
            add("state=${enc(session.state)}")
            add("redirect_uri=${enc(REDIRECT_URI)}")
            val cleanedHandle = optionalHandle?.trim().orEmpty()
            if (cleanedHandle.isNotEmpty()) {
                add("handle=${enc(cleanedHandle)}")
            }
        }.joinToString("&")
        return "${session.origin}/auth/mobile?$query"
    }

    fun parseCallbackUri(rawUri: String, expectedState: String): AuthCallbackResult {
        val uri = try {
            URI(rawUri)
        } catch (_: Exception) {
            return AuthCallbackResult.Failure("Malformed sign-in callback URL")
        }

        if (uri.scheme?.lowercase() != "fediscrobble" ||
            uri.host?.lowercase() != "auth" ||
            uri.path != "/callback"
        ) {
            return AuthCallbackResult.Failure("Unexpected callback destination")
        }

        val params = parseQueryParams(uri.rawQuery)
        val errorParam = params["error"]
        if (!errorParam.isNullOrBlank()) {
            val desc = params["error_description"]?.takeIf { it.isNotBlank() } ?: errorParam
            return AuthCallbackResult.Failure("Authorization canceled: $desc")
        }

        val code = params["code"].orEmpty()
        val state = params["state"].orEmpty()
        if (code.isBlank() || state.isBlank()) {
            return AuthCallbackResult.Failure("Missing authorization code from server")
        }
        if (expectedState.isBlank() || !constantTimeEquals(state, expectedState)) {
            return AuthCallbackResult.Failure("Sign-in state mismatch — please try again")
        }

        return AuthCallbackResult.Success(code = code, state = state)
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            val idx = pair.indexOf('=')
            val key = if (idx >= 0) pair.substring(0, idx) else pair
            val value = if (idx >= 0) pair.substring(idx + 1) else ""
            val decodedKey = URLDecoder.decode(key, StandardCharsets.UTF_8.name())
            val decodedVal = URLDecoder.decode(value, StandardCharsets.UTF_8.name())
            if (decodedKey.isNotEmpty()) {
                out[decodedKey] = decodedVal
            }
        }
        return out
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        val aBytes = a.toByteArray(StandardCharsets.UTF_8)
        val bBytes = b.toByteArray(StandardCharsets.UTF_8)
        return MessageDigest.isEqual(aBytes, bBytes)
    }
}
