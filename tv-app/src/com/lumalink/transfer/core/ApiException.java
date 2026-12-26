package com.lumalink.transfer.core;

/** 处理请求时主动抛出的业务错误，由服务端转成 JSON 错误响应。 */
public final class ApiException extends RuntimeException {
    public final int status;

    public ApiException(int status, String message) {
        super(message);
        this.status = status;
    }
}