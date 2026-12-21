package com.techtaurant.mainserver.user.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;

import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class UserUniqueNameServiceTest {
    private final UserRepository userRepository = strictMock(UserRepository.class);
    private UserUniqueNameService userUniqueNameService;

    @BeforeEach
    void setUp() {
        userUniqueNameService = new UserUniqueNameService(userRepository);
    }

    @Test
    @DisplayName("닉네임이 유니크하면 원래 이름으로 바로 저장한다")
    void save_with_original_name_when_user_name_is_unique() {
        List<String> attemptedNames = new ArrayList<>();

        doAnswer(invocation -> {
                    User user = invocation.getArgument(0);
                    attemptedNames.add(user.getName());
                    return user;
                })
                .when(userRepository)
                .save(any());

        User savedUser = userUniqueNameService.saveNewUser(User.builder()
                .name("unique-name")
                .email("unique@test.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("google-identifier")
                .role(UserRole.USER)
                .profileImageUrl("")
                .build());

        assertEquals(List.of("unique-name"), attemptedNames);
        assertEquals("unique-name", savedUser.getName());
    }

    @Test
    @DisplayName("닉네임 유니크 제약 충돌 시 랜덤 닉네임으로 재시도한다")
    void retry_with_random_name_when_duplicate_user_name_occurs() {
        List<String> attemptedNames = new ArrayList<>();

        doAnswer(invocation -> {
                    User user = invocation.getArgument(0);
                    attemptedNames.add(user.getName());

                    if (attemptedNames.size() == 1) {
                        throw new DataIntegrityViolationException(
                                "duplicate key value violates unique constraint \"uk_users_name\"");
                    }

                    return user;
                })
                .when(userRepository)
                .save(any());

        User savedUser = userUniqueNameService.saveNewUser(User.builder()
                .name("duplicate-name")
                .email("duplicate@test.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("google-identifier")
                .role(UserRole.USER)
                .profileImageUrl("")
                .build());

        assertEquals(2, attemptedNames.size());
        assertEquals("duplicate-name", attemptedNames.get(0));
        assertNotEquals("duplicate-name", attemptedNames.get(attemptedNames.size() - 1));
        assertEquals(12, attemptedNames.get(attemptedNames.size() - 1).length());
        assertEquals(attemptedNames.get(attemptedNames.size() - 1), savedUser.getName());
    }

    @Test
    @DisplayName("다른 유니크 제약 충돌은 재시도하지 않고 그대로 예외를 던진다")
    void rethrow_when_other_unique_constraint_occurs() {
        doThrow(new DataIntegrityViolationException(
                        "duplicate key value violates unique constraint \"users_identifier_provider_key\""))
                .when(userRepository)
                .save(any());

        DataIntegrityViolationException exception = assertThrows(
                DataIntegrityViolationException.class,
                () -> userUniqueNameService.saveNewUser(User.builder()
                        .name("duplicate-name")
                        .email("duplicate@test.com")
                        .provider(OAuthProvider.GOOGLE)
                        .identifier("google-identifier")
                        .role(UserRole.USER)
                        .profileImageUrl("")
                        .build()));

        assertTrue(Objects.requireNonNull(exception.getMessage()).contains("users_identifier_provider_key"));
    }
}
