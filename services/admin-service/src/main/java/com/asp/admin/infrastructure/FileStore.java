package com.asp.admin.infrastructure;

import com.asp.admin.application.AdminPorts.Store;
import com.asp.admin.application.AdminState;
import com.asp.admin.domain.AdminProblem;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.channels.*;
import java.nio.file.*;
import java.util.function.Function;
import static java.nio.file.StandardOpenOption.*;

/** 单进程隔离骨架存储：写临时文件并原子替换，异常时整个工作集回滚；进程锁避免多写者。 */
public final class FileStore implements Store, AutoCloseable {
    private final Path path;
    private final ObjectMapper json;
    private final FileChannel lockChannel;
    private final FileLock lock;
    public FileStore(Path path, ObjectMapper json) throws IOException {
        this.path = path.toAbsolutePath(); this.json = json;
        Files.createDirectories(this.path.getParent());
        lockChannel = FileChannel.open(this.path.resolveSibling(this.path.getFileName() + ".lock"), CREATE, WRITE);
        lock = lockChannel.tryLock();
        if (lock == null) { lockChannel.close(); throw new IOException("管理存储已有写入进程"); }
    }
    @Override public synchronized <T> T transact(Function<AdminState, T> work) {
        Path temp = path.resolveSibling(path.getFileName() + ".tmp");
        try {
            var state = Files.exists(path) ? json.readValue(path.toFile(), AdminState.class) : new AdminState();
            T result = work.apply(state);
            byte[] body = json.writeValueAsBytes(state);
            try (var channel = FileChannel.open(temp, CREATE, TRUNCATE_EXISTING, WRITE)) {
                var buffer = java.nio.ByteBuffer.wrap(body);
                while (buffer.hasRemaining()) channel.write(buffer);
                channel.force(true);
            }
            Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return result;
        } catch (IOException e) { throw new AdminProblem(50301, "管理存储不可用"); }
    }
    @Override public void close() throws IOException { lock.release(); lockChannel.close(); }
}
