package com.techtaurant.mainserver.user.entity;

import com.techtaurant.mainserver.common.base.EntityBase;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;

@Getter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class UserToken extends EntityBase {
    @NonNull
    private final User user;

    @Setter
    @NonNull
    private String name;

    @Setter
    @NonNull
    private String tokenHash;
}
