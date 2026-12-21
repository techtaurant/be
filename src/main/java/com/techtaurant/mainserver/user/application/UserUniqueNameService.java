package com.techtaurant.mainserver.user.application;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.common.status.DefaultStatus;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.security.SecureRandom;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UserUniqueNameService {
    private static final int MAX_SAVE_ATTEMPTS = 5;
    private static final int RANDOM_NAME_LENGTH = 12;
    private static final String USER_NAME_UNIQUE_CONSTRAINT = "uk_users_name";
    private static final char[] RANDOM_NAME_CHARACTERS = "abcdefghijklmnopqrstuvwxyz0123456789".toCharArray();
    private static final SecureRandom secureRandom = new SecureRandom();

    private final UserRepository userRepository;

    public User saveNewUser(User user) {
        User userToSave = user;

        for (int attempt = 0; attempt < MAX_SAVE_ATTEMPTS; attempt++) {
            try {
                return userRepository.save(userToSave);
            } catch (DataIntegrityViolationException exception) {
                if (!isUserNameUniqueConstraintViolation(exception) || attempt == MAX_SAVE_ATTEMPTS - 1) {
                    throw exception;
                }
                userToSave.setName(generateRandomName());
            }
        }

        throw new ApiException(DefaultStatus.SERVER_ERROR, "사용자 저장 재시도 횟수를 초과했습니다");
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

    private String generateRandomName() {
        StringBuilder randomName = new StringBuilder(RANDOM_NAME_LENGTH);
        for (int index = 0; index < RANDOM_NAME_LENGTH; index++) {
            randomName.append(RANDOM_NAME_CHARACTERS[secureRandom.nextInt(RANDOM_NAME_CHARACTERS.length)]);
        }
        return randomName.toString();
    }
}
