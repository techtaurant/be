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

    // Kotlin 생성자의 createdAt 인자에 해당한다. 호출하는 쪽이 계산한 createdAt을 받은 뒤 updatedAt을 계산해, Kotlin처럼 createdAt이 updatedAt보다 늦지 않게
    // 한다.
    protected EntityBase(@NonNull Instant createdAt) {
        this.createdAt = createdAt;
        this.updatedAt = Instant.now();
    }
}
