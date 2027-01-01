package com.techtaurant.mainserver.post.enums

import com.techtaurant.mainserver.common.status.StatusIfs
import org.springframework.http.HttpStatus

enum class PostStatus(
    private val httpStatusCode: Int,
    private val customStatusCode: Int,
    private val description: String,
) : StatusIfs {
    POST_NOT_FOUND(HttpStatus.NOT_FOUND.value(), 2001, "게시물을 찾을 수 없습니다"),
    CATEGORY_DEPTH_EXCEEDED(HttpStatus.BAD_REQUEST.value(), 2002, "카테고리 깊이는 최대 5단계까지 가능합니다"),
    INVALID_SORT_TYPE(HttpStatus.BAD_REQUEST.value(), 2005, "유효하지 않은 정렬 타입입니다"),
    CANNOT_MODIFY_OTHERS_POST(HttpStatus.FORBIDDEN.value(), 2006, "다른 사용자의 게시물을 수정할 수 없습니다"),
    TITLE_REQUIRED(HttpStatus.BAD_REQUEST.value(), 2008, "제목은 필수입니다"),
    CONTENT_REQUIRED(HttpStatus.BAD_REQUEST.value(), 2009, "본문은 필수입니다"),
    CANNOT_ADD_SELF_AS_COAUTHOR(HttpStatus.BAD_REQUEST.value(), 2011, "작성자 본인은 공동 저자로 지정할 수 없습니다"),
    COAUTHOR_NOT_MUTUAL_FOLLOW(HttpStatus.BAD_REQUEST.value(), 2012, "서로 팔로우하는 사용자만 공동 저자로 지정할 수 있습니다"),
    COAUTHOR_NOT_ORGANIZATION_MEMBER(HttpStatus.BAD_REQUEST.value(), 2013, "조직 글의 공동 저자는 그 조직 멤버여야 합니다"),
    CANNOT_MODIFY_COAUTHORS(HttpStatus.FORBIDDEN.value(), 2014, "공동 저자 목록은 작성자만 바꿀 수 있습니다"),
    CANNOT_REVERT_TO_DRAFT(HttpStatus.CONFLICT.value(), 2016, "발행한 글은 임시 저장으로 되돌릴 수 없습니다"),
    CANNOT_CHANGE_ORGANIZATION(HttpStatus.BAD_REQUEST.value(), 2017, "발행한 글의 발행 위치는 바꿀 수 없습니다"),
    POST_DELETED(HttpStatus.GONE.value(), 2020, "삭제된 게시물입니다"),
    ;

    override fun getHttpStatusCode(): Int {
        return this.httpStatusCode
    }

    override fun getCustomStatusCode(): Int {
        return this.customStatusCode
    }

    override fun getDescription(): String {
        return this.description
    }
}
