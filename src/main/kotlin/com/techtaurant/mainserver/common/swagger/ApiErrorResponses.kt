package com.techtaurant.mainserver.common.swagger

import com.techtaurant.mainserver.agent.enums.AgentStatus
import com.techtaurant.mainserver.comment.enums.CommentStatus
import com.techtaurant.mainserver.common.lock.LockStatus
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.link.enums.LinkStatus
import com.techtaurant.mainserver.message.enums.MessageStatus
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.post.enums.PostStatus
import com.techtaurant.mainserver.post.enums.TagStatus
import com.techtaurant.mainserver.realtime.enums.RealtimeStatus
import com.techtaurant.mainserver.room.enums.RoomStatus
import com.techtaurant.mainserver.security.jwt.JwtStatus
import com.techtaurant.mainserver.security.oauth.status.OAuthStatus
import com.techtaurant.mainserver.series.enums.SeriesStatus
import com.techtaurant.mainserver.user.enums.UserStatus

@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class ApiErrorResponses(
    val agents: Array<AgentStatus> = [],
    val comments: Array<CommentStatus> = [],
    val defaults: Array<DefaultStatus> = [],
    val jwts: Array<JwtStatus> = [],
    val links: Array<LinkStatus> = [],
    val locks: Array<LockStatus> = [],
    val messages: Array<MessageStatus> = [],
    val oauths: Array<OAuthStatus> = [],
    val organizations: Array<OrganizationStatus> = [],
    val posts: Array<PostStatus> = [],
    val realtimes: Array<RealtimeStatus> = [],
    val rooms: Array<RoomStatus> = [],
    val series: Array<SeriesStatus> = [],
    val tags: Array<TagStatus> = [],
    val users: Array<UserStatus> = [],
    val includeAuthenticationErrors: Boolean = false,
    val includeValidationError: Boolean = false,
)
