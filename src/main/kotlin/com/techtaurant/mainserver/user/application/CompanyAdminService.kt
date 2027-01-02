package com.techtaurant.mainserver.user.application

import com.techtaurant.mainserver.attachment.application.AttachmentService
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.link.infrastructure.out.UserLinkRepository
import com.techtaurant.mainserver.message.application.MessageLikeLogService
import com.techtaurant.mainserver.message.application.MessageRepostService
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.notification.application.NotificationWriteService
import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.dto.CompanyResponse
import com.techtaurant.mainserver.user.dto.CreateCompanyRequest
import com.techtaurant.mainserver.user.dto.CreateUserTokenRequest
import com.techtaurant.mainserver.user.dto.UserTokenResponse
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserToken
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserTokenRepository
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.Optional
import java.util.UUID

@Service
class CompanyAdminService(
    private val userRepository: UserRepository,
    private val userTokenRepository: UserTokenRepository,
    private val jwtTokenProvider: JwtTokenProvider,
    private val attachmentService: AttachmentService,
    private val userResponseAssembler: UserResponseAssembler,
    private val postRepository: PostRepository,
    private val userLinkRepository: UserLinkRepository,
    private val linkRepository: LinkRepository,
    private val messageLikeLogService: MessageLikeLogService,
    private val messageRepostService: MessageRepostService,
    private val messageRepository: MessageRepository,
    private val notificationWriteService: NotificationWriteService,
) {
    @Transactional
    fun createCompany(
        userId: UUID,
        request: CreateCompanyRequest,
    ): CompanyResponse {
        val normalizedName = request.name.trim()
        val normalizedEmail = request.email.trim()

        if (normalizedName.isEmpty()) {
            throw ApiException(DefaultStatus.BAD_REQUEST, "회사 이름은 공백일 수 없습니다")
        }

        if (normalizedEmail.isEmpty()) {
            throw ApiException(DefaultStatus.BAD_REQUEST, "회사 이메일은 공백일 수 없습니다")
        }

        val attachmentId = request.parseServiceProfileImageAttachmentId()
        val company =
            User(
                name = normalizedName,
                email = normalizedEmail,
                provider = OAuthProvider.SYSTEM,
                identifier = "company:${UUID.randomUUID()}",
                role = UserRole.COMPANY,
                profileImageUrl = request.profileImageUrl?.trim().orEmpty(),
            )

        val savedCompany =
            try {
                userRepository.saveAndFlush(company)
            } catch (exception: DataIntegrityViolationException) {
                if (isUserNameUniqueConstraintViolation(exception)) {
                    throw ApiException(UserStatus.USER_NAME_ALREADY_EXISTS)
                }
                throw exception
            }

        if (attachmentId != null) {
            attachmentService.confirmAttachmentsByIds(
                requesterUserId = userId,
                referenceId = savedCompany.id ?: throw ApiException(UserStatus.ID_NOT_FOUND),
                referenceType = AttachmentReferenceType.USER,
                attachmentIds = listOf(attachmentId),
            )
            savedCompany.serviceProfileImageAttachmentId = attachmentId
            userRepository.save(savedCompany)
        }

        return CompanyResponse.from(userResponseAssembler.assemble(savedCompany))
    }

    @Transactional(readOnly = true)
    fun getCompanies(): List<CompanyResponse> {
        return userRepository.findAllByRoleOrderByNameAsc(UserRole.COMPANY)
            .map(userResponseAssembler::assemble)
            .map(CompanyResponse::from)
    }

    @Transactional
    fun createCompanyToken(
        companyUserId: UUID,
        request: CreateUserTokenRequest,
    ): UserTokenResponse {
        val companyUser = getCompanyUser(companyUserId)
        val normalizedName = request.name.trim()

        if (normalizedName.isEmpty()) {
            throw ApiException(DefaultStatus.BAD_REQUEST, "토큰 이름은 공백일 수 없습니다")
        }

        val companyUserIdValue = companyUser.id ?: throw ApiException(UserStatus.ID_NOT_FOUND)
        val token = jwtTokenProvider.createPermanentAccessToken(companyUserIdValue, companyUser.role)

        userTokenRepository.deleteAllByUserId(companyUserIdValue)

        val userToken =
            userTokenRepository.saveAndFlush(
                UserToken(
                    user = companyUser,
                    name = normalizedName,
                    tokenHash = jwtTokenProvider.hashToken(token),
                ),
            )

        return UserTokenResponse.from(userToken, token)
    }

    @Transactional
    fun deleteCompany(companyUserId: UUID) {
        val companyUser = requireCompany(userRepository.findByIdForDelete(companyUserId))
        val posts = postRepository.findAllByAuthorId(companyUserId)

        deleteCompanyAttachments(companyUserId, posts)
        postRepository.deleteAll(posts)
        notificationWriteService.deleteNotificationsByTargets(NotificationTargetType.POST, posts.mapNotNull(Post::id))
        // 글 삭제는 글, 메시지 순서로 잠그므로 글을 지운 뒤에 쓰거나 추천하거나 리포스트한 메시지를 잠근다.
        messageLikeLogService.deleteLikesByUserId(companyUserId)
        messageRepostService.deleteRepostsByUserId(companyUserId)
        // 회사 메시지와 함께 CASCADE로 사라질 답글까지 지운 뒤 남은 링크 참조를 확인한다.
        messageRepository.deleteAllByAuthorId(companyUserId)
        deleteCompanyLinks(companyUserId)

        userRepository.delete(companyUser)
    }

    private fun getCompanyUser(companyUserId: UUID): User = requireCompany(userRepository.findById(companyUserId))

    private fun requireCompany(user: Optional<User>): User =
        user.filter { it.role == UserRole.COMPANY }.orElseThrow { ApiException(UserStatus.COMPANY_NOT_FOUND) }

    private fun deleteCompanyAttachments(
        companyUserId: UUID,
        posts: List<Post>,
    ) {
        attachmentService.deleteAttachmentsByReference(companyUserId, AttachmentReferenceType.USER)

        posts.forEach { post ->
            post.thumbnailImage = null
            val postId = post.id ?: return@forEach
            attachmentService.deleteAttachmentsByReference(postId, AttachmentReferenceType.POST)
        }
    }

    private fun deleteCompanyLinks(companyUserId: UUID) {
        val candidates =
            userLinkRepository.findAllByUserId(companyUserId)
                .map { it.link }
                .filter { it.registrantUserId == null }
                .distinctBy { it.id }
        val referencedIds = linkRepository.findIdsReferencedByMessages(candidates.map { requireNotNull(it.id) })

        // 보존하는 링크는 회사 계정을 삭제할 때 외래 키의 ON DELETE CASCADE로 회사 연결만 끊긴다.
        candidates.filterNot { it.id in referencedIds }.forEach { link ->
            userLinkRepository.deleteAllByLink(link)
            linkRepository.delete(link)
        }
    }
}
