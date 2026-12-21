package com.techtaurant.mainserver.link.entity;

import com.techtaurant.mainserver.common.base.EntityBase;
import com.techtaurant.mainserver.user.entity.User;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;

@Getter
@Setter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LinkReadLog extends EntityBase {
    @NonNull
    private User user;

    @NonNull
    private Link link;
}
