package com.asp.commons.http;

import java.net.URI;

/** 门户完善度与成果来源追溯共用的公开链接判定。 */
public final class PublicSourceUrl {
    private PublicSourceUrl() {}

    public static boolean isUsable(String value) {
        if (value == null) {
            return false;
        }
        try {
            var uri = URI.create(value);
            return ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getUserInfo() == null;
        } catch (IllegalArgumentException malformed) {
            return false;
        }
    }
}
