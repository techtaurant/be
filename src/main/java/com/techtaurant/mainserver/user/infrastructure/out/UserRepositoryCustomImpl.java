package com.techtaurant.mainserver.user.infrastructure.out;

import static com.techtaurant.mainserver.common.jooq.PostgresEnumValue.postgresEnumValue;
import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.Users.USERS;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import com.techtaurant.mainserver.jooq.tables.records.UsersRecord;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class UserRepositoryCustomImpl implements UserRepository {
    private final DSLContext dsl;

    @Override
    public Optional<User> findById(UUID id) {
        UsersRecord usersRecord = dsl.selectFrom(USERS).where(USERS.ID.eq(id)).fetchOne();
        return Optional.ofNullable(usersRecord == null ? null : toUser(usersRecord));
    }

    @Override
    public List<User> findAllById(Iterable<UUID> ids) {
        List<UUID> userIds = new ArrayList<>();
        for (UUID id : ids) {
            userIds.add(id);
        }
        if (userIds.isEmpty()) {
            return List.of();
        }

        return dsl.selectFrom(USERS).where(USERS.ID.in(userIds)).fetch().map(this::toUser);
    }

    @Override
    public List<User> findAll() {
        return dsl.selectFrom(USERS).fetch().map(this::toUser);
    }

    @Override
    public boolean existsById(UUID id) {
        return dsl.fetchExists(dsl.selectOne().from(USERS).where(USERS.ID.eq(id)));
    }

    @Override
    public long count() {
        return dsl.fetchCount(USERS);
    }

    @Override
    public User save(User user) {
        UUID userId = user.getId();
        if (userId == null) {
            userId = UuidCreator.getTimeOrderedEpoch();
            user.setId(userId);
        }
        Instant now = Instant.now();

        if (existsById(userId)) {
            update(user, now);
        } else {
            user.setCreatedAt(now);
            user.setUpdatedAt(now);
            dsl.insertInto(USERS)
                    .set(USERS.ID, userId)
                    .set(USERS.NAME, user.getName())
                    .set(USERS.EMAIL, user.getEmail())
                    .set(USERS.PROVIDER, postgresEnumValue("user_provider", user.getProvider()))
                    .set(USERS.IDENTIFIER, user.getIdentifier())
                    .set(USERS.ROLE, postgresEnumValue("user_role", user.getRole()))
                    .set(USERS.PROFILE_IMAGE_URL, user.getProfileImageUrl())
                    .set(USERS.SERVICE_PROFILE_IMAGE_ATTACHMENT_ID, user.getServiceProfileImageAttachmentId())
                    .set(USERS.CREATED_AT_UTC, toUtcOffsetDateTime(now))
                    .set(USERS.UPDATED_AT_UTC, toUtcOffsetDateTime(now))
                    .execute();
        }
        return user;
    }

    @Override
    public User saveAndFlush(User user) {
        return save(user);
    }

    @Override
    public void delete(User user) {
        UUID id = user.getId();
        if (id != null) {
            dsl.deleteFrom(USERS).where(USERS.ID.eq(id)).execute();
        }
    }

    @Override
    public void deleteAllInBatch() {
        dsl.deleteFrom(USERS).execute();
    }

    @Override
    public User findByIdentifierAndProvider(String identifier, OAuthProvider provider) {
        UsersRecord usersRecord = dsl.selectFrom(USERS)
                .where(USERS.IDENTIFIER
                        .eq(identifier)
                        .and(USERS.PROVIDER.eq(postgresEnumValue("user_provider", provider))))
                .fetchOne();
        return usersRecord == null ? null : toUser(usersRecord);
    }

    @Override
    public List<User> findByNameContainingIgnoreCaseOrderByNameAsc(String name) {
        String normalizedName = UnicodeWhitespace.trim(name);
        Field<Double> similarity = DSL.function("similarity", double.class, USERS.NAME, DSL.inline(normalizedName));

        return dsl.selectFrom(USERS)
                .where(USERS.NAME.likeIgnoreCase("%" + normalizedName + "%"))
                .orderBy(similarity.desc(), USERS.NAME.asc())
                .fetch()
                .map(this::toUser);
    }

    @Override
    public List<User> findAllByRoleOrderByNameAsc(UserRole role) {
        return dsl.selectFrom(USERS)
                .where(USERS.ROLE.eq(postgresEnumValue("user_role", role)))
                .orderBy(USERS.NAME.asc())
                .fetch()
                .map(this::toUser);
    }

    private User toUser(UsersRecord usersRecord) {
        String profileImageUrl = usersRecord.getProfileImageUrl();
        User user = User.builder()
                .name(requireNotNull(usersRecord.getName()))
                .email(requireNotNull(usersRecord.getEmail()))
                .provider(OAuthProvider.valueOf(requireNotNull(usersRecord.getProvider())))
                .identifier(requireNotNull(usersRecord.getIdentifier()))
                .role(UserRole.valueOf(requireNotNull(usersRecord.getRole())))
                .profileImageUrl(profileImageUrl == null ? "" : profileImageUrl)
                .serviceProfileImageAttachmentId(usersRecord.getServiceProfileImageAttachmentId())
                .build();
        user.setId(requireNotNull(usersRecord.getId()));
        user.setCreatedAt(requireNotNull(usersRecord.getCreatedAtUtc()).toInstant());
        user.setUpdatedAt(requireNotNull(usersRecord.getUpdatedAtUtc()).toInstant());
        return user;
    }

    private void update(User user, Instant now) {
        UUID userId = requireNotNull(user.getId());
        dsl.update(USERS)
                .set(USERS.NAME, user.getName())
                .set(USERS.EMAIL, user.getEmail())
                .set(USERS.PROVIDER, postgresEnumValue("user_provider", user.getProvider()))
                .set(USERS.IDENTIFIER, user.getIdentifier())
                .set(USERS.ROLE, postgresEnumValue("user_role", user.getRole()))
                .set(USERS.PROFILE_IMAGE_URL, user.getProfileImageUrl())
                .set(USERS.SERVICE_PROFILE_IMAGE_ATTACHMENT_ID, user.getServiceProfileImageAttachmentId())
                .set(USERS.UPDATED_AT_UTC, toUtcOffsetDateTime(now))
                .where(USERS.ID.eq(userId))
                .execute();
        user.setUpdatedAt(now);
    }

    private OffsetDateTime toUtcOffsetDateTime(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
