package com.techtaurant.mainserver.link.entity;

import com.techtaurant.mainserver.common.base.EntityBase;
import java.time.LocalDate;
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
public class LinkDailyStats extends EntityBase {
    @NonNull
    private Link link;

    @NonNull
    private LocalDate statDate;

    private long viewCount;

    private long likeCount;

    private long saveCount;
}
