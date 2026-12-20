package com.techtaurant.mainserver.common.exception;

import com.techtaurant.mainserver.common.status.StatusIfs;

public interface ApiExceptionIfs {
    StatusIfs getStatus();

    String getDetail();
}
