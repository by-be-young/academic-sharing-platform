package com.asp.scholar.evidence;

import com.asp.scholar.TestSupport;
import com.asp.scholar.claim.DomainException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalObjectStorageTest {

    @Test
    @DisplayName("写入返回内部引用，可读回原文")
    void putAndGet(@TempDir Path dir) throws Exception {
        LocalObjectStorage storage = new LocalObjectStorage(dir);
        byte[] content = "%PDF-1.4 test".getBytes();
        String ref = storage.put("e1", content);

        assertThat(ref).startsWith("local://");
        assertThat(ref).doesNotContain(dir.toString());
        assertThat(storage.get(ref)).isEqualTo(content);
        assertThat(Files.list(dir).count()).isEqualTo(1);
    }

    @Test
    @DisplayName("外部构造的引用被拒绝（路径穿越）")
    void rejectForgedRef(@TempDir Path dir) {
        LocalObjectStorage storage = new LocalObjectStorage(dir);
        assertThatThrownBy(() -> storage.get("local://../../etc/passwd"))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> storage.get(Path.of("tmp", "whatever").toString()))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("EvidenceService 落库 + 落盘，响应不暴露路径")
    void evidenceUsesStorageAndDb(@TempDir Path dir) {
        TestSupport.Services svc = TestSupport.services(TestSupport.jdbc(), dir);
        Evidence e = svc.evidence().upload("7005", "a.pdf", "%PDF-1.4 x".getBytes());
        assertThat(e.fileType()).isEqualTo("pdf");
        assertThat(svc.evidence().read(e.id(), "7005")).isEqualTo("%PDF-1.4 x".getBytes());
        assertThat(e.toString()).doesNotContain(dir.toString());
    }
}
