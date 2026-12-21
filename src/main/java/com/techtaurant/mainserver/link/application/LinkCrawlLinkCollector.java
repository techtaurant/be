package com.techtaurant.mainserver.link.application;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.common.status.DefaultStatus;
import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.entity.LinkCrawlBatch;
import com.techtaurant.mainserver.link.entity.LinkCrawlFailedJob;
import com.techtaurant.mainserver.link.entity.UserLink;
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlFailedJobRepository;
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository;
import com.techtaurant.mainserver.link.infrastructure.out.UserLinkRepository;
import com.techtaurant.mainserver.post.application.TagWriteService;
import com.techtaurant.mainserver.post.entity.Tag;
import com.techtaurant.mainserver.user.entity.User;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class LinkCrawlLinkCollector {
    private final LinkRepository linkRepository;
    private final UserLinkRepository userLinkRepository;
    private final TagWriteService tagWriteService;
    private final LinkCrawlFailedJobRepository linkCrawlFailedJobRepository;

    LinkTagResolver tagResolverFor(LinkCrawlBatch batch) {
        return new LinkTagResolver(resolveLinkTagNames(batch.getTagNames()), tagWriteService::resolveTags);
    }

    LinkCrawlLinkCollectResult saveLinkAndResolveFailedJob(
            LinkSnapshot snapshot, LinkCrawlBatch batch, LinkTagResolver tagResolver) {
        LinkCrawlLinkCollectResult collectResult = saveOrRefreshLink(snapshot, batch, tagResolver);
        markFailedJobResolvedByArticleUrl(batch, snapshot.getUrl());
        return collectResult;
    }

    private LinkCrawlLinkCollectResult saveOrRefreshLink(
            LinkSnapshot snapshot, LinkCrawlBatch batch, LinkTagResolver tagResolver) {
        Link existingLink = linkRepository.findByUrl(snapshot.getUrl());
        if (existingLink == null) {
            Link savedLink = saveNewLink(snapshot, tagResolver.resolve());
            connectUserToLink(batch.getCompanyUser(), savedLink);
            return LinkCrawlLinkCollectResult.CREATED_NEW_LINK;
        }

        refreshExistingLink(existingLink, snapshot);
        boolean isConnected = connectUserToLink(batch.getCompanyUser(), existingLink);
        if (isConnected) {
            return LinkCrawlLinkCollectResult.CONNECTED_EXISTING_LINK;
        } else {
            return LinkCrawlLinkCollectResult.UPDATED_EXISTING_LINK;
        }
    }

    /**
     * 수집에 성공했다는 것은 그 URL이 더 이상 실패 상태가 아니라는 뜻이므로 남아 있던 실패 기록을 닫는다.
     * 정기 실행, 재시도, 관리자 직접 등록이 모두 이 경로를 지나므로 해소 규칙이 경로별로 갈라지지 않는다.
     */
    private void markFailedJobResolvedByArticleUrl(LinkCrawlBatch batch, String articleUrl) {
        UUID batchId = batch.getId();
        if (batchId == null) {
            return;
        }
        linkCrawlFailedJobRepository.markResolvedIfUnresolved(
                batchId, LinkCrawlFailedJob.truncateUrl(articleUrl), Instant.now());
    }

    private Link saveNewLink(LinkSnapshot snapshot, Set<Tag> tags) {
        Link link = Link.builder()
                .title(snapshot.getTitle())
                .url(snapshot.getUrl())
                .summary(snapshot.getSummary())
                .createdAt(snapshot.getCreatedAt())
                .build();
        link.replaceTags(tags);

        Link savedLink = linkRepository.save(link);
        savedLink.setCreatedAt(snapshot.getCreatedAt());
        return savedLink;
    }

    private void refreshExistingLink(Link existingLink, LinkSnapshot snapshot) {
        existingLink.setTitle(snapshot.getTitle());
        if (!UnicodeWhitespace.isBlank(snapshot.getSummary())) {
            existingLink.setSummary(snapshot.getSummary());
        }
        existingLink.setCreatedAt(snapshot.getCreatedAt());
        linkRepository.save(existingLink);
    }

    private boolean connectUserToLink(User user, Link link) {
        UUID userId = user.getId();
        if (userId == null) {
            throw new ApiException(DefaultStatus.SERVER_ERROR, "회사 사용자 ID가 없습니다");
        }
        UUID linkId = link.getId();
        if (linkId == null) {
            throw new ApiException(DefaultStatus.SERVER_ERROR, "링크 ID가 없습니다");
        }

        if (userLinkRepository.findByUserIdAndLinkId(userId, linkId) == null) {
            userLinkRepository.save(UserLink.builder().user(user).link(link).build());
            return true;
        }

        return false;
    }

    private List<String> resolveLinkTagNames(String rawTagNames) {
        return toLineList(rawTagNames).stream()
                .map(UnicodeWhitespace::trim)
                .filter(tagName -> !tagName.isEmpty())
                .distinct()
                .toList();
    }

    private List<String> toLineList(String lineSeparatedText) {
        if (lineSeparatedText == null) {
            return Collections.emptyList();
        }
        return lineSeparatedText
                .lines()
                .map(UnicodeWhitespace::trim)
                .filter(line -> !line.isEmpty())
                .toList();
    }
}
