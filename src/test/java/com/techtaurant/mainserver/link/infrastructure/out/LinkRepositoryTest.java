package com.techtaurant.mainserver.link.infrastructure.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

@Transactional
@DisplayName("LinkRepository 통합 테스트")
class LinkRepositoryTest extends IntegrationTest {
    @Autowired
    private LinkRepository linkRepository;

    @Autowired
    private UserRepository userRepository;

    private User companyUser;

    @BeforeEach
    void setUpTestData() {
        companyUser = userRepository.save(User.builder()
                .name("토스")
                .email("toss@example.com")
                .provider(OAuthProvider.SYSTEM)
                .identifier("company-toss")
                .role(UserRole.COMPANY)
                .profileImageUrl("https://example.com/toss.png")
                .build());
    }

    @Test
    @DisplayName("같은 URL은 전역에서 하나의 링크만 허용한다")
    void linkUrlShouldBeGloballyUnique() {
        // Given
        Link savedLink = linkRepository.save(Link.builder()
                .title("첫 번째 링크")
                .url("https://toss.tech/article/test-link")
                .summary("요약입니다")
                .build());

        // When
        DataIntegrityViolationException result = assertThrows(
                DataIntegrityViolationException.class,
                () -> linkRepository.saveAndFlush(Link.builder()
                        .title("두 번째 링크")
                        .url("https://toss.tech/article/test-link")
                        .summary("다른 요약입니다")
                        .build()));

        // Then
        assertThat(result).isNotNull();
        assertThat(savedLink.getId()).isNotNull();
    }

    @Test
    @DisplayName("URL은 1000자를 초과할 수 있고 요약은 긴 본문을 저장할 수 있다")
    void linkShouldAllowUrlOverOneThousandCharactersAndLongSummary() {
        // Given
        String longUrl = "https://toss.tech/article/" + "a".repeat(1_100);
        String longSummary = "대규모 게시글 본문 ".repeat(300);

        // When
        Link savedLink = linkRepository.saveAndFlush(Link.builder()
                .title("긴 링크와 긴 요약")
                .url(longUrl)
                .summary(longSummary)
                .build());

        // Then
        assertThat(savedLink.getUrl()).hasSizeGreaterThan(1_000);
        assertThat(savedLink.getSummary()).hasSizeGreaterThan(1_000);
    }
}
