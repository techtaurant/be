package com.techtaurant.mainserver.user.application;

import com.techtaurant.mainserver.attachment.application.AttachmentService;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.common.status.DefaultStatus;
import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.entity.UserLink;
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository;
import com.techtaurant.mainserver.link.infrastructure.out.UserLinkRepository;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.user.dto.CompanyResponse;
import com.techtaurant.mainserver.user.dto.CreateCompanyRequest;
import com.techtaurant.mainserver.user.dto.CreateUserTokenRequest;
import com.techtaurant.mainserver.user.dto.UserTokenResponse;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.entity.UserToken;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.enums.UserStatus;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import com.techtaurant.mainserver.user.infrastructure.out.UserTokenRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CompanyAdminService {
    private static final String USER_NAME_UNIQUE_CONSTRAINT = "uk_users_name";

    private final UserRepository userRepository;
    private final UserTokenRepository userTokenRepository;
    private final JwtTokenProvider jwtTokenProvider;
    private final AttachmentService attachmentService;
    private final UserResponseAssembler userResponseAssembler;
    private final PostRepository postRepository;
    private final UserLinkRepository userLinkRepository;
    private final LinkRepository linkRepository;

    @Transactional
    public CompanyResponse createCompany(CreateCompanyRequest request) {
        String normalizedName = UnicodeWhitespace.trim(request.getName());
        String normalizedEmail = UnicodeWhitespace.trim(request.getEmail());

        if (normalizedName.isEmpty()) {
            throw new ApiException(DefaultStatus.BAD_REQUEST, "회사 이름은 공백일 수 없습니다");
        }

        if (normalizedEmail.isEmpty()) {
            throw new ApiException(DefaultStatus.BAD_REQUEST, "회사 이메일은 공백일 수 없습니다");
        }

        UUID attachmentId = request.parseServiceProfileImageAttachmentId();
        String requestedProfileImageUrl = request.getProfileImageUrl();
        User company = User.builder()
                .name(normalizedName)
                .email(normalizedEmail)
                .provider(OAuthProvider.SYSTEM)
                .identifier("company:" + UUID.randomUUID())
                .role(UserRole.COMPANY)
                .profileImageUrl(
                        requestedProfileImageUrl == null ? "" : UnicodeWhitespace.trim(requestedProfileImageUrl))
                .serviceProfileImageAttachmentId(attachmentId)
                .build();

        User savedCompany;
        try {
            savedCompany = userRepository.saveAndFlush(company);
        } catch (DataIntegrityViolationException exception) {
            if (isUserNameUniqueConstraintViolation(exception)) {
                throw new ApiException(UserStatus.USER_NAME_ALREADY_EXISTS);
            }
            throw exception;
        }

        if (attachmentId != null) {
            UUID savedCompanyId = savedCompany.getId();
            if (savedCompanyId == null) {
                throw new ApiException(UserStatus.ID_NOT_FOUND);
            }
            attachmentService.confirmAttachmentsByIds(
                    savedCompanyId, AttachmentReferenceType.USER, List.of(attachmentId));
        }

        return CompanyResponse.from(userResponseAssembler.assemble(savedCompany));
    }

    @Transactional(readOnly = true)
    public List<CompanyResponse> getCompanies() {
        return userRepository.findAllByRoleOrderByNameAsc(UserRole.COMPANY).stream()
                .map(company -> userResponseAssembler.assemble(company))
                .map(CompanyResponse::from)
                .toList();
    }

    @Transactional
    public UserTokenResponse createCompanyToken(UUID companyUserId, CreateUserTokenRequest request) {
        User companyUser = getCompanyUser(companyUserId);
        String normalizedName = UnicodeWhitespace.trim(request.getName());

        if (normalizedName.isEmpty()) {
            throw new ApiException(DefaultStatus.BAD_REQUEST, "토큰 이름은 공백일 수 없습니다");
        }

        UUID companyUserIdValue = companyUser.getId();
        if (companyUserIdValue == null) {
            throw new ApiException(UserStatus.ID_NOT_FOUND);
        }
        String token = jwtTokenProvider.createPermanentAccessToken(companyUserIdValue, companyUser.getRole());

        userTokenRepository.deleteAllByUserId(companyUserIdValue);

        UserToken userToken = userTokenRepository.saveAndFlush(UserToken.builder()
                .user(companyUser)
                .name(normalizedName)
                .tokenHash(jwtTokenProvider.hashToken(token))
                .build());

        return UserTokenResponse.from(userToken, token);
    }

    /**
     * Admin company 삭제 전용 정리 로직.
     * 일반 사용자 삭제와 달리 회사가 연결한 Link 자체와 해당 Link의 모든 UserLink 관계를 함께 삭제한다.
     */
    @Transactional
    public void deleteCompany(UUID companyUserId) {
        User companyUser = getCompanyUser(companyUserId);
        List<Post> posts = postRepository.findAllByAuthorId(companyUserId);

        deleteCompanyAttachments(companyUserId, posts);
        postRepository.deleteAll(posts);
        deleteCompanyLinks(companyUserId);

        userRepository.delete(companyUser);
    }

    private boolean isUserNameUniqueConstraintViolation(DataIntegrityViolationException exception) {
        Throwable current = exception;
        while (current != null) {
            String message = current.getMessage();
            if (message != null && containsIgnoreCase(message, USER_NAME_UNIQUE_CONSTRAINT)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    // Kotlin의 contains(ignoreCase = true)와 같은 문자 단위 비교(regionMatches)를 유지한다.
    private static boolean containsIgnoreCase(String text, String keyword) {
        for (int startIndex = 0; startIndex <= text.length() - keyword.length(); startIndex++) {
            if (text.regionMatches(true, startIndex, keyword, 0, keyword.length())) {
                return true;
            }
        }
        return false;
    }

    private User getCompanyUser(UUID companyUserId) {
        User user = userRepository
                .findById(companyUserId)
                .orElseThrow(() -> new ApiException(UserStatus.COMPANY_NOT_FOUND));

        if (user.getRole() != UserRole.COMPANY) {
            throw new ApiException(UserStatus.COMPANY_NOT_FOUND);
        }

        return user;
    }

    private void deleteCompanyAttachments(UUID companyUserId, List<Post> posts) {
        attachmentService.deleteAttachmentsByReference(companyUserId, AttachmentReferenceType.USER);

        for (Post post : posts) {
            post.setThumbnailImage(null);
            UUID postId = post.getId();
            if (postId == null) {
                continue;
            }
            attachmentService.deleteAttachmentsByReference(postId, AttachmentReferenceType.POST);
        }
    }

    private void deleteCompanyLinks(UUID companyUserId) {
        Map<UUID, Link> linkById = new LinkedHashMap<>();
        for (UserLink userLink : userLinkRepository.findAllByUserId(companyUserId)) {
            Link link = userLink.getLink();
            linkById.putIfAbsent(link.getId(), link);
        }

        for (Link link : linkById.values()) {
            userLinkRepository.deleteAllByLink(link);
            linkRepository.delete(link);
        }
    }
}
