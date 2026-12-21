package com.techtaurant.mainserver.user.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;
import lombok.SneakyThrows;
import org.springframework.stereotype.Service;

@Service
public class BannedUserMaskingService {
    public UUID maskAuthorId(UUID authorId) {
        return UUID.nameUUIDFromBytes(("banned:" + authorId).getBytes(StandardCharsets.UTF_8));
    }

    public String maskAuthorName(UUID authorId) {
        return bannedValue(authorId.toString());
    }

    public String maskCommentContent(UUID commentId) {
        return bannedValue(commentId.toString());
    }

    private String bannedValue(String source) {
        return "banned_" + hashPrefix(source);
    }

    @SneakyThrows(NoSuchAlgorithmException.class)
    private String hashPrefix(String source) {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] bytes = digest.digest(source.getBytes(StandardCharsets.UTF_8));
        StringBuilder hexDigits = new StringBuilder();
        for (byte hashByte : bytes) {
            hexDigits.append(String.format("%02x", hashByte));
        }
        return hexDigits.substring(0, Math.min(6, hexDigits.length()));
    }
}
