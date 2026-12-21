package com.techtaurant.mainserver.user.application;

import com.techtaurant.mainserver.attachment.application.AttachmentService;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.common.status.DefaultStatus;
import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import com.techtaurant.mainserver.user.dto.UpdateUserRequest;
import com.techtaurant.mainserver.user.dto.UpdateUserRoleResponse;
import com.techtaurant.mainserver.user.dto.UserResponse;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.enums.UserStatus;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import com.techtaurant.mainserver.user.infrastructure.out.UserTokenRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserWriteService {
    private static final String USER_NAME_UNIQUE_CONSTRAINT = "uk_users_name";

    private final UserRepository userRepository;
    private final AttachmentService attachmentService;
    private final UserResponseAssembler userResponseAssembler;
    private final UserTokenRepository userTokenRepository;

    @Transactional
    public UserResponse updateMe(UUID userId, UpdateUserRequest request) {
        User user = userRepository.findById(userId).orElseThrow(() -> new ApiException(UserStatus.ID_NOT_FOUND));

        String requestedName = request.getName();
        if (requestedName != null) {
            String normalizedName = UnicodeWhitespace.trim(requestedName);
            if (normalizedName.isEmpty()) {
                throw new ApiException(DefaultStatus.BAD_REQUEST, "이름은 공백일 수 없습니다");
            }
            user.setName(normalizedName);
        }

        if (request.hasServiceProfileImageAttachmentId()) {
            UUID attachmentId = request.parseServiceProfileImageAttachmentId();
            user.setServiceProfileImageAttachmentId(attachmentId);

            if (attachmentId != null) {
                attachmentService.confirmAttachmentsByIds(userId, AttachmentReferenceType.USER, List.of(attachmentId));
            }

            attachmentService.deleteOrphanedAttachmentsByIds(
                    userId, AttachmentReferenceType.USER, attachmentId != null ? List.of(attachmentId) : List.of());
        }

        if (request.getName() != null || request.hasServiceProfileImageAttachmentId()) {
            try {
                userRepository.save(user);
            } catch (DataIntegrityViolationException exception) {
                if (request.getName() != null && isUserNameUniqueConstraintViolation(exception)) {
                    throw new ApiException(UserStatus.USER_NAME_ALREADY_EXISTS);
                }
                throw exception;
            }
        }

        return userResponseAssembler.assemble(user);
    }

    @Transactional
    public UpdateUserRoleResponse updateUserRole(UUID targetUserId, UserRole role) {
        User user =
                userRepository.findById(targetUserId).orElseThrow(() -> new ApiException(UserStatus.USER_NOT_FOUND));

        revokePermanentTokensOnRoleChange(targetUserId, user.getRole(), role);
        user.setRole(role);
        userRepository.save(user);

        return UpdateUserRoleResponse.from(user);
    }

    private void revokePermanentTokensOnRoleChange(UUID targetUserId, UserRole currentRole, UserRole requestedRole) {
        if (currentRole != requestedRole) {
            userTokenRepository.deleteAllByUserId(targetUserId);
        }
    }

    private boolean isUserNameUniqueConstraintViolation(DataIntegrityViolationException exception) {
        Throwable current = exception;
        while (current != null) {
            String message = current.getMessage();
            if (message != null && containsIgnoreCase(message, USER_NAME_UNIQUE_CONSTRAINT)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    // Kotlin의 contains(ignoreCase = true)와 같은 문자 단위 비교(regionMatches)를 유지한다.
    private static boolean containsIgnoreCase(String text, String keyword) {
        for (int startIndex = 0; startIndex <= text.length() - keyword.length(); startIndex++) {
            if (text.regionMatches(true, startIndex, keyword, 0, keyword.length())) {
                return true;
            }
        }
        return false;
    }
}
