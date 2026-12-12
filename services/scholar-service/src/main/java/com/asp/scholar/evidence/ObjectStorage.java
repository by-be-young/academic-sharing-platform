package com.asp.scholar.evidence;

/**
 * 受控对象存储适配器：只暴露内部引用，不暴露公开地址。
 *
 * <p>实现可以是私有 OBS、MinIO 或本地目录；调用方拿到的 ref 不可直接外链。
 */
public interface ObjectStorage {

    /** 写入并返回内部引用（不是 URL）。 */
    String put(String key, byte[] content);

    byte[] get(String ref);

    void delete(String ref);
}
