package com.techtaurant.mainserver.attachment.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("PresignedUrlRequest 파일 크기 제약")
class PresignedUrlRequestTest {
    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    private List<String> fileSizeViolationMessages(long fileSize) {
        PresignedUrlRequest request = PresignedUrlRequest.builder()
                .fileName("photo.jpg")
                .contentType("image/jpeg")
                .fileSize(fileSize)
                .referenceType(AttachmentReferenceType.POST)
                .build();

        return validator.validate(request).stream()
                .filter(violation -> violation.getPropertyPath().toString().equals("fileSize"))
                .map(ConstraintViolation::getMessage)
                .toList();
    }

    @Test
    @DisplayName("허용 최대 크기와 정확히 같으면 위반이 없다")
    void fileSize_exactlyMaxAllowed_hasNoViolation() {
        // given & when
        List<String> violations = fileSizeViolationMessages(PresignedUrlRequest.MAX_FILE_SIZE_BYTES);

        // then
        assertThat(violations).isEmpty();
    }

    @Test
    @DisplayName("허용 최대 크기를 1바이트 넘기면 위반이 발생한다")
    void fileSize_oneByteOverMaxAllowed_hasViolation() {
        // given & when
        List<String> violations = fileSizeViolationMessages(PresignedUrlRequest.MAX_FILE_SIZE_BYTES + 1);

        // then
        assertThat(violations).isNotEmpty();
    }

    @Test
    @DisplayName("허용 최대 크기는 30MB로 고정한다")
    void maxFileSizeBytes_isThirtyMegabytes() {
        // given & when & then
        assertThat(PresignedUrlRequest.MAX_FILE_SIZE_BYTES).isEqualTo(31_457_280L);
    }

    @BeforeAll
    static void setUpValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void tearDownValidator() {
        validatorFactory.close();
    }
}
