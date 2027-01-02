package com.techtaurant.mainserver.realtime.infrastructure.`in`

import jakarta.servlet.http.HttpServletRequest
import org.apache.coyote.http11.Http11NioProtocol
import org.springframework.boot.web.embedded.tomcat.TomcatConnectorCustomizer
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory
import org.springframework.boot.web.server.WebServerFactoryCustomizer
import org.springframework.stereotype.Component
import java.nio.channels.SocketChannel

// 톰캣의 setWriteTimeout은 조금이라도 써질 때마다 처음부터 다시 재므로, 보내는 시간 전체를 제한하려면 소켓이 필요하다.
@Component
class TomcatSocketFinder : WebServerFactoryCustomizer<TomcatServletWebServerFactory> {
    private var protocol: SocketExposingHttp11NioProtocol? = null

    override fun customize(factory: TomcatServletWebServerFactory) {
        factory.setProtocol(SocketExposingHttp11NioProtocol::class.java.name)
        factory.addConnectorCustomizers(
            TomcatConnectorCustomizer { connector -> protocol = connector.protocolHandler as? SocketExposingHttp11NioProtocol },
        )
    }

    /** 톰캣의 NIO 커넥터로 받은 요청이 아니면 null이다. */
    fun findSocketChannel(request: HttpServletRequest): SocketChannel? = protocol?.findSocketChannel(request.servletConnection.connectionId)
}

class SocketExposingHttp11NioProtocol : Http11NioProtocol() {
    fun findSocketChannel(servletConnectionId: String): SocketChannel? {
        val socketWrapper =
            endpoint.connections.firstOrNull {
                it.getServletConnection("http/1.1", "").connectionId == servletConnectionId
            }
        return socketWrapper?.socket?.ioChannel
    }
}
