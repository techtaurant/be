package com.techtaurant.mainserver.realtime.dto

import com.fasterxml.jackson.databind.annotation.JsonSerialize
import io.swagger.v3.oas.annotations.media.Schema

// 필드가 없는 타입은 Jackson 애너테이션이 있어야 {}로 직렬화된다.
@JsonSerialize
@Schema(types = ["object"], description = "내용이 없는 실시간 이벤트의 데이터. connected와 heartbeat가 쓴다")
class EmptyEventResponse
