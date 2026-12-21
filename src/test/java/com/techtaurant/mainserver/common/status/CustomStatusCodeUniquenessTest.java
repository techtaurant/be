package com.techtaurant.mainserver.common.status;

import static com.techtaurant.mainserver.common.status.StatusEnumScanner.scanStatusEnums;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("커스텀 상태 코드 유일성 테스트")
class CustomStatusCodeUniquenessTest {
    private static final int KNOWN_STATUS_ENUM_COUNT = 10;

    @Test
    @DisplayName("도메인 상태 enum은 서로 겹치지 않는 커스텀 상태 코드를 사용한다")
    void customStatusCodes_shouldNotOverlapAcrossDomains() throws ClassNotFoundException {
        List<Class<? extends StatusIfs>> statusEnums = scanStatusEnums();

        assertThat(statusEnums)
                .describedAs("StatusIfs 구현 enum을 스캔하지 못하면 중복 검사가 무의미해진다")
                .hasSizeGreaterThanOrEqualTo(KNOWN_STATUS_ENUM_COUNT);

        Map<Integer, List<String>> ownersByCustomStatusCode = new LinkedHashMap<>();
        for (Class<? extends StatusIfs> statusEnum : statusEnums) {
            for (StatusIfs status : statusEnum.getEnumConstants()) {
                ownersByCustomStatusCode
                        .computeIfAbsent(status.getCustomStatusCode(), customStatusCode -> new ArrayList<>())
                        .add(describe(status));
            }
        }
        Map<Integer, List<String>> duplicatedCodes = new LinkedHashMap<>();
        ownersByCustomStatusCode.forEach((customStatusCode, owners) -> {
            if (owners.size() > 1) {
                duplicatedCodes.put(customStatusCode, owners);
            }
        });

        assertThat(duplicatedCodes)
                .describedAs("같은 커스텀 상태 코드를 여러 도메인이 사용하면 클라이언트가 에러를 구분할 수 없다")
                .isEmpty();
    }

    private String describe(StatusIfs status) {
        Enum<?> constant = (Enum<?>) status;
        return constant.getDeclaringClass().getSimpleName() + "." + constant.name();
    }
}
