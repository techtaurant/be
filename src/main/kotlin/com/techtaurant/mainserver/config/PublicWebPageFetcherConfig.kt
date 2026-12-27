package com.techtaurant.mainserver.config

import com.techtaurant.mainserver.link.application.PublicAddressPolicy
import com.techtaurant.mainserver.link.application.PublicWebPageFetcher
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.net.InetAddress

@Configuration
class PublicWebPageFetcherConfig {
    @Bean
    fun publicWebPageFetcher(): PublicWebPageFetcher =
        PublicWebPageFetcher({ host -> InetAddress.getAllByName(host).toList() }, PublicAddressPolicy())
}
