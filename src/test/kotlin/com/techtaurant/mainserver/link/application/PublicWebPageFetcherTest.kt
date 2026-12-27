package com.techtaurant.mainserver.link.application

import com.sun.net.httpserver.Headers
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import com.techtaurant.mainserver.link.application.PublicWebPageFetchResult.PermanentFailure
import com.techtaurant.mainserver.link.application.PublicWebPageFetchResult.Success
import com.techtaurant.mainserver.link.application.PublicWebPageFetchResult.TemporaryFailure
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.UnknownHostException
import java.util.concurrent.Callable
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.zip.GZIPOutputStream
import kotlin.time.measureTimedValue

@DisplayName("외부 페이지 요청기 테스트")
class PublicWebPageFetcherTest {
    private val serverAddress = InetAddress.getByName("127.0.0.1")
    private val internalAddress = InetAddress.getByName("127.0.0.2")
    private val receivedRequests = CopyOnWriteArrayList<ReceivedRequest>()
    private lateinit var executor: ExecutorService
    private lateinit var server: HttpServer

    @BeforeEach
    fun startServer() {
        executor = Executors.newCachedThreadPool()
        server = HttpServer.create(InetSocketAddress(0), 0)
        server.executor = executor
        server.createContext("/") { exchange ->
            receivedRequests += ReceivedRequest(exchange.requestURI.path, exchange.requestHeaders)
            exchange.use(::respond)
        }
        server.start()
    }

    @AfterEach
    fun stopServer() {
        server.stop(0)
        executor.shutdownNow()
    }

    @Test
    @DisplayName("이름을 한 번만 찾고 그때 검사한 주소로 연결한다")
    fun fetch_whenLookupResultChanges_connectsToCheckedAddress() {
        // Given
        val lookedUpHosts = mutableListOf<String>()
        val fetcher =
            createFetcher { host ->
                lookedUpHosts += host
                listOf(if (lookedUpHosts.size == 1) serverAddress else internalAddress)
            }

        // When
        val result = fetcher.fetch(urlOf("public.test", "/html"))

        // Then
        assertThat(result).isInstanceOf(Success::class.java)
        assertThat(receivedRequests).hasSize(1)
        assertThat(lookedUpHosts).containsExactly("public.test")
    }

    @ParameterizedTest
    @ValueSource(strings = ["http://127.0.0.1:{serverPort}/a", "http://public.test:1/a"])
    @DisplayName("주소에 IP를 직접 적거나 허용하지 않는 포트를 적으면 요청하지 않고 영구 실패다")
    fun fetch_withDisallowedUrl_returnsPermanentFailure(url: String) {
        // When
        val result = createFetcher().fetch(url.replace("{serverPort}", "${server.address.port}"))

        // Then
        assertThat(result).isInstanceOf(PermanentFailure::class.java)
        assertThat(receivedRequests).isEmpty()
    }

    @ParameterizedTest
    @ValueSource(strings = ["unknown.test", "public.test"])
    @DisplayName("이름을 찾지 못하거나 연결이 거절되면 일시 실패다")
    fun fetch_whenUnreachable_returnsTemporaryFailure(host: String) {
        // Given
        val url = urlOf(host, "/html")
        val fetcher = createFetcher()
        server.stop(0)

        // When
        val result = fetcher.fetch(url)

        // Then
        assertThat(result).isInstanceOf(TemporaryFailure::class.java)
    }

    @ParameterizedTest(name = "{0} -> {1}, 요청 {2}번")
    @CsvSource(
        "/status/200/application/xhtml+xml, Success, 1",
        "/status/200/application/pdf, PermanentFailure, 1",
        "/status/404/text/html, PermanentFailure, 1",
        "/status/500/text/html, TemporaryFailure, 1",
        "/status/429/text/html, TemporaryFailure, 1",
        "/redirect/4, PermanentFailure, 4",
        "/redirect-to-file, PermanentFailure, 1",
        "/redirect-to-host/internal.test, PermanentFailure, 1",
        "/redirect-to-host/127.0.0.1, PermanentFailure, 1",
    )
    @DisplayName("상태 코드와 형식으로 결과를 나누고, 4번째 리다이렉트와 파일이나 내부 주소로 가는 리다이렉트는 따라가지 않는다")
    fun fetch_byResponse_returnsMatchingResult(
        path: String,
        expectedResult: String,
        expectedRequestCount: Int,
    ) {
        // When
        val result = createFetcher().fetch(urlOf("public.test", path))

        // Then
        assertThat(result.javaClass.simpleName).isEqualTo(expectedResult)
        assertThat(receivedRequests).hasSize(expectedRequestCount)
    }

    @Test
    @DisplayName("리다이렉트를 3번까지 따라가 마지막 페이지의 내용과 주소를 돌려준다")
    fun fetch_whenRedirectedThreeTimes_returnsLastPage() {
        // When
        val result = createFetcher().fetch(urlOf("public.test", "/redirect/3"))

        // Then
        assertThat(result).isInstanceOf(Success::class.java)
        val page = result as Success
        assertThat(page.html.decodeToString()).isEqualTo(HTML)
        assertThat(page.charset).isEqualToIgnoringCase("utf-8")
        assertThat(page.finalUrl).isEqualTo(urlOf("public.test", "/redirect/0"))
    }

    @Test
    @DisplayName("이름 조회가 느리거나 헤더나 본문을 1초에 1바이트씩 받으면 전체 시간 8초에 끊고 일시 실패다")
    fun fetch_withSlowLookupOrResponse_returnsTemporaryFailureAtDeadline() {
        ServerSocket(0).use { slowHeaderServer ->
            // Given
            executor.execute { slowHeaderServer.sendOneHeaderBytePerSecond() }
            val fetcher = createFetcher(allowedPorts = setOf(server.address.port, slowHeaderServer.localPort))
            val slowUrls =
                listOf(
                    urlOf("slow-lookup.test", "/html"),
                    urlOf("public.test", "/slow"),
                    "http://public.test:${slowHeaderServer.localPort}/",
                )

            // When
            val pendingFetches = slowUrls.map { url -> executor.submit(Callable { measureTimedValue { fetcher.fetch(url) } }) }
            val timedResults = pendingFetches.map { it.get() }

            // Then
            assertThat(timedResults).allSatisfy { (result, elapsed) ->
                assertThat(result).isInstanceOf(TemporaryFailure::class.java)
                assertThat(elapsed.inWholeMilliseconds).isBetween(7_000, 10_000)
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["/huge-compressed", "/slow-after-megabyte"])
    @DisplayName("압축을 풀면 100MB이거나 1MB 뒤가 느린 응답은 앞 1MB만 읽고 바로 성공한다")
    fun fetch_withBodyOverMegabyte_returnsFirstMegabyteImmediately(path: String) {
        // When
        val (result, elapsed) = measureTimedValue { createFetcher().fetch(urlOf("public.test", path)) }

        // Then
        assertThat(result).isInstanceOf(Success::class.java)
        val html = (result as Success).html
        assertThat(html.size).isBetween(1_000_000, ONE_MEGABYTE)
        assertThat(html.copyOf(HTML.length).decodeToString()).isEqualTo(HTML)
        assertThat(elapsed.inWholeMilliseconds).isLessThan(5_000)
    }

    @Test
    @DisplayName("리다이렉트를 따라가도 쿠키, 인증, 이전 주소를 보내지 않고 정해진 User-Agent를 보낸다")
    fun fetch_always_sendsOnlyFixedIdentity() {
        // When
        createFetcher().fetch(urlOf("public.test", "/redirect/1"))

        // Then
        assertThat(receivedRequests.map { it.path }).containsExactly("/redirect/1", "/redirect/0")
        assertThat(receivedRequests).allSatisfy { request ->
            assertThat(request.headers).doesNotContainKeys("Cookie", "Authorization", "Referer")
            assertThat(request.headers["User-Agent"]).containsExactly(PublicWebPageFetcher.USER_AGENT)
        }
    }

    private fun createFetcher(
        allowedPorts: Set<Int> = setOf(server.address.port),
        lookUpAddresses: (String) -> List<InetAddress> = ::lookUpTestAddresses,
    ) = PublicWebPageFetcher(lookUpAddresses, TestServerAddressPolicy(serverAddress, allowedPorts))

    private fun lookUpTestAddresses(host: String): List<InetAddress> {
        if (host == "slow-lookup.test") Thread.sleep(15_000)
        return when (host) {
            "public.test", "slow-lookup.test" -> listOf(serverAddress)
            "internal.test" -> listOf(internalAddress)
            else -> throw UnknownHostException(host)
        }
    }

    private fun urlOf(
        host: String,
        path: String,
    ) = "http://$host:${server.address.port}$path"

    private fun respond(exchange: HttpExchange) {
        val path = exchange.requestURI.path
        val argument = path.substringAfter('/').substringAfter('/', "")
        when (path.split('/')[1]) {
            "redirect" -> if (argument == "0") exchange.openHtml().writeHtml() else exchange.redirectTo("/redirect/${argument.toInt() - 1}")
            "redirect-to-host" -> exchange.redirectTo(urlOf(argument, "/secret"))
            "redirect-to-file" -> exchange.redirectTo("file:///etc/hostname")
            "status" -> exchange.openHtml(argument.substringBefore('/').toInt(), argument.substringAfter('/')).writeHtml()
            "slow" -> exchange.openHtml().writeOneBytePerSecond()
            "slow-after-megabyte" -> exchange.openHtml().writeSlowlyAfterMegabyte()
            "huge-compressed" -> exchange.sendHundredMegabytesCompressed()
            else -> exchange.openHtml().writeHtml()
        }
    }

    private fun HttpExchange.redirectTo(location: String) {
        responseHeaders.add("Location", location)
        responseHeaders.add("Set-Cookie", "session=secret; Path=/")
        sendResponseHeaders(302, -1)
    }

    private fun HttpExchange.openHtml(
        status: Int = 200,
        contentType: String = "text/html; charset=utf-8",
    ): OutputStream {
        responseHeaders.add("Content-Type", contentType)
        sendResponseHeaders(status, 0)
        return responseBody
    }

    private fun HttpExchange.sendHundredMegabytesCompressed() {
        responseHeaders.add("Content-Encoding", "gzip")
        GZIPOutputStream(openHtml()).use { gzip ->
            gzip.writeHtml()
            val chunk = ByteArray(ONE_MEGABYTE)
            repeat(100) { gzip.write(chunk) }
        }
    }

    private fun ServerSocket.sendOneHeaderBytePerSecond() {
        accept().use { socket ->
            socket.getOutputStream().write("HTTP/1.1 200 OK\r\nX-Slow: ".toByteArray())
            socket.getOutputStream().writeOneBytePerSecond()
        }
    }

    private fun OutputStream.writeHtml() = write(HTML.toByteArray())

    private fun OutputStream.writeSlowlyAfterMegabyte() {
        writeHtml()
        write(ByteArray(ONE_MEGABYTE))
        writeOneBytePerSecond()
    }

    private fun OutputStream.writeOneBytePerSecond() {
        repeat(15) {
            write('a'.code)
            flush()
            Thread.sleep(1_000)
        }
    }

    private data class ReceivedRequest(val path: String, val headers: Headers)

    private class TestServerAddressPolicy(
        private val serverAddress: InetAddress,
        private val allowedPorts: Set<Int>,
    ) : PublicAddressPolicy() {
        override fun isAllowedAddress(address: InetAddress) = address == serverAddress || super.isAllowedAddress(address)

        override fun isAllowedPort(port: Int) = port in allowedPorts || super.isAllowedPort(port)
    }

    private companion object {
        const val HTML = "<html><head><title>page</title></head></html>"
        const val ONE_MEGABYTE = 1024 * 1024
    }
}
