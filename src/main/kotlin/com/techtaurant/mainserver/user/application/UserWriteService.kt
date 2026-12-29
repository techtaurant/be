package com.techtaurant.mainserver.user.application

import com.techtaurant.mainserver.attachment.application.AttachmentService
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.user.dto.UpdateUserRequest
import com.techtaurant.mainserver.user.dto.UpdateUserRoleResponse
import com.techtaurant.mainserver.user.dto.UserResponse
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserTokenRepository
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class UserWriteService(
    private val userRepository: UserRepository,
    private val attachmentService: AttachmentService,
    private val userResponseAssembler: UserResponseAssembler,
    private val userTokenRepository: UserTokenRepository,
) {
    companion object {
        private const val USER_NAME_UNIQUE_CONSTRAINT = "uk_users_name"
        private const val USER_HANDLE_UNIQUE_CONSTRAINT = "uk_users_handle"
    }

    @Transactional
    fun updateMe(
        userId: UUID,
        request: UpdateUserRequest,
    ): UserResponse {
        // save가 모든 칸을 다시 쓰므로, 겹친 요청이 바꾼 값을 되돌리지 않게 처음부터 행을 잠가 읽는다.
        val user =
            userRepository.findByIdForUpdate(userId).orElseThrow {
                ApiException(UserStatus.ID_NOT_FOUND)
            }

        request.name?.let { updateName(user, it.trim()) }
        request.bio?.let { user.bio = normalizeBio(it) }
        request.handle?.let { updateHandle(user, it.trim().lowercase()) }

        if (request.hasServiceProfileImageAttachmentId()) {
            val attachmentId = request.parseServiceProfileImageAttachmentId()
            user.serviceProfileImageAttachmentId = attachmentId

            if (attachmentId != null) {
                attachmentService.confirmAttachmentsByIds(
                    referenceId = userId,
                    referenceType = AttachmentReferenceType.USER,
                    attachmentIds = listOf(attachmentId),
                )
            }

            attachmentService.deleteOrphanedAttachmentsByIds(
                referenceId = userId,
                referenceType = AttachmentReferenceType.USER,
                keepAttachmentIds = listOfNotNull(attachmentId),
            )
        }

        val hasProfileChange =
            request.name != null || request.bio != null || request.handle != null || request.hasServiceProfileImageAttachmentId()
        if (hasProfileChange) {
            try {
                userRepository.save(user)
            } catch (exception: DataIntegrityViolationException) {
                if (isUniqueConstraintViolation(exception, USER_NAME_UNIQUE_CONSTRAINT)) {
                    throw ApiException(UserStatus.USER_NAME_ALREADY_EXISTS)
                }
                if (isUniqueConstraintViolation(exception, USER_HANDLE_UNIQUE_CONSTRAINT)) {
                    throw ApiException(UserStatus.USER_HANDLE_ALREADY_EXISTS)
                }
                throw exception
            }
        }

        return userResponseAssembler.assemble(user)
    }

    @Transactional
    fun updateUserRole(
        targetUserId: UUID,
        role: UserRole,
    ): UpdateUserRoleResponse {
        val user =
            userRepository.findByIdForUpdate(targetUserId).orElseThrow {
                ApiException(UserStatus.USER_NOT_FOUND)
            }

        revokePermanentTokensOnRoleChange(targetUserId, user.role, role)
        user.role = role
        userRepository.save(user)

        return UpdateUserRoleResponse.from(user)
    }

    private fun updateName(
        user: User,
        trimmedName: String,
    ) {
        // 화면은 사진만 바꿔도 지금 이름을 함께 보내므로, 그대로 온 이름은 30자를 넘어도 받고 저장된 값을 건드리지 않는다.
        if (trimmedName == user.name.trim()) {
            return
        }
        if (trimmedName.isEmpty()) {
            throw ApiException(DefaultStatus.BAD_REQUEST, "이름은 공백일 수 없습니다")
        }
        if (trimmedName.codePointCount(0, trimmedName.length) > User.MAX_NAME_LENGTH) {
            throw ApiException(DefaultStatus.BAD_REQUEST, "이름은 최대 ${User.MAX_NAME_LENGTH}자까지 가능합니다")
        }
        user.name = trimmedName
    }

    private fun normalizeBio(bio: String): String? {
        val trimmedBio = bio.trim()
        if (trimmedBio.codePointCount(0, trimmedBio.length) > User.MAX_BIO_LENGTH) {
            throw ApiException(DefaultStatus.BAD_REQUEST, "소개는 최대 ${User.MAX_BIO_LENGTH}자까지 가능합니다")
        }
        return trimmedBio.ifEmpty { null }
    }

    private fun updateHandle(
        user: User,
        normalizedHandle: String,
    ) {
        // 예약어가 늘기 전에 받은 아이디일 수 있어, 지금 아이디를 그대로 보내면 검사하지 않는다.
        if (normalizedHandle == user.handle) {
            return
        }
        if (!User.HANDLE_FORMAT.matches(normalizedHandle) || normalizedHandle in User.RESERVED_HANDLES) {
            throw ApiException(DefaultStatus.BAD_REQUEST, "사용할 수 없는 아이디입니다")
        }
        user.handle = normalizedHandle
    }

    private fun revokePermanentTokensOnRoleChange(
        targetUserId: UUID,
        currentRole: UserRole,
        requestedRole: UserRole,
    ) {
        if (currentRole != requestedRole) {
            userTokenRepository.deleteAllByUserId(targetUserId)
        }
    }

    private fun isUniqueConstraintViolation(
        exception: DataIntegrityViolationException,
        constraintName: String,
    ): Boolean {
        return generateSequence<Throwable>(exception) { current -> current.cause }
            .mapNotNull { throwable -> throwable.message }
            .any { message -> message.contains(constraintName, ignoreCase = true) }
    }
}
