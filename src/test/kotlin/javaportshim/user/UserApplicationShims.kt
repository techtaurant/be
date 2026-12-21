package com.techtaurant.mainserver.user.application

import com.techtaurant.mainserver.attachment.application.AttachmentService
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.link.infrastructure.out.UserLinkRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.dto.UpdateUserRequest
import com.techtaurant.mainserver.user.dto.UserResponse
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserTokenRepository
import java.util.UUID

// Java로 옮긴 타입을 Kotlin 테스트가 예전 호출 모양 그대로 부를 수 있게 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.
// 생성자 shim에 타입 파라미터를 둔 것은 위치 인자 호출이 Java 생성자로 가게 하려는 것이다. 제네릭이 아닌 후보가 우선하므로 이름 붙인 인자 호출과 인자를 생략한 호출만 이 함수로 온다.

fun <T : UserRepository> CompanyAdminService(
    userRepository: T,
    userTokenRepository: UserTokenRepository,
    jwtTokenProvider: JwtTokenProvider,
    attachmentService: AttachmentService,
    userResponseAssembler: UserResponseAssembler,
    postRepository: PostRepository,
    userLinkRepository: UserLinkRepository,
    linkRepository: LinkRepository,
): CompanyAdminService =
    CompanyAdminService(
        userRepository,
        userTokenRepository,
        jwtTokenProvider,
        attachmentService,
        userResponseAssembler,
        postRepository,
        userLinkRepository,
        linkRepository,
    )

// Kotlin 주 생성자에 있던 기본값이다. main에는 인자를 생략해 부르는 곳이 없어 Java에는 생성자를 하나만 두었다.
fun <T : AttachmentService> UserProfileImageResolver(
    attachmentService: T,
    defaultUserThumbnailUrl: String = "/static/images/user-thumbnail.png",
    baseUrl: String = "http://localhost:8080",
): UserProfileImageResolver = UserProfileImageResolver(attachmentService, defaultUserThumbnailUrl, baseUrl)

fun <T : UserRepository> UserWriteService(
    userRepository: T,
    attachmentService: AttachmentService,
    userResponseAssembler: UserResponseAssembler,
    userTokenRepository: UserTokenRepository,
): UserWriteService = UserWriteService(userRepository, attachmentService, userResponseAssembler, userTokenRepository)

fun UserWriteService.updateMe(
    userId: UUID,
    request: UpdateUserRequest,
): UserResponse = this.updateMe(userId, request)
