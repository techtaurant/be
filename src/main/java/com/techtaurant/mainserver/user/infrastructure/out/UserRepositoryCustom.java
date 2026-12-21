package com.techtaurant.mainserver.user.infrastructure.out;

import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepositoryCustom {
    Optional<User> findById(UUID id);

    List<User> findAllById(Iterable<UUID> ids);

    List<User> findAll();

    boolean existsById(UUID id);

    long count();

    User save(User user);

    User saveAndFlush(User user);

    void delete(User user);

    void deleteAllInBatch();

    User findByIdentifierAndProvider(String identifier, OAuthProvider provider);

    List<User> findByNameContainingIgnoreCaseOrderByNameAsc(String name);

    List<User> findAllByRoleOrderByNameAsc(UserRole role);
}
