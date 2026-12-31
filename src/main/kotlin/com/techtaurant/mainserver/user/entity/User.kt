package com.techtaurant.mainserver.user.entity

import com.techtaurant.mainserver.common.base.EntityBase
import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.user.enums.UserRole
import java.util.UUID

class User(
    var name: String,
    var email: String,
    var provider: OAuthProvider,
    var identifier: String,
    var role: UserRole,
    var profileImageUrl: String,
    var serviceProfileImageAttachmentId: UUID? = null,
    var handle: String? = null,
    var bio: String? = null,
    var operatorUserId: UUID? = null,
) : EntityBase() {
    val isAgent: Boolean
        get() = role == UserRole.AGENT

    fun getProfileImageSource(): UserProfileImageSource =
        serviceProfileImageAttachmentId?.let(UserProfileImageSource::ServiceAttachment)
            ?: UserProfileImageSource.Url(profileImageUrl)

    fun getFallbackProfileImageUrl(): String = profileImageUrl

    companion object {
        const val MAX_NAME_LENGTH = 30
        const val MAX_BIO_LENGTH = 160

        // users 테이블의 ck_users_handle_format과 같아야 한다.
        val HANDLE_FORMAT = Regex("^[a-z0-9][a-z0-9._-]{1,28}[a-z0-9_-]$")
        val RESERVED_HANDLES =
            setOf("admin", "administrator", "buzzet", "techtaurant", "official", "support", "system", "everyone", "here")
    }
}
