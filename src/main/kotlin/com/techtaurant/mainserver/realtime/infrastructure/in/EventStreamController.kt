package com.techtaurant.mainserver.realtime.infrastructure.`in`

import com.techtaurant.mainserver.realtime.application.RealtimeConnection
import com.techtaurant.mainserver.realtime.application.RealtimeConnectionRegistry
import com.techtaurant.mainserver.realtime.application.RealtimeSendTimeout
import com.techtaurant.mainserver.security.SecurityConstants
import jakarta.servlet.http.HttpServletRequest
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.context.request.async.AsyncRequestNotUsableException
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.API_PREFIX}/events")
class EventStreamController(
    private val realtimeConnectionRegistry: RealtimeConnectionRegistry,
    private val realtimeSendTimeout: RealtimeSendTimeout,
    private val tomcatSocketFinder: TomcatSocketFinder,
) : EventStreamControllerDocs {
    @GetMapping("/stream")
    override fun openEventStream(
        @AuthenticationPrincipal userId: UUID,
        @RequestParam connectionId: UUID,
        @RequestParam(required = false) roomId: UUID?,
        @RequestParam(required = false) postId: UUID?,
        @RequestParam(required = false) linkId: UUID?,
        request: HttpServletRequest,
    ): SseEmitter {
        val socketChannel = tomcatSocketFinder.findSocketChannel(request)
        val connection =
            realtimeConnectionRegistry.openConnection(userId, connectionId, roomId, postId, linkId) { send ->
                realtimeSendTimeout.sendWithinTimeout(socketChannel, send)
            }
        request.setAttribute(CONNECTION_ATTRIBUTE, connection)
        return connection.emitter
    }

    // 요청 스레드에서 첫 전송이 실패하면 서블릿 컨테이너가 연결이 끝났다고 알리지 않아, 등록을 직접 지운다.
    @ExceptionHandler(AsyncRequestNotUsableException::class)
    fun removeDisconnectedConnection(request: HttpServletRequest) {
        val connection = request.getAttribute(CONNECTION_ATTRIBUTE) as? RealtimeConnection ?: return
        realtimeConnectionRegistry.remove(connection)
    }

    private companion object {
        const val CONNECTION_ATTRIBUTE = "realtimeConnection"
    }
}
