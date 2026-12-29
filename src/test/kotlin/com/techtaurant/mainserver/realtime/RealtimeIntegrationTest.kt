package com.techtaurant.mainserver.realtime

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.accessTokenOf
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.realtime.application.RealtimeConnectionRegistry
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.apache.coyote.AbstractProtocol
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.web.embedded.tomcat.TomcatWebServer
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext
import java.util.UUID

abstract class RealtimeIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    protected lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    protected lateinit var connectionRegistry: RealtimeConnectionRegistry

    @Autowired
    protected lateinit var applicationContext: ServletWebServerApplicationContext

    protected lateinit var user: User
    protected lateinit var accessToken: String
    protected lateinit var client: EventStreamTestClient

    @BeforeEach
    fun prepareClient() {
        user = userRepository.saveTestUser()
        accessToken = jwtTokenProvider.accessTokenOf(user)
        client = EventStreamTestClient(getBaseUrl())
    }

    @AfterEach
    fun closeConnections() {
        client.use {
            connectionRegistry.closeAllConnections()
            await().until { connectionRegistry.countOpenConnections() == 0 }
        }
    }

    protected fun openConnected(
        connectionId: UUID = UUID.randomUUID(),
        viewer: User = user,
        screen: Pair<String, UUID>? = null,
    ): TestEventStream {
        val stream = client.open(jwtTokenProvider.accessTokenOf(viewer), connectionId, screen = screen)
        assertThat(stream.statusCode).isEqualTo(200)
        assertThat(stream.nextEvent().name).isEqualTo("connected")
        return stream
    }

    // 서버의 연결 뒷정리는 응답으로 알 수 없어 톰캣이 붙들고 있는 비동기 요청 수로 확인한다.
    protected fun awaitAsyncRequests(expectedCount: Int) {
        val connector = (applicationContext.webServer as TomcatWebServer).tomcat.connector
        val protocol = connector.protocolHandler as AbstractProtocol<*>
        await().until { protocol.waitingProcessorCount == expectedCount }
    }
}
