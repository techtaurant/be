package com.techtaurant.mainserver.config;

import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

public class ProductionToolingDisableEnvironmentPostProcessor implements EnvironmentPostProcessor {
    private static final String PROPERTY_SOURCE_NAME = "productionToolingDisableOverrides";
    private static final String APP_ENVIRONMENT_PROPERTY = "app.environment";
    private static final String PROD_ENVIRONMENT = "prod";
    private static final String SPRINGDOC_API_DOCS_ENABLED_PROPERTY = "springdoc.api-docs.enabled";
    private static final String SPRINGDOC_SWAGGER_UI_ENABLED_PROPERTY = "springdoc.swagger-ui.enabled";
    private static final String P6SPY_ENABLE_LOGGING_PROPERTY = "decorator.datasource.p6spy.enable-logging";
    private static final String FALSE_VALUE = "false";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String appEnvironment = environment.getProperty(APP_ENVIRONMENT_PROPERTY);
        if (appEnvironment != null) {
            appEnvironment = UnicodeWhitespace.trim(appEnvironment);
        }
        if (appEnvironment == null || !appEnvironment.equalsIgnoreCase(PROD_ENVIRONMENT)) {
            return;
        }

        Map<String, Object> productionToolingDisableOverrides = new LinkedHashMap<>();
        productionToolingDisableOverrides.put(SPRINGDOC_API_DOCS_ENABLED_PROPERTY, FALSE_VALUE);
        productionToolingDisableOverrides.put(SPRINGDOC_SWAGGER_UI_ENABLED_PROPERTY, FALSE_VALUE);
        productionToolingDisableOverrides.put(P6SPY_ENABLE_LOGGING_PROPERTY, FALSE_VALUE);
        environment
                .getPropertySources()
                .addFirst(new MapPropertySource(PROPERTY_SOURCE_NAME, productionToolingDisableOverrides));
    }
}
