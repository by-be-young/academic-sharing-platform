package com.asp.commons.security;

/** 服务边界使用的身份校验端口。 */
@FunctionalInterface
public interface IdentityVerifier {
    Identity verify(String accessToken);
}
