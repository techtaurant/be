package com.techtaurant.mainserver.common.status;

public interface StatusIfs {
    int getHttpStatusCode();

    int getCustomStatusCode();

    String getDescription();
}
