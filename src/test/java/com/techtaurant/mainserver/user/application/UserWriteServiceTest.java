package com.techtaurant.mainserver.user.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.techtaurant.mainserver.attachment.application.AttachmentService;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.dto.UpdateUserRequest;
import com.techtaurant.mainserver.user.dto.UserResponse;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.enums.UserStatus;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import com.techtaurant.mainserver.user.infrastructure.out.UserTokenRepository;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class UserWriteServiceTest {
    private final UserRepository userRepository = strictMock(UserRepository.class);
    private final AttachmentService attachmentService = strictMock(AttachmentService.class);
    private final UserResponseAssembler userResponseAssembler = strictMock(UserResponseAssembler.class);
    private final UserTokenRepository userTokenRepository = strictMock(UserTokenRepository.class);

    private final UserWriteService userWriteService =
            new UserWriteService(userRepository, attachmentService, userResponseAssembler, userTokenRepository);

    private User user;

    @BeforeEach
    void setUp() {
        user = User.builder()
                .name("기존이름")
                .email("user@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("google-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/default-profile.jpg")
                .build();
        user.setId(UUID.randomUUID());

        doReturn(Optional.of(user)).when(userRepository).findById(Objects.requireNonNull(user.getId()));
        doAnswer(invocation -> {
                    User targetUser = invocation.getArgument(0);
                    return UserResponse.from(targetUser, targetUser.getProfileImageUrl());
                })
                .when(userResponseAssembler)
                .assemble(any(User.class));
        doAnswer(invocation -> invocation.getArgument(0)).when(userRepository).save(any());
        doReturn(0L).when(userTokenRepository).deleteAllByUserId(any());
        doNothing().when(attachmentService).confirmAttachmentsByIds(any(), any(), any());
        doNothing().when(attachmentService).deleteOrphanedAttachmentsByIds(any(), any(), any());
    }

    @Test
    @DisplayName("이름만 수정하면 공백을 제거하고 attachment 작업은 수행하지 않는다")
    void updateMe_nameOnly_updatesTrimmedName() {
        UserResponse response = userWriteService.updateMe(
                Objects.requireNonNull(user.getId()),
                UpdateUserRequest.builder().name("  새이름  ").build());

        assertThat(user.getName()).isEqualTo("새이름");
        assertThat(response.getName()).isEqualTo("새이름");

        verify(attachmentService, never()).confirmAttachmentsByIds(any(), any(), any());
        verify(attachmentService, never()).deleteOrphanedAttachmentsByIds(any(), any(), any());
    }

    @Test
    @DisplayName("서비스 프로필 이미지를 설정하면 USER attachment를 확정하고 해당 ID만 유지한다")
    void updateMe_serviceProfileImage_confirmsAndKeepsAttachment() {
        UUID attachmentId = UUID.randomUUID();

        userWriteService.updateMe(
                Objects.requireNonNull(user.getId()),
                UpdateUserRequest.builder()
                        .serviceProfileImageAttachmentId(attachmentId.toString())
                        .build());

        assertThat(user.getServiceProfileImageAttachmentId()).isEqualTo(attachmentId);
        verify(attachmentService, atLeastOnce())
                .confirmAttachmentsByIds(
                        Objects.requireNonNull(user.getId()), AttachmentReferenceType.USER, List.of(attachmentId));
        verify(attachmentService, atLeastOnce())
                .deleteOrphanedAttachmentsByIds(
                        Objects.requireNonNull(user.getId()), AttachmentReferenceType.USER, List.of(attachmentId));
    }

    @Test
    @DisplayName("서비스 프로필 이미지에 null을 보내면 기존 attachment 연결을 유지한다")
    void updateMe_nullServiceProfileImage_keepsAttachment() {
        UUID existingAttachmentId = UUID.randomUUID();
        user.setServiceProfileImageAttachmentId(existingAttachmentId);

        // given

        // when
        userWriteService.updateMe(
                Objects.requireNonNull(user.getId()),
                UpdateUserRequest.builder()
                        .serviceProfileImageAttachmentId(null)
                        .build());

        // then
        assertThat(user.getServiceProfileImageAttachmentId()).isEqualTo(existingAttachmentId);
        verify(attachmentService, never()).confirmAttachmentsByIds(any(), any(), any());
        verify(attachmentService, never()).deleteOrphanedAttachmentsByIds(any(), any(), any());
    }

    @Test
    @DisplayName("이름이 공백만 있으면 BAD_REQUEST 예외를 던진다")
    void updateMe_blankName_throwsBadRequest() {
        assertThatThrownBy(() -> userWriteService.updateMe(
                        Objects.requireNonNull(user.getId()),
                        UpdateUserRequest.builder().name("   ").build()))
                .isInstanceOf(ApiException.class)
                .hasMessage("이름은 공백일 수 없습니다");
    }

    @Test
    @DisplayName("중복 닉네임으로 수정하면 중복 닉네임 예외를 던진다")
    void updateMe_duplicateName_throwsConflictApiException() {
        // given
        doThrow(new DataIntegrityViolationException("duplicate key value violates unique constraint \"uk_users_name\""))
                .when(userRepository)
                .save(any());

        // when & then
        assertThatThrownBy(() -> userWriteService.updateMe(
                        Objects.requireNonNull(user.getId()),
                        UpdateUserRequest.builder().name("중복닉네임").build()))
                .isInstanceOf(ApiException.class)
                .extracting(thrown -> ((ApiException) thrown).getStatus())
                .isEqualTo(UserStatus.USER_NAME_ALREADY_EXISTS);
    }

    @Test
    @DisplayName("역할 변경 메서드는 대상 사용자를 ADMIN으로 변경한다")
    void updateUserRole_updatesRole() throws ReflectiveOperationException {
        Method method = Arrays.stream(UserWriteService.class.getDeclaredMethods())
                .filter(function -> function.getName().equals("updateUserRole"))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("updateUserRole 메서드가 없습니다"));

        method.invoke(userWriteService, Objects.requireNonNull(user.getId()), UserRole.ADMIN);

        assertThat(user.getRole()).isEqualTo(UserRole.ADMIN);
        verify(userTokenRepository, atLeastOnce()).deleteAllByUserId(Objects.requireNonNull(user.getId()));
    }

    @Test
    @DisplayName("역할이 변경되지 않으면 영구 토큰을 삭제하지 않는다")
    void updateUserRole_sameRole_keepsPermanentToken() throws ReflectiveOperationException {
        Method method = Arrays.stream(UserWriteService.class.getDeclaredMethods())
                .filter(function -> function.getName().equals("updateUserRole"))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("updateUserRole 메서드가 없습니다"));

        method.invoke(userWriteService, Objects.requireNonNull(user.getId()), UserRole.USER);

        assertThat(user.getRole()).isEqualTo(UserRole.USER);
        verify(userTokenRepository, never()).deleteAllByUserId(any());
    }

    @Test
    @DisplayName("역할 변경 대상 사용자가 없으면 USER_NOT_FOUND 예외를 던진다")
    void updateUserRole_missingUser_throwsUserNotFound() {
        Method method = Arrays.stream(UserWriteService.class.getDeclaredMethods())
                .filter(function -> function.getName().equals("updateUserRole"))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("updateUserRole 메서드가 없습니다"));
        UUID missingUserId = UUID.randomUUID();
        doReturn(Optional.empty()).when(userRepository).findById(missingUserId);

        assertThatThrownBy(() -> method.invoke(userWriteService, missingUserId, UserRole.ADMIN))
                .hasCauseInstanceOf(ApiException.class)
                .extracting(thrown -> ((ApiException) thrown.getCause()).getStatus())
                .isEqualTo(UserStatus.USER_NOT_FOUND);
    }
}
