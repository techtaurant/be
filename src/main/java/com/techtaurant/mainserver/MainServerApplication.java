package com.techtaurant.mainserver;

import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@ConfigurationPropertiesScan
@SpringBootApplication
public class MainServerApplication {
    private static final String UTC_TIME_ZONE_ID = "UTC";

    static {
        useUtcTimeZone();
    }

    public static void main(String[] args) {
        useUtcTimeZone();
        SpringApplication.run(MainServerApplication.class, args);
    }

    private static void useUtcTimeZone() {
        TimeZone.setDefault(TimeZone.getTimeZone(UTC_TIME_ZONE_ID));
    }
}
