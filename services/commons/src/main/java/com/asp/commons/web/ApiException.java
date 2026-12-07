package com.asp.commons.web;

/** 业务可预期的 HTTP 失败，携带状态码与可公开消息；由统一处理器转成错误信封。 */
public class ApiException extends RuntimeException {
    private final int status;

    public ApiException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int status() {
        return status;
    }

    /** 资源不存在：按契约对调用方隐藏是否存在。 */
    public static ApiException notFound(String message) {
        return new ApiException(404, message);
    }

    /** 无对象权限：不返回资源内容，也不泄露维护信息。 */
    public static ApiException forbidden(String message) {
        return new ApiException(403, message);
    }
}
