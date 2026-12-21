package com.techtaurant.mainserver.notification.dto;

import com.techtaurant.mainserver.notification.entity.NotificationRecipient;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class NotificationCursor {
    @NonNull
    Instant createdAt;

    @NonNull
    UUID id;

    public String encode() {
        String raw = createdAt + "|" + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    public static NotificationCursor decode(String cursor) {
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            NotificationCursor pipeDelimitedCursor = decodePipeDelimited(decoded);
            if (pipeDelimitedCursor != null) {
                return pipeDelimitedCursor;
            }
            return decodeLegacyColonDelimited(decoded);
        } catch (Exception exception) {
            return null;
        }
    }

    private static NotificationCursor decodePipeDelimited(String decoded) {
        String[] parts = decoded.split(Pattern.quote("|"), -1);
        if (parts.length != 2) {
            return null;
        }

        Instant createdAt = Instant.parse(parts[0]);
        UUID id = UUID.fromString(parts[1]);

        return NotificationCursor.builder().createdAt(createdAt).id(id).build();
    }

    private static NotificationCursor decodeLegacyColonDelimited(String decoded) {
        String[] parts = decoded.split(":", -1);
        if (parts.length != 2) {
            return null;
        }

        long timestamp;
        try {
            timestamp = Long.parseLong(parts[0]);
        } catch (NumberFormatException exception) {
            return null;
        }
        UUID id = UUID.fromString(parts[1]);

        return NotificationCursor.builder()
                .createdAt(Instant.ofEpochMilli(timestamp))
                .id(id)
                .build();
    }

    public static NotificationCursor from(NotificationRecipient recipient) {
        return NotificationCursor.builder()
                .createdAt(recipient.getCreatedAt())
                .id(Objects.requireNonNull(recipient.getId()))
                .build();
    }
}
