package com.techtaurant.mainserver.user.application;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.user.dto.UserResponse;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserStatus;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UserReadService {
    private final UserRepository userRepository;
    private final UserResponseAssembler userResponseAssembler;

    public UserResponse getMe(UUID userId) {
        // SecurityContext에서 userId를 받아 DB에서 User 조회
        User user = userRepository.findById(userId).orElseThrow(() -> new ApiException(UserStatus.ID_NOT_FOUND));
        return userResponseAssembler.assemble(user);
    }

    public List<UserResponse> searchByName(String name) {
        List<User> users = userRepository.findByNameContainingIgnoreCaseOrderByNameAsc(name);
        return userResponseAssembler.assemble(users);
    }
}
