package com.asp.scholar.evidence;

import com.asp.scholar.claim.DomainException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;

/**
 * 本地目录实现的受控存储：内容落私有目录，ref 形如 {@code local://<uuid>}。
 *
 * <p>安全点：ref 不接受外部拼接路径（只认内部生成的 uuid），避免路径穿越；
 * 对外响应只返回 ref，不返回目录或可访问 URL。
 */
public class LocalObjectStorage implements ObjectStorage {

    private static final String PREFIX = "local://";

    private final Path root;

    public LocalObjectStorage(Path root) {
        this.root = root.toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.root);
        } catch (IOException e) {
            throw new IllegalStateException("无法创建存储目录", e);
        }
    }

    @Override
    public String put(String key, byte[] content) {
        String id = UUID.randomUUID().toString();
        Path target = root.resolve(id);
        try {
            Files.write(target, content, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        } catch (IOException e) {
            throw new IllegalStateException("写入材料失败", e);
        }
        return PREFIX + id;
    }

    @Override
    public byte[] get(String ref) {
        try {
            return Files.readAllBytes(pathOf(ref));
        } catch (IOException e) {
            throw DomainException.badRequest("材料内容不可读");
        }
    }

    @Override
    public void delete(String ref) {
        try {
            Files.deleteIfExists(pathOf(ref));
        } catch (IOException ignored) {
            // 删除失败不影响主流程
        }
    }

    private Path pathOf(String ref) {
        if (ref == null || !ref.startsWith(PREFIX)) {
            throw DomainException.badRequest("非法存储引用");
        }
        String id = ref.substring(PREFIX.length());
        if (!id.matches("[0-9a-fA-F-]{36}")) {
            throw DomainException.badRequest("非法存储引用");
        }
        Path p = root.resolve(id).normalize();
        if (!p.startsWith(root)) {
            throw DomainException.badRequest("非法存储引用");
        }
        return p;
    }
}
