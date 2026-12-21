package com.techtaurant.mainserver.common.policy

// Java로 옮긴 타입을 Kotlin 테스트가 예전 생성자 모양 그대로 부를 수 있게 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.
// 타입 파라미터를 둔 것은 위치 인자 호출이 Java 생성자로 가게 하려는 것이다. 제네릭이 아닌 후보가 우선하므로 이름 붙인 인자 호출만 이 함수로 온다.

fun <T : Number> TemporaryContentRetention(retentionDays: T): TemporaryContentRetention = TemporaryContentRetention(retentionDays.toLong())
