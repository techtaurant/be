package com.techtaurant.mainserver.link.application

import com.google.common.net.InetAddresses
import com.techtaurant.mainserver.link.application.PublicWebPageFetchResult.PermanentFailure
import com.techtaurant.mainserver.link.application.PublicWebPageFetchResult.Success
import com.techtaurant.mainserver.link.application.PublicWebPageFetchResult.TemporaryFailure
import org.apache.hc.client5.http.classic.methods.HttpGet
import org.apache.hc.client5.http.config.ConnectionConfig
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient
import org.apache.hc.client5.http.impl.classic.HttpClients
import org.apache.hc.client5.http.impl.io.ManagedHttpClientConnectionFactory
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder
import org.apache.hc.client5.http.utils.URIUtils
import org.apache.hc.core5.http.ClassicHttpResponse
import org.apache.hc.core5.http.ContentType
import org.apache.hc.core5.http.HttpHeaders
import org.apache.hc.core5.http.config.Http1Config
import org.apache.hc.core5.util.Timeout
import org.slf4j.LoggerFactory
import java.io.IOException
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicReference

class PublicWebPageFetcher(
    lookUpAddresses: (String) -> List<InetAddress>,
    private val addressPolicy: PublicAddressPolicy,
) {
    private val httpClient = createHttpClient(PublicAddressDnsResolver(lookUpAddresses, addressPolicy))
    private val fetchExecutor = Executors.newCachedThreadPool { task -> Thread(task, "public-web-page-fetch").apply { isDaemon = true } }

    fun fetch(url: String): PublicWebPageFetchResult {
        val firstUri = runCatching { URI(url) }.getOrNull() ?: return PermanentFailure("잘못된 주소")
        val currentRequest = AtomicReference<HttpGet>()
        val pendingFetch = fetchExecutor.submit(Callable { fetchFollowingRedirects(firstUri, currentRequest) })
        val result =
            try {
                pendingFetch.get(TOTAL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            } catch (exception: TimeoutException) {
                TemporaryFailure("전체 시간 초과")
            } finally {
                pendingFetch.cancel(true)
                currentRequest.get()?.cancel()
            }
        logFailure(firstUri.host, result)
        return result
    }

    private fun fetchFollowingRedirects(
        firstUri: URI,
        currentRequest: AtomicReference<HttpGet>,
    ): PublicWebPageFetchResult {
        var uri = firstUri
        repeat(MAX_REDIRECTS + 1) {
            if (!isAllowedUri(uri)) return PermanentFailure("허용하지 않는 주소")
            val request = HttpGet(uri)
            currentRequest.set(request)
            if (Thread.currentThread().isInterrupted) return TemporaryFailure("전체 시간 초과")
            try {
                val response = httpClient.executeOpen(null, request, null)
                val location = findRedirectLocation(response) ?: return readPage(response, uri)
                val pageUri = uri.toString().substringBefore('#')
                uri = runCatching { URIUtils.resolve(URI(pageUri), location) }.getOrNull() ?: return PermanentFailure("잘못된 리다이렉트 주소")
            } catch (exception: BlockedAddressException) {
                return PermanentFailure("공인 주소가 아님")
            } catch (exception: IOException) {
                return TemporaryFailure("연결 실패: ${exception.javaClass.simpleName}")
            } finally {
                // 응답을 닫으면 남은 본문을 끝까지 읽으므로 연결을 바로 끊는다.
                request.cancel()
            }
        }
        return PermanentFailure("리다이렉트 횟수 초과")
    }

    private fun isAllowedUri(uri: URI): Boolean {
        val defaultPort = DEFAULT_PORTS[uri.scheme?.lowercase()] ?: return false
        val host = uri.host ?: return false
        val port = if (uri.port == -1) defaultPort else uri.port
        return uri.userInfo == null && !InetAddresses.isUriInetAddress(host) && addressPolicy.isAllowedPort(port)
    }

    private fun findRedirectLocation(response: ClassicHttpResponse): String? {
        if (response.code !in REDIRECT_STATUS_CODES) return null
        return response.getFirstHeader(HttpHeaders.LOCATION)?.value
    }

    private fun readPage(
        response: ClassicHttpResponse,
        uri: URI,
    ): PublicWebPageFetchResult {
        val status = response.code
        if (status == 429 || status >= 500) return TemporaryFailure("상태 코드 $status")
        if (status !in 200..299) return PermanentFailure("상태 코드 $status")
        val contentType = ContentType.parseLenient(response.entity?.contentType)
        if (contentType?.mimeType?.lowercase() !in HTML_MIME_TYPES) return PermanentFailure("HTML이 아님")
        val html = response.entity.content.readNBytes(MAX_HTML_BYTES)
        return Success(html, contentType?.charset?.name(), uri.toString())
    }

    private fun logFailure(
        host: String?,
        result: PublicWebPageFetchResult,
    ) {
        when (result) {
            is Success -> return
            is PermanentFailure -> log.info("외부 페이지 영구 실패 host={} reason={}", host, result.reason)
            is TemporaryFailure -> log.info("외부 페이지 일시 실패 host={} reason={}", host, result.reason)
        }
    }

    companion object {
        const val USER_AGENT = "TechtaurantBot/1.0 (+https://techtaurant.com)"
        private const val TOTAL_TIMEOUT_SECONDS = 8L
        private const val MAX_REDIRECTS = 3
        private const val MAX_HTML_BYTES = 1024 * 1024
        private const val MAX_HEADER_LINE_LENGTH = 16 * 1024
        private const val MAX_HEADER_COUNT = 200
        private val DEFAULT_PORTS = mapOf("http" to 80, "https" to 443)
        private val REDIRECT_STATUS_CODES = setOf(301, 302, 303, 307, 308)
        private val HTML_MIME_TYPES = setOf("text/html", "application/xhtml+xml")
        private val log = LoggerFactory.getLogger(PublicWebPageFetcher::class.java)

        private fun createHttpClient(dnsResolver: PublicAddressDnsResolver): CloseableHttpClient {
            val connectionConfig =
                ConnectionConfig.custom()
                    .setConnectTimeout(Timeout.ofSeconds(2))
                    .setSocketTimeout(Timeout.ofSeconds(3))
                    .build()
            val headerLimits = Http1Config.custom().setMaxLineLength(MAX_HEADER_LINE_LENGTH).setMaxHeaderCount(MAX_HEADER_COUNT).build()
            val connectionManager =
                PoolingHttpClientConnectionManagerBuilder.create()
                    .setConnectionFactory(ManagedHttpClientConnectionFactory.builder().http1Config(headerLimits).build())
                    .setDnsResolver(dnsResolver)
                    .setDefaultConnectionConfig(connectionConfig)
                    .build()
            return HttpClients.custom()
                .setConnectionManager(connectionManager)
                .setUserAgent(USER_AGENT)
                .disableRedirectHandling()
                .disableCookieManagement()
                .disableAuthCaching()
                .disableAutomaticRetries()
                .build()
        }
    }
}
