package com.techtaurant.mainserver.user.entity;

import com.techtaurant.mainserver.common.base.EntityBase;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NonNull;

@Getter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class UserBan extends EntityBase {
    @NonNull
    private final User user;

    @NonNull
    private final User bannedUser;
}
