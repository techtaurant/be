package com.techtaurant.mainserver.realtime

import com.techtaurant.mainserver.security.jwt.JwtConstants
import org.springframework.http.MediaType
import java.io.EOFException
import java.io.InputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

private const val WAIT_SECONDS = 10L

/** 브라우저의 EventSource처럼 실시간 연결을 연다. 연 연결은 close()가 모두 닫는다. */
class EventStreamTestClient(private val baseUrl: String) : AutoCloseable {
    private val httpClient = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()
    private val openedStreams = mutableListOf<TestEventStream>()

    fun open(
        accessToken: String?,
        connectionId: UUID? = UUID.randomUUID(),
        accept: String = MediaType.TEXT_EVENT_STREAM_VALUE,
        screen: Pair<String, UUID>? = null,
    ): TestEventStream {
        val queryParams = listOfNotNull(connectionId?.let { "connectionId" to it }, screen)
        val query = queryParams.joinToString("&") { (name, value) -> "$name=$value" }
        val request =
            HttpRequest.newBuilder(URI.create("$baseUrl/api/events/stream?$query"))
                .header("Accept", accept)
                .timeout(Duration.ofSeconds(WAIT_SECONDS))
                .apply { accessToken?.let { header("Cookie", "${JwtConstants.ACCESS_TOKEN_COOKIE}=$it") } }
                .build()

        return TestEventStream(httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream()))
            .also { openedStreams += it }
    }

    override fun close() = openedStreams.forEach { it.close() }
}

class TestEventStream(response: HttpResponse<InputStream>) : AutoCloseable {
    val statusCode: Int = response.statusCode()
    val contentType: String? = response.headers().firstValue("Content-Type").orElse(null)
    private val body = response.body()
    private val reader = body.bufferedReader()

    fun nextEvent(): ReceivedEvent =
        withinTimeLimit {
            val fields =
                generateSequence { reader.readLine() ?: throw EOFException("이벤트가 오기 전에 스트림이 끝났다") }
                    .takeWhile { it.isNotEmpty() }
                    .associate { it.substringBefore(":") to it.substringAfter(":").trim() }
            ReceivedEvent(fields["event"], fields["data"], fields["retry"]?.toLong())
        }

    /** 스트림이 오류로 끊기면 예외가 나고, 정상으로 끝나면 남은 본문을 돌려준다. */
    fun readUntilEnd(): String = withinTimeLimit { reader.readText() }

    /** 느린 브라우저처럼 본문의 일부만 읽고 버린다. */
    fun skip(charCount: Long) {
        withinTimeLimit { reader.skip(charCount) }
    }

    // reader를 닫으면 읽던 스레드의 잠금을 기다리므로 본문을 바로 닫는다.
    override fun close() = body.close()

    private fun <T> withinTimeLimit(read: () -> T): T = CompletableFuture.supplyAsync(read).get(WAIT_SECONDS, TimeUnit.SECONDS)
}

data class ReceivedEvent(val name: String?, val data: String?, val retry: Long?)
