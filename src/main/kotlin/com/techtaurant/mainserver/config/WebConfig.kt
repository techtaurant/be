package com.techtaurant.mainserver.config

import org.springframework.context.annotation.Configuration
import org.springframework.http.converter.HttpMessageConverter
import org.springframework.http.converter.yaml.MappingJackson2YamlHttpMessageConverter
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

@Configuration
class WebConfig : WebMvcConfigurer {
    override fun addResourceHandlers(registry: ResourceHandlerRegistry) {
        registry.addResourceHandler("/static/images/**")
            .addResourceLocations("classpath:/static/images/")
            .setCachePeriod(3600)
    }

    // springdoc이 가져온 YAML 라이브러리 때문에 Spring이 등록하는 변환기로, spring.jackson 설정을 따르지 않는다.
    override fun extendMessageConverters(converters: MutableList<HttpMessageConverter<*>>) {
        converters.removeIf { it is MappingJackson2YamlHttpMessageConverter }
    }
}
