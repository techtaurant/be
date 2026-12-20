package com.techtaurant.mainserver.common.base;

import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;

@Getter
@Setter
public class EntityBase {
    private UUID id;

    @NonNull
    private Instant createdAt = Instant.now();

    @NonNull
    private Instant updatedAt = Instant.now();

    protected EntityBase() {}
}
