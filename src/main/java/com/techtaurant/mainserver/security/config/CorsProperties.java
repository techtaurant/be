package com.techtaurant.mainserver.security.config;

import com.google.common.net.InternetDomainName;
import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import java.net.URI;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.web.cors.CorsConfiguration;

@ConfigurationProperties(prefix = "cors")
@Value
@Builder(toBuilder = true)
public class CorsProperties {
    private static final char WILDCARD_CHAR = '*';
    private static final String SCHEME_SEPARATOR = "://";
    private static final String HTTP_SCHEME = "http";
    private static final String HTTPS_SCHEME = "https";
    private static final String DNS_WILDCARD_PREFIX = "*.";
    private static final String IPV6_OPEN_BRACKET = "[";
    private static final char IPV6_CLOSE_BRACKET = ']';
    private static final char PORT_SEPARATOR = ':';
    private static final String ANY_PORT_PATTERN = "[*]";
    private static final char DNS_LABEL_SEPARATOR_CHAR = '-';
    private static final char DOMAIN_SEPARATOR_CHAR = '.';
    private static final int MIN_PORT = 1;
    private static final int MAX_PORT = 65_535;
    private static final int MAX_DNS_LABEL_LENGTH = 63;
    private static final int MAX_DNS_HOST_LENGTH = 253;
    private static final Set<Character> ORIGIN_SUFFIX_OR_USER_INFO_CHARS =
            new LinkedHashSet<>(List.of('/', '?', '#', '@'));

    @Builder.Default
    @NonNull
    String allowedOriginPatterns = "";

    private CorsProperties(@NonNull @DefaultValue("") String allowedOriginPatterns) {
        this.allowedOriginPatterns = allowedOriginPatterns;

        List<String> invalidOriginPatterns = getParsedAllowedOriginPatterns().stream()
                .filter(pattern -> !isValidOriginPattern(pattern))
                .toList();
        if (!invalidOriginPatterns.isEmpty()) {
            throw new IllegalArgumentException("허용되지 않는 CORS origin 패턴입니다: " + invalidOriginPatterns);
        }
    }

    public List<String> getParsedAllowedOriginPatterns() {
        return Arrays.stream(allowedOriginPatterns.split(",", -1))
                .map(pattern -> trimTrailingSlashes(UnicodeWhitespace.trim(pattern)))
                .filter(pattern -> !pattern.isEmpty())
                .toList();
    }

    private boolean isValidOriginPattern(String pattern) {
        int schemeSeparatorIndex = pattern.indexOf(SCHEME_SEPARATOR);
        if (schemeSeparatorIndex <= 0) {
            return false;
        }

        String scheme = pattern.substring(0, schemeSeparatorIndex);
        if (!scheme.equals(HTTP_SCHEME) && !scheme.equals(HTTPS_SCHEME)) {
            return false;
        }

        String authority = pattern.substring(schemeSeparatorIndex + SCHEME_SEPARATOR.length());
        if (authority.isEmpty()
                || authority
                        .chars()
                        .anyMatch(character -> ORIGIN_SUFFIX_OR_USER_INFO_CHARS.contains((char) character))) {
            return false;
        }

        HostAndPort hostAndPort = parseHostAndPort(authority);
        if (hostAndPort == null) {
            return false;
        }
        if (!isValidPortPattern(hostAndPort.getPortPattern())) {
            return false;
        }

        String host = hostAndPort.getHost();
        if (host.startsWith(IPV6_OPEN_BRACKET)) {
            return host.indexOf(WILDCARD_CHAR) < 0 && isValidIpv6Literal(scheme, host, hostAndPort.getPortPattern());
        }

        if (host.indexOf(WILDCARD_CHAR) >= 0) {
            return host.chars().filter(character -> character == WILDCARD_CHAR).count() == 1
                    && host.startsWith(DNS_WILDCARD_PREFIX)
                    && isValidWildcardDnsSuffix(host.substring(DNS_WILDCARD_PREFIX.length()));
        }

        return isValidDnsHost(host);
    }

    private HostAndPort parseHostAndPort(String authority) {
        if (authority.startsWith(IPV6_OPEN_BRACKET)) {
            int closingBracketIndex = authority.indexOf(IPV6_CLOSE_BRACKET);
            if (closingBracketIndex < 0) {
                return null;
            }

            String host = authority.substring(0, closingBracketIndex + 1);
            String portSuffix = authority.substring(closingBracketIndex + 1);
            String portPattern;
            if (portSuffix.isEmpty()) {
                portPattern = null;
            } else if (portSuffix.charAt(0) == PORT_SEPARATOR) {
                portPattern = portSuffix.substring(1);
            } else {
                return null;
            }
            return HostAndPort.builder().host(host).portPattern(portPattern).build();
        }

        int portSeparatorIndex = authority.lastIndexOf(PORT_SEPARATOR);
        if (portSeparatorIndex < 0) {
            return HostAndPort.builder().host(authority).portPattern(null).build();
        } else {
            return HostAndPort.builder()
                    .host(authority.substring(0, portSeparatorIndex))
                    .portPattern(authority.substring(portSeparatorIndex + 1))
                    .build();
        }
    }

    private boolean isValidPortPattern(String portPattern) {
        if (portPattern == null || portPattern.equals(ANY_PORT_PATTERN)) {
            return true;
        }
        try {
            int port = Integer.parseInt(portPattern);
            return port >= MIN_PORT && port <= MAX_PORT;
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    private boolean isValidDnsHost(String host) {
        return host.length() >= 1
                && host.length() <= MAX_DNS_HOST_LENGTH
                && Arrays.stream(host.split(Pattern.quote(String.valueOf(DOMAIN_SEPARATOR_CHAR)), -1))
                        .allMatch(this::isValidDnsLabel);
    }

    private boolean isValidWildcardDnsSuffix(String host) {
        if (!isValidDnsHost(host)) {
            return false;
        }
        try {
            return InternetDomainName.from(host).isUnderPublicSuffix();
        } catch (Throwable throwable) {
            return false;
        }
    }

    private boolean isValidDnsLabel(String label) {
        return label.length() >= 1
                && label.length() <= MAX_DNS_LABEL_LENGTH
                && isAsciiLetterOrDigit(label.charAt(0))
                && isAsciiLetterOrDigit(label.charAt(label.length() - 1))
                && label.chars()
                        .allMatch(character ->
                                isAsciiLetterOrDigit((char) character) || character == DNS_LABEL_SEPARATOR_CHAR);
    }

    private boolean isAsciiLetterOrDigit(char character) {
        return (character >= 'a' && character <= 'z')
                || (character >= 'A' && character <= 'Z')
                || (character >= '0' && character <= '9');
    }

    private boolean isValidIpv6Literal(String scheme, String host, String portPattern) {
        try {
            String concretePort = portPattern != null && !portPattern.equals(ANY_PORT_PATTERN) ? ":" + portPattern : "";
            return Objects.equals(new URI(scheme + "://" + host + concretePort).getHost(), host);
        } catch (Throwable throwable) {
            return false;
        }
    }

    public CorsConfiguration createCorsConfiguration() {
        CorsConfiguration corsConfiguration = new CorsConfiguration();
        corsConfiguration.setAllowedOriginPatterns(getParsedAllowedOriginPatterns());
        return corsConfiguration;
    }

    private static String trimTrailingSlashes(String text) {
        int endIndex = text.length();
        while (endIndex > 0 && text.charAt(endIndex - 1) == '/') {
            endIndex--;
        }
        return text.substring(0, endIndex);
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    private static class HostAndPort {
        @NonNull
        String host;

        String portPattern;
    }
}
