package com.techtaurant.mainserver.link.application

import com.google.common.util.concurrent.Uninterruptibles.awaitUninterruptibly
import com.sun.net.httpserver.Headers
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import com.techtaurant.mainserver.link.application.PublicWebPageFetchResult.PermanentFailure
import com.techtaurant.mainserver.link.application.PublicWebPageFetchResult.Success
import com.techtaurant.mainserver.link.application.PublicWebPageFetchResult.TemporaryFailure
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.web.util.UriUtils
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.UnknownHostException
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPOutputStream
import kotlin.time.measureTimedValue

@DisplayName("외부 페이지 요청기 테스트")
class PublicWebPageFetcherTest {
    private val serverAddress = InetAddress.getByName("127.0.0.1")
    private val internalAddress = InetAddress.getByName("127.0.0.2")
    private val receivedRequests = CopyOnWriteArrayList<ReceivedRequest>()
    private val disconnectedPaths = CopyOnWriteArrayList<String>()
    private lateinit var executor: ExecutorService
    private lateinit var server: HttpServer

    @BeforeEach
    fun startServer() {
        executor = Executors.newCachedThreadPool()
        server = HttpServer.create(InetSocketAddress(0), 0)
        server.executor = executor
        server.createContext("/") { exchange ->
            receivedRequests += ReceivedRequest(exchange.requestURI.path, exchange.requestURI.toString(), exchange.requestHeaders)
            recordDisconnection(exchange.requestURI.path) { exchange.use(::respond) }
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
    @ValueSource(strings = ["2130706433", "0", "0177.0.0.1", "0x7f000001"])
    @DisplayName("호스트에 IP를 숫자로 적으면 이름을 찾지 않고 영구 실패다")
    fun fetch_withNumericHost_returnsPermanentFailureWithoutLookup(host: String) {
        // Given
        val lookedUpHosts = mutableListOf<String>()
        val fetcher =
            createFetcher { lookedUpHost ->
                lookedUpHosts += lookedUpHost
                listOf(serverAddress)
            }

        // When
        val result = fetcher.fetch(urlOf(host, "/html"))

        // Then
        assertThat(result).isInstanceOf(PermanentFailure::class.java)
        assertThat(lookedUpHosts).isEmpty()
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
        "/redirect-to-host/2130706433, PermanentFailure, 1",
        "/compressed-twice/one-header, PermanentFailure, 1",
        "/compressed-twice/two-headers, PermanentFailure, 1",
    )
    @DisplayName("상태 코드와 형식으로 결과를 나누고, 여러 겹으로 압축한 응답과 4번째 리다이렉트, 파일이나 내부 주소로 가는 리다이렉트는 읽지 않는다")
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

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource("429, TemporaryFailure", "503, TemporaryFailure", "404, PermanentFailure")
    @DisplayName("여러 겹으로 압축한 응답도 2xx가 아니면 상태 코드로 결과를 나눈다")
    fun fetch_withErrorStatusCompressedTwice_returnsResultByStatus(
        status: Int,
        expectedResult: String,
    ) {
        // When
        val result = createFetcher().fetch(urlOf("public.test", "/compressed-twice-with-status/$status"))

        // Then
        assertThat(result.javaClass.simpleName).isEqualTo(expectedResult)
        assertThat(result).hasFieldOrPropertyWithValue("reason", "상태 코드 $status")
    }

    @Test
    @DisplayName("리다이렉트 응답은 본문을 읽지 않으므로 여러 겹으로 압축했어도 따라간다")
    fun fetch_withRedirectCompressedTwice_returnsRedirectedPage() {
        // When
        val result = createFetcher().fetch(urlOf("public.test", "/compressed-twice-with-status/302"))

        // Then
        assertThat(result).isInstanceOf(Success::class.java)
        val page = result as Success
        assertThat(page.html.decodeToString()).isEqualTo(HTML)
        assertThat(page.finalUrl).isEqualTo(urlOf("public.test", "/html"))
    }

    @ParameterizedTest
    @ValueSource(strings = ["\"utf 8\"", "{charset}", "%s", "x-nope"])
    @DisplayName("문자 집합 이름이 잘못된 페이지는 문자 집합 없이 성공한다")
    fun fetch_withInvalidCharsetName_returnsPageWithoutCharset(charset: String) {
        // Given
        val path = UriUtils.encodePath("/status/200/text/html; charset=$charset", Charsets.UTF_8)

        // When
        val result = createFetcher().fetch(urlOf("public.test", path))

        // Then
        assertThat(result).isInstanceOf(Success::class.java)
        val page = result as Success
        assertThat(page.html.decodeToString()).isEqualTo(HTML)
        assertThat(page.charset).isNull()
    }

    @ParameterizedTest
    @ValueSource(strings = ["/not-really-compressed", "/many-empty-gzips"])
    @DisplayName("압축을 풀 수 없는 응답은 예외 없이 실패를 돌려준다")
    fun fetch_withBrokenCompression_returnsFailure(path: String) {
        // When
        val result = createFetcher().fetch(urlOf("public.test", path))

        // Then
        assertThat(result).isNotInstanceOf(Success::class.java)
    }

    @ParameterizedTest
    @ValueSource(strings = ["/한글/%EA%B8%80?q=검색", "/redirect-to-korean"])
    @DisplayName("주소나 리다이렉트에 한글이 있으면 UTF-8 퍼센트 인코딩으로 요청하고 이미 인코딩한 글자는 그대로 둔다")
    fun fetch_withKoreanUrl_requestsPercentEncodedUrl(path: String) {
        // When
        val result = createFetcher().fetch(urlOf("public.test", path))

        // Then
        assertThat(result).isInstanceOf(Success::class.java)
        assertThat(receivedRequests.last().target).isEqualTo("/%ED%95%9C%EA%B8%80/%EA%B8%80?q=%EA%B2%80%EC%83%89")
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
    @DisplayName("이름 조회나 응답이 느리거나 압축을 풀어도 내용이 나오지 않으면 전체 시간 8초에 연결을 끊고 일시 실패다")
    fun fetch_withSlowLookupOrResponse_returnsTemporaryFailureAtDeadline() {
        ServerSocket(0).use { slowHeaderServer ->
            // Given
            executor.execute { recordDisconnection("/slow-header") { slowHeaderServer.sendOneHeaderBytePerSecond() } }
            val fetcher = createFetcher(allowedPorts = setOf(server.address.port, slowHeaderServer.localPort))
            val slowUrls =
                listOf(
                    urlOf("slow-lookup.test", "/html"),
                    urlOf("public.test", "/slow"),
                    urlOf("public.test", "/endless-empty-compressed"),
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
            await().atMost(Duration.ofSeconds(4)).untilAsserted {
                assertThat(disconnectedPaths).containsExactlyInAnyOrder("/slow", "/slow-header", "/endless-empty-compressed")
            }
        }
    }

    @Test
    @DisplayName("한 이름이 가리키는 주소가 많아도 3개까지만 연결해 보고 일시 실패다")
    fun fetch_withManyUnreachableAddresses_triesOnlyFirstThree() {
        ServerSocket(0).use { closingServer ->
            // Given
            val connectionCount = closingServer.countConnections(Socket::close)
            val fetcher = createFetcher(setOf(closingServer.localPort)) { List(20) { serverAddress } }

            // When
            val result = fetcher.fetch("https://public.test:${closingServer.localPort}/")

            // Then
            assertThat(result).isInstanceOf(TemporaryFailure::class.java)
            assertThat(connectionCount.get()).isEqualTo(3)
        }
    }

    @Test
    @DisplayName("전체 시간이 지나면 이름이 가리키는 남은 주소로 더 연결하지 않는다")
    fun fetch_afterDeadline_doesNotConnectToRemainingAddresses() {
        ServerSocket(0).use { silentServer ->
            // Given
            val connectionCount = silentServer.countConnections()
            val fetcher =
                createFetcher(setOf(silentServer.localPort)) {
                    Thread.sleep(7_000)
                    List(3) { serverAddress }
                }

            // When
            val result = fetcher.fetch("https://public.test:${silentServer.localPort}/")
            Thread.sleep(3_000)

            // Then
            assertThat(result).isInstanceOf(TemporaryFailure::class.java)
            assertThat(connectionCount.get()).isEqualTo(1)
        }
    }

    @Test
    @DisplayName("끝나지 않은 작업이 8개면 새 호출은 기다리지 않고 일시 실패이고, 작업이 끝나면 다시 성공한다")
    fun fetch_whenUnfinishedFetchesReachLimit_returnsTemporaryFailureImmediately() {
        // Given
        val lookupsFinished = CountDownLatch(1)
        val stuckLookupCount = AtomicInteger()
        val fetcher =
            createFetcher { host ->
                if (host.startsWith("stuck")) {
                    stuckLookupCount.incrementAndGet()
                    awaitUninterruptibly(lookupsFinished)
                }
                listOf(serverAddress)
            }
        val stuckFetches = List(10) { index -> executor.submit(Callable { fetcher.fetch(urlOf("stuck-$index.test", "/html")) }) }
        val stuckResults = stuckFetches.map { it.get() }

        // When
        val (result, elapsed) = measureTimedValue { fetcher.fetch(urlOf("public.test", "/html")) }
        val stuckLookupCountAtLimit = stuckLookupCount.get()
        lookupsFinished.countDown()

        // Then
        assertThat(stuckResults + result).hasOnlyElementsOfType(TemporaryFailure::class.java)
        assertThat(stuckLookupCountAtLimit).isEqualTo(8)
        assertThat(elapsed.inWholeMilliseconds).isLessThan(1_000)
        await().atMost(Duration.ofSeconds(5)).untilAsserted {
            assertThat(fetcher.fetch(urlOf("public.test", "/html"))).isInstanceOf(Success::class.java)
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

    private fun recordDisconnection(
        path: String,
        sendResponse: () -> Unit,
    ) {
        try {
            sendResponse()
        } catch (exception: IOException) {
            disconnectedPaths += path
        }
    }

    private fun respond(exchange: HttpExchange) {
        val path = exchange.requestURI.path
        val argument = path.substringAfter('/').substringAfter('/', "")
        when (path.split('/')[1]) {
            "redirect" -> if (argument == "0") exchange.openHtml().writeHtml() else exchange.redirectTo("/redirect/${argument.toInt() - 1}")
            "redirect-to-host" -> exchange.redirectTo(urlOf(argument, "/secret"))
            "redirect-to-file" -> exchange.redirectTo("file:///etc/hostname")
            // HttpServer는 헤더의 글자마다 1바이트만 보내므로 UTF-8 바이트를 한 글자씩 담는다.
            "redirect-to-korean" -> exchange.redirectTo("/한글/%EA%B8%80?q=검색".toByteArray().toString(Charsets.ISO_8859_1))
            "status" -> exchange.openHtml(argument.substringBefore('/').toInt(), argument.substringAfter('/')).writeHtml()
            "slow" -> exchange.openHtml().writeOneBytePerSecond()
            "slow-after-megabyte" -> exchange.openHtml().writeSlowlyAfterMegabyte()
            "huge-compressed" -> exchange.sendHundredMegabytesCompressed()
            "compressed-twice" ->
                exchange.sendCompressedTwice(
                    if (argument == "one-header") listOf("gzip, gzip") else listOf("gzip", "gzip"),
                )
            "compressed-twice-with-status" -> exchange.sendCompressedTwiceWithStatus(argument.toInt())
            "not-really-compressed" -> exchange.openCompressedHtml().writeHtml()
            "many-empty-gzips" -> exchange.openCompressedHtml().writeManyEmptyGzips()
            "endless-empty-compressed" -> exchange.openCompressedHtml().writeEmptyBlocksEndlessly()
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

    private fun HttpExchange.openCompressedHtml(contentEncodings: List<String> = listOf("gzip")): OutputStream {
        contentEncodings.forEach { responseHeaders.add("Content-Encoding", it) }
        return openHtml()
    }

    private fun HttpExchange.sendCompressedTwice(contentEncodings: List<String>) {
        GZIPOutputStream(GZIPOutputStream(openCompressedHtml(contentEncodings))).use { it.writeHtml() }
    }

    private fun HttpExchange.sendCompressedTwiceWithStatus(status: Int) {
        if (status == 302) responseHeaders.add("Location", "/html")
        responseHeaders.add("Content-Encoding", "gzip, gzip")
        GZIPOutputStream(GZIPOutputStream(openHtml(status))).use { it.writeHtml() }
    }

    private fun HttpExchange.sendHundredMegabytesCompressed() {
        GZIPOutputStream(openCompressedHtml()).use { gzip ->
            gzip.writeHtml()
            val chunk = ByteArray(ONE_MEGABYTE)
            repeat(100) { gzip.write(chunk) }
        }
    }

    private fun ServerSocket.countConnections(handleConnection: (Socket) -> Unit = {}): AtomicInteger {
        val connectionCount = AtomicInteger()
        executor.execute {
            runCatching {
                while (true) {
                    val socket = accept()
                    connectionCount.incrementAndGet()
                    handleConnection(socket)
                }
            }
        }
        return connectionCount
    }

    private fun ServerSocket.sendOneHeaderBytePerSecond() {
        accept().use { socket ->
            socket.getOutputStream().write("HTTP/1.1 200 OK\r\nX-Slow: ".toByteArray())
            socket.getOutputStream().writeOneBytePerSecond()
        }
    }

    private fun OutputStream.writeHtml() = write(HTML.toByteArray())

    private fun OutputStream.writeManyEmptyGzips() {
        val emptyGzip = ByteArrayOutputStream().also { GZIPOutputStream(it).close() }.toByteArray()
        repeat(50_000) { write(emptyGzip) }
    }

    private fun OutputStream.writeEmptyBlocksEndlessly() {
        val gzipHeader = byteArrayOf(0x1f, 0x8b.toByte(), 8, 0, 0, 0, 0, 0, 0, 0)
        val emptyBlock = byteArrayOf(0, 0, 0, -1, -1)
        write(gzipHeader)
        while (true) {
            repeat(1_000) { write(emptyBlock) }
            Thread.sleep(1)
        }
    }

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

    private data class ReceivedRequest(val path: String, val target: String, val headers: Headers)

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
