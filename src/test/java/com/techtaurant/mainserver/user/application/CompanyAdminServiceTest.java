package com.techtaurant.mainserver.user.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.calls;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.techtaurant.mainserver.attachment.application.AttachmentService;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.entity.UserLink;
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository;
import com.techtaurant.mainserver.link.infrastructure.out.UserLinkRepository;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.enums.UserStatus;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import com.techtaurant.mainserver.user.infrastructure.out.UserTokenRepository;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

@DisplayName("CompanyAdminService 테스트")
class CompanyAdminServiceTest {
    private final UserRepository userRepository = strictMock(UserRepository.class);
    private final UserTokenRepository userTokenRepository = mock(UserTokenRepository.class);
    private final JwtTokenProvider jwtTokenProvider = mock(JwtTokenProvider.class);
    private final AttachmentService attachmentService = strictMock(AttachmentService.class);
    private final UserResponseAssembler userResponseAssembler = mock(UserResponseAssembler.class);
    private final PostRepository postRepository = strictMock(PostRepository.class);
    private final UserLinkRepository userLinkRepository = strictMock(UserLinkRepository.class);
    private final LinkRepository linkRepository = strictMock(LinkRepository.class);

    private final CompanyAdminService companyAdminService = new CompanyAdminService(
            userRepository,
            userTokenRepository,
            jwtTokenProvider,
            attachmentService,
            userResponseAssembler,
            postRepository,
            userLinkRepository,
            linkRepository);

    private User companyUser;

    @BeforeEach
    void setUp() {
        companyUser = createUser(UserRole.COMPANY);

        doNothing().when(attachmentService).deleteAttachmentsByReference(any(), any());
        doNothing().when(userRepository).delete(any());
        doReturn(0L).when(userLinkRepository).deleteAllByLink(any());
        doNothing().when(linkRepository).delete(any());
    }

    @Test
    @DisplayName("admin company 삭제는 USER/POST attachment를 정리하고 회사 링크와 해당 링크의 모든 user_links 관계를 삭제한다")
    void deleteCompany_deletesAttachmentsLinksAndCompanyUser() {
        Post post = Post.builder()
                .title("회사 게시물")
                .content("본문")
                .author(companyUser)
                .thumbnailImage(UUID.randomUUID())
                .build();
        post.setId(UUID.randomUUID());
        Link link = Link.builder()
                .title("회사 링크")
                .url("https://example.com/" + UUID.randomUUID())
                .summary("요약")
                .build();
        link.setId(UUID.randomUUID());
        UserLink userLink = UserLink.builder().user(companyUser).link(link).build();
        userLink.setId(UUID.randomUUID());

        doReturn(Optional.of(companyUser)).when(userRepository).findById(Objects.requireNonNull(companyUser.getId()));
        doReturn(List.of(post)).when(postRepository).findAllByAuthorId(Objects.requireNonNull(companyUser.getId()));
        doNothing().when(postRepository).deleteAll(List.of(post));
        doReturn(List.of(userLink))
                .when(userLinkRepository)
                .findAllByUserId(Objects.requireNonNull(companyUser.getId()));
        doReturn(2L).when(userLinkRepository).deleteAllByLink(link);

        companyAdminService.deleteCompany(Objects.requireNonNull(companyUser.getId()));

        assertThat(post.getThumbnailImage()).isNull();
        InOrder inOrder =
                inOrder(userRepository, postRepository, attachmentService, userLinkRepository, linkRepository);
        inOrder.verify(userRepository, calls(1)).findById(Objects.requireNonNull(companyUser.getId()));
        inOrder.verify(postRepository, calls(1)).findAllByAuthorId(Objects.requireNonNull(companyUser.getId()));
        inOrder.verify(attachmentService, calls(1))
                .deleteAttachmentsByReference(
                        Objects.requireNonNull(companyUser.getId()), AttachmentReferenceType.USER);
        inOrder.verify(attachmentService, calls(1))
                .deleteAttachmentsByReference(Objects.requireNonNull(post.getId()), AttachmentReferenceType.POST);
        inOrder.verify(postRepository, calls(1)).deleteAll(List.of(post));
        inOrder.verify(userLinkRepository, calls(1)).findAllByUserId(Objects.requireNonNull(companyUser.getId()));
        inOrder.verify(userLinkRepository, calls(1)).deleteAllByLink(link);
        inOrder.verify(linkRepository, calls(1)).delete(link);
        inOrder.verify(userRepository, calls(1)).delete(companyUser);
    }

    @Test
    @DisplayName("admin company 삭제 전용 동작이므로 COMPANY가 아닌 사용자는 삭제하지 않는다")
    void deleteCompany_nonCompanyUser_throwsCompanyNotFound() {
        User normalUser = createUser(UserRole.USER);
        doReturn(Optional.of(normalUser)).when(userRepository).findById(Objects.requireNonNull(normalUser.getId()));

        assertThatThrownBy(() -> companyAdminService.deleteCompany(Objects.requireNonNull(normalUser.getId())))
                .isInstanceOf(ApiException.class)
                .extracting(thrown -> ((ApiException) thrown).getStatus())
                .isEqualTo(UserStatus.COMPANY_NOT_FOUND);

        verify(postRepository, never()).findAllByAuthorId(any());
        verify(attachmentService, never()).deleteAttachmentsByReference(any(), any());
        verify(userLinkRepository, never()).findAllByUserId(any());
        verify(userRepository, never()).delete(any());
    }

    private User createUser(UserRole role) {
        User user = User.builder()
                .name("사용자-" + UUID.randomUUID())
                .email("user-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("identifier-" + UUID.randomUUID())
                .role(role)
                .profileImageUrl("https://example.com/profile.jpg")
                .build();
        user.setId(UUID.randomUUID());
        return user;
    }
}
