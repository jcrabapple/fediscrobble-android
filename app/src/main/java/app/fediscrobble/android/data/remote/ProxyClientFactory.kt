package app.fediscrobble.android.data.remote

import android.content.Context
import app.fediscrobble.android.data.AppSettings
import coil.ImageLoader
import okhttp3.Credentials
import okhttp3.OkHttpClient
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

data class ProxyConfig(
    val type: String = AppSettings.PROXY_NONE,
    val host: String = "",
    val port: Int = 0,
    val username: String? = null,
    val password: String? = null,
) {
    val isEnabled: Boolean
        get() = type == AppSettings.PROXY_HTTP || type == AppSettings.PROXY_SOCKS
}

sealed interface ProxyValidationResult {
    data object Valid : ProxyValidationResult
    data class Invalid(val message: String) : ProxyValidationResult
}

object ProxyClientFactory {
    private const val MAX_HOST_LENGTH = 253

    fun validateProxyConfig(type: String, host: String, port: Int): ProxyValidationResult {
        if (type == AppSettings.PROXY_NONE) return ProxyValidationResult.Valid
        if (type != AppSettings.PROXY_HTTP && type != AppSettings.PROXY_SOCKS) {
            return ProxyValidationResult.Invalid("Unsupported proxy type: $type")
        }
        val cleanHost = host.trim()
        if (cleanHost.isEmpty()) {
            return ProxyValidationResult.Invalid("Proxy host is required.")
        }
        if (cleanHost.length > MAX_HOST_LENGTH) {
            return ProxyValidationResult.Invalid("Proxy host must be $MAX_HOST_LENGTH characters or fewer.")
        }
        if (cleanHost.any { it.isWhitespace() || it == '/' || it == '?' || it == '#' } || "://" in cleanHost) {
            return ProxyValidationResult.Invalid("Enter a bare proxy hostname or IP address without schemes or paths.")
        }
        if (port !in 1..65535) {
            return ProxyValidationResult.Invalid("Proxy port must be between 1 and 65535.")
        }
        return ProxyValidationResult.Valid
    }

    fun buildProxy(config: ProxyConfig): Proxy? {
        if (validateProxyConfig(config.type, config.host, config.port) !is ProxyValidationResult.Valid) {
            return null
        }
        if (!config.isEnabled) return null
        val address = InetSocketAddress.createUnresolved(config.host.trim(), config.port)
        return when (config.type) {
            AppSettings.PROXY_HTTP -> Proxy(Proxy.Type.HTTP, address)
            AppSettings.PROXY_SOCKS -> Proxy(Proxy.Type.SOCKS, address)
            else -> null
        }
    }

    fun buildOkHttpClient(
        config: ProxyConfig,
        userAgent: String = "FediScrobble-Android/0.1.1",
    ): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val original = chain.request()
                val req = if (original.header("User-Agent") != null) {
                    original
                } else {
                    original.newBuilder()
                        .header("User-Agent", userAgent)
                        .build()
                }
                chain.proceed(req)
            }

        val proxy = buildProxy(config)
        if (proxy != null) {
            builder.proxy(proxy)
            val username = config.username?.trim().orEmpty()
            val password = config.password.orEmpty()
            if (config.type == AppSettings.PROXY_HTTP && username.isNotEmpty()) {
                val credential = Credentials.basic(username, password)
                builder.proxyAuthenticator { _, response ->
                    if (response.request.header("Proxy-Authorization") != null) {
                        return@proxyAuthenticator null
                    }
                    response.request.newBuilder()
                        .header("Proxy-Authorization", credential)
                        .build()
                }
            }
        } else {
            // Fail closed (including invalid http/socks configs) instead of falling back to system ProxySelector.
            builder.proxy(Proxy.NO_PROXY)
        }

        return builder.build()
    }

    fun buildImageLoader(context: Context, okHttpClient: OkHttpClient): ImageLoader =
        ImageLoader.Builder(context.applicationContext)
            .okHttpClient(okHttpClient)
            .crossfade(false)
            .build()
}
