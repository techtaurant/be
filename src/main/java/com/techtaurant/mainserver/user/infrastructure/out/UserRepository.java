package com.techtaurant.mainserver.user.infrastructure.out;

import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface UserRepository extends Repository<User, UUID>, UserRepositoryCustom {
    @Override
    Optional<User> findById(UUID id);

    @Override
    List<User> findAllById(Iterable<UUID> ids);

    @Override
    User findByIdentifierAndProvider(String identifier, OAuthProvider provider);

    @Override
    List<User> findByNameContainingIgnoreCaseOrderByNameAsc(String name);

    @Override
    List<User> findAllByRoleOrderByNameAsc(UserRole role);
}
