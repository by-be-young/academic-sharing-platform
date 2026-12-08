package com.asp.scholar.infrastructure;

import com.asp.scholar.application.ClaimPorts.PrivateObjects;
import com.asp.scholar.domain.ClaimProblem;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** 使用服务账号专用目录保存加密对象，文件名由服务生成。 */
public final class PrivateFileStore implements PrivateObjects {
    private static final Pattern KEY = Pattern.compile("[0-9a-f-]{36}");
    private final Path root;
    private final PrivateCipher cipher;

    public PrivateFileStore(Path root, PrivateCipher cipher) {
        this.root = root.toAbsolutePath().normalize();
        this.cipher = cipher;
    }

    @Override
    public void put(String key, byte[] bytes) {
        byte[] sealed = cipher.seal(bytes, "material:" + key);
        Path target = path(key);
        Path staging = target.resolveSibling(key + ".part");
        try {
            Files.createDirectories(root);
            Files.write(staging, sealed);
            Files.move(staging, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException failure) {
            throw unavailable();
        }
    }

    @Override
    public byte[] read(String key) {
        try {
            return cipher.open(Files.readAllBytes(path(key)), "material:" + key);
        } catch (IOException failure) {
            throw unavailable();
        }
    }

    @Override
    public void delete(String key) {
        Path target = path(key);
        try {
            Files.deleteIfExists(target);
            Files.deleteIfExists(target.resolveSibling(key + ".part"));
        } catch (IOException failure) {
            throw unavailable();
        }
    }

    @Override
    public List<String> olderThan(Instant cutoff) {
        List<String> keys = new ArrayList<>();
        if (!Files.exists(root)) {
            return keys;
        }
        try (var files = Files.newDirectoryStream(root)) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                String key = name.endsWith(".part") ? name.substring(0, name.length() - 5) : name;
                if (KEY.matcher(key).matches() && Files.getLastModifiedTime(file).toInstant().isBefore(cutoff)) {
                    keys.add(key);
                }
            }
        } catch (IOException failure) {
            throw unavailable();
        }
        return keys;
    }

    private Path path(String key) {
        if (!KEY.matcher(key).matches()) {
            throw unavailable();
        }
        return root.resolve(key);
    }

    private static ClaimProblem unavailable() {
        return new ClaimProblem(50301, "私有材料存储不可用");
    }
}
