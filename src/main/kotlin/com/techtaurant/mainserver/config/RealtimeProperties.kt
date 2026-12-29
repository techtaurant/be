package com.techtaurant.mainserver.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

@ConfigurationProperties(prefix = "realtime")
data class RealtimeProperties(
    val connectionLifetime: Duration = Duration.ofMinutes(30),
    val maxConnections: Int = 500,
    val maxConnectionsPerUser: Int = 10,
    val sendTimeout: Duration = Duration.ofSeconds(5),
)
