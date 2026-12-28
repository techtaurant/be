package com.techtaurant.mainserver.link.application

import com.google.common.net.InetAddresses
import com.techtaurant.mainserver.link.application.PublicWebPageFetchResult.PermanentFailure
import com.techtaurant.mainserver.link.application.PublicWebPageFetchResult.Success
import com.techtaurant.mainserver.link.application.PublicWebPageFetchResult.TemporaryFailure
import org.apache.hc.client5.http.DnsResolver
import org.apache.hc.client5.http.SchemePortResolver
import org.apache.hc.client5.http.classic.methods.HttpGet
import org.apache.hc.client5.http.config.ConnectionConfig
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient
import org.apache.hc.client5.http.impl.classic.HttpClients
import org.apache.hc.client5.http.impl.io.DefaultHttpClientConnectionOperator
import org.apache.hc.client5.http.impl.io.ManagedHttpClientConnectionFactory
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder
import org.apache.hc.client5.http.io.HttpClientConnectionOperator
import org.apache.hc.client5.http.ssl.TlsSocketStrategy
import org.apache.hc.client5.http.utils.URIUtils
import org.apache.hc.core5.http.ClassicHttpResponse
import org.apache.hc.core5.http.ContentType
import org.apache.hc.core5.http.HttpHeaders
import org.apache.hc.core5.http.HttpHost
import org.apache.hc.core5.http.HttpResponse
import org.apache.hc.core5.http.URIScheme
import org.apache.hc.core5.http.config.Http1Config
import org.apache.hc.core5.http.config.Lookup
import org.apache.hc.core5.http.config.RegistryBuilder
import org.apache.hc.core5.http.message.MessageSupport
import org.apache.hc.core5.http.protocol.HttpContext
import org.apache.hc.core5.util.Timeout
import org.slf4j.LoggerFactory
import java.io.IOException
import java.net.InetAddress
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.Charset
import java.nio.charset.IllegalCharsetNameException
import java.util.concurrent.Callable
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicReference

class PublicWebPageFetcher(
    lookUpAddresses: (String) -> List<InetAddress>,
    private val addressPolicy: PublicAddressPolicy,
) {
    private val httpClient = createHttpClient(PublicAddressDnsResolver(lookUpAddresses, addressPolicy))
    private val fetchExecutor =
        ThreadPoolExecutor(0, MAX_CONCURRENT_FETCHES, IDLE_THREAD_SECONDS, TimeUnit.SECONDS, SynchronousQueue()) { task ->
            Thread(task, "public-web-page-fetch").apply { isDaemon = true }
        }

    fun fetch(url: String): PublicWebPageFetchResult {
        val firstUri = runCatching { URI(encodeNonAscii(url, Charsets.UTF_8)) }.getOrNull() ?: return PermanentFailure("잘못된 주소")
        val result = fetchWithinTotalTimeout(firstUri)
        logFailure(firstUri.host, result)
        return result
    }

    private fun fetchWithinTotalTimeout(firstUri: URI): PublicWebPageFetchResult {
        val currentRequest = AtomicReference<HttpGet>()
        val pendingFetch =
            try {
                fetchExecutor.submit(Callable { fetchFollowingRedirects(firstUri, currentRequest) })
            } catch (exception: RejectedExecutionException) {
                return TemporaryFailure("동시 요청 수 초과")
            }
        return try {
            pendingFetch.get(TOTAL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (exception: TimeoutException) {
            TemporaryFailure("전체 시간 초과")
        } catch (exception: ExecutionException) {
            TemporaryFailure("읽기 실패: ${exception.cause?.javaClass?.simpleName}")
        } finally {
            pendingFetch.cancel(true)
            currentRequest.get()?.cancel()
        }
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
                uri = resolveRedirectUri(pageUri, location) ?: return PermanentFailure("잘못된 리다이렉트 주소")
            } catch (exception: BlockedAddressException) {
                return PermanentFailure("공인 주소가 아님")
            } catch (exception: MultipleContentEncodingsException) {
                return PermanentFailure("여러 겹으로 압축한 응답")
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
        return uri.userInfo == null && !isIpAddress(host) && addressPolicy.isAllowedPort(port)
    }

    private fun isIpAddress(host: String): Boolean {
        val lastLabel = host.removeSuffix(".").substringAfterLast('.')
        return InetAddresses.isUriInetAddress(host) || NUMERIC_LABEL.matches(lastLabel)
    }

    private fun findRedirectLocation(response: ClassicHttpResponse): String? {
        if (response.code !in REDIRECT_STATUS_CODES) return null
        return response.getFirstHeader(HttpHeaders.LOCATION)?.value
    }

    // HttpClient는 헤더의 바이트마다 한 글자로 읽으므로 ISO-8859-1로 되돌리면 받은 바이트 그대로 인코딩된다.
    private fun resolveRedirectUri(
        pageUri: String,
        location: String,
    ): URI? = runCatching { URIUtils.resolve(URI(pageUri), encodeNonAscii(location, Charsets.ISO_8859_1)) }.getOrNull()

    // URI.toASCIIString()은 유니코드를 정규화해 다른 주소로 바꿀 수 있다.
    private fun encodeNonAscii(
        url: String,
        charset: Charset,
    ): String = NON_ASCII_CHARACTERS.replace(url) { URLEncoder.encode(it.value, charset) }

    private fun readPage(
        response: ClassicHttpResponse,
        uri: URI,
    ): PublicWebPageFetchResult {
        val status = response.code
        if (status == 429 || status >= 500) return TemporaryFailure("상태 코드 $status")
        if (status !in SUCCESS_STATUS_CODES) return PermanentFailure("상태 코드 $status")
        val contentType = response.entity?.contentType
        val mimeType = ContentType.parseLenient(contentType?.substringBefore(';'))?.mimeType?.lowercase()
        if (mimeType !in HTML_MIME_TYPES) return PermanentFailure("HTML이 아님")
        val html = response.entity.content.readNBytes(MAX_HTML_BYTES)
        return Success(html, findCharsetName(contentType), uri.toString())
    }

    private fun findCharsetName(contentType: String?): String? =
        try {
            ContentType.parseLenient(contentType)?.charset?.name()
        } catch (exception: IllegalCharsetNameException) {
            null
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

        // 끊을 수 없는 이름 조회가 전체 시간 뒤에도 스레드를 쓰므로 그 수까지 더해 제한한다.
        private const val MAX_CONCURRENT_FETCHES = 8
        private const val IDLE_THREAD_SECONDS = 60L
        private const val MAX_REDIRECTS = 3
        private const val MAX_HTML_BYTES = 1024 * 1024
        private const val MAX_HEADER_LINE_LENGTH = 16 * 1024
        private const val MAX_HEADER_COUNT = 200
        private val DEFAULT_PORTS = mapOf("http" to 80, "https" to 443)
        private val SUCCESS_STATUS_CODES = 200..299
        private val REDIRECT_STATUS_CODES = setOf(301, 302, 303, 307, 308)
        private val HTML_MIME_TYPES = setOf("text/html", "application/xhtml+xml")
        private val NUMERIC_LABEL = Regex("[0-9]+|0[xX][0-9a-fA-F]*")
        private val NON_ASCII_CHARACTERS = Regex("[^\\x00-\\x7F]+")
        private val log = LoggerFactory.getLogger(PublicWebPageFetcher::class.java)

        private fun createHttpClient(dnsResolver: PublicAddressDnsResolver): CloseableHttpClient {
            val connectionConfig =
                ConnectionConfig.custom()
                    .setConnectTimeout(Timeout.ofSeconds(2))
                    .setSocketTimeout(Timeout.ofSeconds(3))
                    .build()
            val headerLimits = Http1Config.custom().setMaxLineLength(MAX_HEADER_LINE_LENGTH).setMaxHeaderCount(MAX_HEADER_COUNT).build()
            val connectionManager =
                InterruptibleConnectionManagerBuilder()
                    .setConnectionFactory(ManagedHttpClientConnectionFactory.builder().http1Config(headerLimits).build())
                    .setDnsResolver(dnsResolver)
                    .setDefaultConnectionConfig(connectionConfig)
                    .build()
            return HttpClients.custom()
                .setConnectionManager(connectionManager)
                .setUserAgent(USER_AGENT)
                .addResponseInterceptorFirst { response, _, _ -> requireSingleContentEncoding(response) }
                .disableRedirectHandling()
                .disableCookieManagement()
                .disableAuthCaching()
                .disableAutomaticRetries()
                .build()
        }

        // 응답을 제한된 시간과 메모리 안에서 읽으려고 압축은 한 겹만 푼다. 2xx가 아니면 본문을 읽지 않으므로 확인하지 않는다.
        private fun requireSingleContentEncoding(response: HttpResponse) {
            if (response.code !in SUCCESS_STATUS_CODES) return
            val contentEncodings = MessageSupport.iterate(response, HttpHeaders.CONTENT_ENCODING).asSequence()
            if (contentEncodings.count() > 1) throw MultipleContentEncodingsException()
        }
    }
}

private class MultipleContentEncodingsException : IOException()

private class InterruptibleConnectionManagerBuilder : PoolingHttpClientConnectionManagerBuilder() {
    override fun createConnectionOperator(
        schemePortResolver: SchemePortResolver?,
        dnsResolver: DnsResolver?,
        tlsSocketStrategy: TlsSocketStrategy?,
    ): HttpClientConnectionOperator {
        val tlsSocketStrategies = RegistryBuilder.create<TlsSocketStrategy>().register(URIScheme.HTTPS.id, tlsSocketStrategy).build()
        return InterruptibleConnectionOperator(schemePortResolver, dnsResolver, tlsSocketStrategies)
    }
}

// HttpClient는 요청을 취소해도 이름이 가리키는 남은 주소로 계속 연결하므로 주소마다 중단됐는지 확인한다.
private class InterruptibleConnectionOperator(
    schemePortResolver: SchemePortResolver?,
    dnsResolver: DnsResolver?,
    tlsSocketStrategies: Lookup<TlsSocketStrategy>,
) : DefaultHttpClientConnectionOperator(schemePortResolver, dnsResolver, tlsSocketStrategies) {
    override fun onBeforeSocketConnect(
        context: HttpContext?,
        endpointHost: HttpHost?,
    ) = throwIfInterrupted()

    // 연결하는 사이에 취소됐으면 이미 연 소켓을 닫게 한다.
    override fun onAfterSocketConnect(
        context: HttpContext?,
        endpointHost: HttpHost?,
    ) = throwIfInterrupted()

    private fun throwIfInterrupted() {
        if (Thread.currentThread().isInterrupted) throw CancellationException()
    }
}
