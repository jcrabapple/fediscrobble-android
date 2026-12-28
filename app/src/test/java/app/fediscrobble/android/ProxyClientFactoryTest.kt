package app.fediscrobble.android

import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.remote.ProxyClientFactory
import app.fediscrobble.android.data.remote.ProxyConfig
import app.fediscrobble.android.data.remote.ProxyValidationResult
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.net.Proxy

class ProxyClientFactoryTest {

    @Test
    fun `validateProxyConfig rejects invalid hosts and out-of-range ports`() {
        assertTrue(ProxyClientFactory.validateProxyConfig(AppSettings.PROXY_NONE, "", 0) is ProxyValidationResult.Valid)
        assertTrue(ProxyClientFactory.validateProxyConfig(AppSettings.PROXY_HTTP, "127.0.0.1", 8118) is ProxyValidationResult.Valid)
        assertTrue(ProxyClientFactory.validateProxyConfig(AppSettings.PROXY_SOCKS, "127.0.0.1", 9050) is ProxyValidationResult.Valid)

        assertTrue(ProxyClientFactory.validateProxyConfig(AppSettings.PROXY_HTTP, "", 8118) is ProxyValidationResult.Invalid)
        assertTrue(ProxyClientFactory.validateProxyConfig(AppSettings.PROXY_HTTP, "http://127.0.0.1", 8118) is ProxyValidationResult.Invalid)
        assertTrue(ProxyClientFactory.validateProxyConfig(AppSettings.PROXY_HTTP, "proxy.local/path", 8118) is ProxyValidationResult.Invalid)
        assertTrue(ProxyClientFactory.validateProxyConfig(AppSettings.PROXY_SOCKS, "127.0.0.1", 0) is ProxyValidationResult.Invalid)
        assertTrue(ProxyClientFactory.validateProxyConfig(AppSettings.PROXY_SOCKS, "127.0.0.1", 70000) is ProxyValidationResult.Invalid)
    }

    @Test
    fun `buildProxy uses unresolved InetSocketAddress to prevent local DNS leaks`() {
        val httpProxy = ProxyClientFactory.buildProxy(
            ProxyConfig(type = AppSettings.PROXY_HTTP, host = "tor-exit.internal", port = 8118)
        )
        assertNotNull(httpProxy)
        assertEquals(Proxy.Type.HTTP, httpProxy!!.type())
        val httpAddr = httpProxy.address() as InetSocketAddress
        assertTrue("Expected unresolved address to prevent DNS leak", httpAddr.isUnresolved)
        assertEquals("tor-exit.internal", httpAddr.hostString)
        assertEquals(8118, httpAddr.port)

        val socksProxy = ProxyClientFactory.buildProxy(
            ProxyConfig(type = AppSettings.PROXY_SOCKS, host = "127.0.0.1", port = 9050)
        )
        assertNotNull(socksProxy)
        assertEquals(Proxy.Type.SOCKS, socksProxy!!.type())
        assertTrue((socksProxy.address() as InetSocketAddress).isUnresolved)

        assertNull(ProxyClientFactory.buildProxy(ProxyConfig(type = AppSettings.PROXY_NONE)))
    }

    @Test
    fun `buildOkHttpClient routes HTTP proxy and responds to 407 Proxy-Authenticate with Basic credentials`() {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setResponseCode(407)
                .addHeader("Proxy-Authenticate", "Basic realm=\"FediProxy\"")
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody("{\"ok\":true}"))
        server.start()

        try {
            val client = ProxyClientFactory.buildOkHttpClient(
                ProxyConfig(
                    type = AppSettings.PROXY_HTTP,
                    host = server.hostName,
                    port = server.port,
                    username = "proxyuser",
                    password = "proxypassword",
                )
            )
            val req = okhttp3.Request.Builder().url("http://example.invalid/ping").build()
            client.newCall(req).execute().use { resp ->
                assertEquals(200, resp.code)
            }
            val firstReq = server.takeRequest()
            assertNull(firstReq.getHeader("Proxy-Authorization"))
            val secondReq = server.takeRequest()
            val authHeader = secondReq.getHeader("Proxy-Authorization")
            assertNotNull(authHeader)
            assertTrue(authHeader!!.startsWith("Basic "))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `buildOkHttpClient fails closed with Proxy NO_PROXY when http or socks config is invalid`() {
        val direct = ProxyClientFactory.buildOkHttpClient(ProxyConfig(type = AppSettings.PROXY_NONE))
        assertEquals(Proxy.NO_PROXY, direct.proxy)

        val invalidHttpEmptyHost = ProxyClientFactory.buildOkHttpClient(
            ProxyConfig(type = AppSettings.PROXY_HTTP, host = "", port = 8118)
        )
        assertEquals(Proxy.NO_PROXY, invalidHttpEmptyHost.proxy)

        val invalidHttpBadPort = ProxyClientFactory.buildOkHttpClient(
            ProxyConfig(type = AppSettings.PROXY_HTTP, host = "127.0.0.1", port = 0)
        )
        assertEquals(Proxy.NO_PROXY, invalidHttpBadPort.proxy)

        val invalidSocksScheme = ProxyClientFactory.buildOkHttpClient(
            ProxyConfig(type = AppSettings.PROXY_SOCKS, host = "socks5://127.0.0.1", port = 9050)
        )
        assertEquals(Proxy.NO_PROXY, invalidSocksScheme.proxy)

        val invalidSocksPort = ProxyClientFactory.buildOkHttpClient(
            ProxyConfig(type = AppSettings.PROXY_SOCKS, host = "127.0.0.1", port = 70000)
        )
        assertEquals(Proxy.NO_PROXY, invalidSocksPort.proxy)
    }
}
