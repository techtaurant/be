package com.techtaurant.mainserver.security.config;

import lombok.SneakyThrows;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.autoconfigure.security.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;

@Configuration
public class MonitoringSecurityConfig {
    private final String metricsUsername;
    private final String metricsPassword;
    private final TransactionIdMdcFilter transactionIdMdcFilter;

    public MonitoringSecurityConfig(
            @Value("${monitoring.metrics.username:prometheus}") String metricsUsername,
            @Value("${monitoring.metrics.password:change-me-prometheus-password}") String metricsPassword,
            TransactionIdMdcFilter transactionIdMdcFilter) {
        this.metricsUsername = metricsUsername;
        this.metricsPassword = metricsPassword;
        this.transactionIdMdcFilter = transactionIdMdcFilter;
    }

    @Bean
    @Order(0)
    @SneakyThrows(Exception.class)
    public SecurityFilterChain actuatorSecurityFilterChain(HttpSecurity http) {
        return http.securityMatcher(EndpointRequest.to("health", "prometheus"))
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(EndpointRequest.to("health"))
                        .permitAll()
                        .requestMatchers(EndpointRequest.to("prometheus"))
                        .hasRole("PROMETHEUS"))
                .httpBasic(Customizer.withDefaults())
                .addFilterBefore(transactionIdMdcFilter, BasicAuthenticationFilter.class)
                .build();
    }

    @Bean
    public UserDetailsService metricsUserDetailsService(PasswordEncoder passwordEncoder) {
        UserDetails metricsUser = User.withUsername(metricsUsername)
                .password(passwordEncoder.encode(metricsPassword))
                .roles("PROMETHEUS")
                .build();

        return new InMemoryUserDetailsManager(metricsUser);
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}
