package com.techtaurant.mainserver.link.application;

import com.techtaurant.mainserver.common.dto.CursorPageResponse;
import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import com.techtaurant.mainserver.link.dto.LinkContentDetailResponse;
import com.techtaurant.mainserver.link.dto.LinkContentListItemResponse;
import com.techtaurant.mainserver.link.dto.LinkCursor;
import com.techtaurant.mainserver.link.dto.LinkStatsResponse;
import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.entity.UserLink;
import com.techtaurant.mainserver.link.enums.LinkPeriod;
import com.techtaurant.mainserver.link.enums.LinkSortType;
import com.techtaurant.mainserver.link.enums.LinkStatus;
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository;
import com.techtaurant.mainserver.link.infrastructure.out.RankedLinkId;
import com.techtaurant.mainserver.link.infrastructure.out.UserLinkRepository;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.enums.UserStatus;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class LinkReadService {
    private final LinkRepository linkRepository;
    private final UserLinkRepository userLinkRepository;
    private final UserRepository userRepository;
    private final LinkStatsReadService linkStatsReadService;

    /**
     * 공개 링크 정적 콘텐츠 목록을 명시적 정렬/기간과 함께 커서 기반으로 조회합니다.
     *
     * - PUBLISHED: 기간(period) 내 링크 생성일 최신순
     * - LIKE/SAVE: 기간(period) 윈도우 내 일별 좋아요/저장 집계 합 기준 (period=ALL이면 전체 누적)
     *
     * 커서는 정렬 타입을 포함하며, 요청 sort와 커서의 정렬 타입이 다르면 INVALID_LINK_CURSOR를 반환합니다.
     */
    public CursorPageResponse<LinkContentListItemResponse> getPublicLinkContents(
            String cursor, int size, LinkSortType sortType, LinkPeriod period, UUID sourceCompanyUserId, String tag) {
        CursorPageResponse<Link> linkPage = getLinkPage(cursor, size, sortType, period, sourceCompanyUserId, tag);
        Map<UUID, UUID> sourceCompanyUserIdByLinkId = findSourceCompanyUserIdByLinkId(linkPage.getContent());
        Map<UUID, LinkStatsResponse> statsByLinkId = findStatsByLinkId(linkPage.getContent());

        List<LinkContentListItemResponse> content = linkPage.getContent().stream()
                .map(link -> LinkContentListItemResponse.from(
                        link, sourceCompanyUserIdByLinkId.get(link.getId()), statsByLinkId.get(link.getId())))
                .toList();
        return CursorPageResponse.<LinkContentListItemResponse>builder()
                .content(content)
                .nextCursor(linkPage.getNextCursor())
                .hasNext(linkPage.getHasNext())
                .size(linkPage.getSize())
                .build();
    }

    public CursorPageResponse<LinkContentListItemResponse> getPublicCompanyLinkContents(
            UUID companyUserId, String cursor, int size) {
        validateCompany(companyUserId);

        return getPublicLinkContents(cursor, size, LinkSortType.PUBLISHED, LinkPeriod.ALL, companyUserId, null);
    }

    public LinkContentDetailResponse getPublicLinkContentDetail(UUID linkId) {
        Link link = linkRepository.findByIdWithTags(linkId);
        if (link == null) {
            throw new ApiException(LinkStatus.LINK_NOT_FOUND);
        }

        return LinkContentDetailResponse.from(
                link,
                findSourceCompanyUserIdByLinkId(List.of(link)).get(link.getId()),
                findStatsByLinkId(List.of(link)).get(link.getId()));
    }

    private CursorPageResponse<Link> getLinkPage(
            String cursor, int size, LinkSortType sortType, LinkPeriod period, UUID sourceCompanyUserId, String tag) {
        LinkCursor linkCursor = cursor == null ? null : LinkCursor.decode(cursor);

        if (cursor != null && !isValidCursor(linkCursor, sortType)) {
            throw new ApiException(LinkStatus.INVALID_LINK_CURSOR);
        }

        String normalizedTag = tag == null || UnicodeWhitespace.isBlank(tag) ? null : tag;
        List<RankedLinkId> rankedLinkIds = linkRepository.findPublicLinkIds(
                linkCursor, size + 1, sortType, period, sourceCompanyUserId, normalizedTag);
        boolean hasNext = rankedLinkIds.size() > size;
        List<RankedLinkId> pageRankedLinkIds =
                rankedLinkIds.stream().limit(size).toList();
        Map<UUID, Link> linksById;
        if (pageRankedLinkIds.isEmpty()) {
            linksById = Collections.emptyMap();
        } else {
            List<UUID> pageLinkIds =
                    pageRankedLinkIds.stream().map(RankedLinkId::getLinkId).toList();
            linksById = linkRepository.findAllByIdInWithTags(pageLinkIds).stream()
                    .collect(
                            Collectors.toMap(Link::getId, link -> link, (first, second) -> second, LinkedHashMap::new));
        }
        List<Link> contentLinks = pageRankedLinkIds.stream()
                .map(rankedLinkId -> linksById.get(rankedLinkId.getLinkId()))
                .filter(Objects::nonNull)
                .toList();

        RankedLinkId lastRankedLinkId =
                pageRankedLinkIds.isEmpty() ? null : pageRankedLinkIds.get(pageRankedLinkIds.size() - 1);
        String nextCursor;
        if (hasNext && !contentLinks.isEmpty() && lastRankedLinkId != null) {
            Link lastLink = linksById.get(lastRankedLinkId.getLinkId());
            if (lastLink == null) {
                throw new NoSuchElementException("Key " + lastRankedLinkId.getLinkId() + " is missing in the map.");
            }
            nextCursor = LinkCursor.from(lastLink, sortType, lastRankedLinkId.getSortValue())
                    .encode();
        } else {
            nextCursor = null;
        }

        return CursorPageResponse.<Link>builder()
                .content(contentLinks)
                .nextCursor(nextCursor)
                .hasNext(hasNext)
                .size(contentLinks.size())
                .build();
    }

    private boolean isValidCursor(LinkCursor linkCursor, LinkSortType sortType) {
        return linkCursor != null && linkCursor.getSortType() == sortType;
    }

    private void validateCompany(UUID companyUserId) {
        User company = userRepository
                .findById(companyUserId)
                .orElseThrow(() -> new ApiException(UserStatus.COMPANY_NOT_FOUND));

        if (company.getRole() != UserRole.COMPANY) {
            throw new ApiException(UserStatus.COMPANY_NOT_FOUND);
        }
    }

    private Map<UUID, LinkStatsResponse> findStatsByLinkId(List<Link> links) {
        List<UUID> linkIds =
                links.stream().map(Link::getId).filter(Objects::nonNull).toList();
        if (linkIds.isEmpty()) {
            return Collections.emptyMap();
        }

        return linkStatsReadService.getLinkStats(linkIds).stream()
                .collect(Collectors.toMap(
                        LinkStatsResponse::getLinkId, stats -> stats, (first, second) -> second, LinkedHashMap::new));
    }

    private Map<UUID, UUID> findSourceCompanyUserIdByLinkId(List<Link> links) {
        List<UUID> linkIds =
                links.stream().map(Link::getId).filter(Objects::nonNull).toList();
        if (linkIds.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<UUID, UUID> sourceCompanyUserIdByLinkId = new LinkedHashMap<>();
        for (UUID linkId : linkIds) {
            List<UserLink> sourceUserLinks = userLinkRepository.findFirstSourceByLinkId(linkId, PageRequest.of(0, 1));
            UserLink sourceUserLink = sourceUserLinks.isEmpty() ? null : sourceUserLinks.get(0);
            UUID sourceCompanyUserId =
                    sourceUserLink == null ? null : sourceUserLink.getUser().getId();
            if (sourceCompanyUserId == null) {
                throw new ApiException(LinkStatus.LINK_NOT_FOUND);
            }
            sourceCompanyUserIdByLinkId.put(linkId, sourceCompanyUserId);
        }
        return sourceCompanyUserIdByLinkId;
    }
}
