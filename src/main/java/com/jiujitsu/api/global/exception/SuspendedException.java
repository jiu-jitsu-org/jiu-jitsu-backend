package com.jiujitsu.api.global.exception;

import lombok.Getter;

import java.time.LocalDateTime;

@Getter
public class SuspendedException extends ErrorException {
    private final LocalDateTime suspendedUntil; // null = 영구차단

    public SuspendedException(LocalDateTime suspendedUntil) {
        super(ErrorCode.USER_SUSPENDED);
        this.suspendedUntil = suspendedUntil;
    }
}
