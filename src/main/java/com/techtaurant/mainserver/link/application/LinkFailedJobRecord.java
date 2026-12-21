package com.techtaurant.mainserver.link.application;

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
public class LinkFailedJobRecord {
    @NonNull
    LinkFailedJobDraft draft;

    @NonNull
    Throwable exception;
}
