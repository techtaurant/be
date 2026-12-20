package com.techtaurant.mainserver.config;

import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

public class LocalOtelDisableEnvironmentPostProcessor implements EnvironmentPostProcessor {
    private static final String PROPERTY_SOURCE_NAME = "localOtelDisableOverrides";
    private static final String APP_ENVIRONMENT_PROPERTY = "app.environment";
    private static final String LOCAL_ENVIRONMENT = "local";
    private static final String OTEL_SDK_DISABLED_PROPERTY = "otel.sdk.disabled";
    private static final String OTEL_TRACES_EXPORTER_PROPERTY = "otel.traces.exporter";
    private static final String OTEL_LOGS_EXPORTER_PROPERTY = "otel.logs.exporter";
    private static final String TRUE_VALUE = "true";
    private static final String NONE_VALUE = "none";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String appEnvironment = environment.getProperty(APP_ENVIRONMENT_PROPERTY);
        if (appEnvironment != null) {
            appEnvironment = UnicodeWhitespace.trim(appEnvironment);
        }
        if (appEnvironment == null || !appEnvironment.equalsIgnoreCase(LOCAL_ENVIRONMENT)) {
            return;
        }

        Map<String, Object> localOtelDisableOverrides = new LinkedHashMap<>();
        localOtelDisableOverrides.put(OTEL_SDK_DISABLED_PROPERTY, TRUE_VALUE);
        localOtelDisableOverrides.put(OTEL_TRACES_EXPORTER_PROPERTY, NONE_VALUE);
        localOtelDisableOverrides.put(OTEL_LOGS_EXPORTER_PROPERTY, NONE_VALUE);
        environment
                .getPropertySources()
                .addFirst(new MapPropertySource(PROPERTY_SOURCE_NAME, localOtelDisableOverrides));
    }
}
