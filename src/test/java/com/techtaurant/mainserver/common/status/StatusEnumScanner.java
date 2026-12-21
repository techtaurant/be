package com.techtaurant.mainserver.common.status;

import java.net.URL;
import java.security.CodeSource;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;

final class StatusEnumScanner {
    private static final String BASE_PACKAGE = "com.techtaurant.mainserver";
    private static final List<String> MAIN_CLASSES_PATHS = List.of("/classes/kotlin/main/", "/classes/java/main/");

    private StatusEnumScanner() {}

    /**
     * 운영 코드에 선언된 StatusIfs 구현 enum을 모두 찾는다.
     * 새 도메인 enum이 추가돼도 상태 코드 검사 테스트가 자동으로 포함하도록 클래스패스를 스캔한다.
     */
    static List<Class<? extends StatusIfs>> scanStatusEnums() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false) {
            @Override
            protected boolean isCandidateComponent(AnnotatedBeanDefinition beanDefinition) {
                return true;
            }
        };
        scanner.addIncludeFilter(new AssignableTypeFilter(StatusIfs.class));

        List<Class<?>> candidates = new ArrayList<>();
        for (BeanDefinition candidateComponent : scanner.findCandidateComponents(BASE_PACKAGE)) {
            String beanClassName = candidateComponent.getBeanClassName();
            if (beanClassName != null) {
                candidates.add(Class.forName(beanClassName));
            }
        }

        List<Class<? extends StatusIfs>> statusEnums = new ArrayList<>();
        for (Class<?> candidate : candidates) {
            if (candidate.isEnum() && isProductionClass(candidate)) {
                @SuppressWarnings("unchecked")
                Class<? extends StatusIfs> statusEnum = (Class<? extends StatusIfs>) candidate;
                statusEnums.add(statusEnum);
            }
        }
        return statusEnums;
    }

    private static boolean isProductionClass(Class<?> candidate) {
        ProtectionDomain protectionDomain = candidate.getProtectionDomain();
        if (protectionDomain == null) {
            return false;
        }
        CodeSource codeSource = protectionDomain.getCodeSource();
        if (codeSource == null) {
            return false;
        }
        URL location = codeSource.getLocation();
        if (location == null) {
            return false;
        }
        String classLocation = location.getPath();
        if (classLocation == null) {
            return false;
        }
        return MAIN_CLASSES_PATHS.stream().anyMatch(classLocation::contains);
    }
}
