package com.asp.scholar.evidence;

import com.asp.scholar.TestSupport;
import com.asp.scholar.claim.ClaimRequest;
import com.asp.scholar.claim.DomainException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EvidenceBoundaryTest {

    @TempDir
    Path dir;

    private static byte[] pdf(int size) {
        byte[] b = new byte[size];
        b[0] = 0x25; b[1] = 0x50; b[2] = 0x44; b[3] = 0x46;
        return b;
    }

    @Test
    @DisplayName("单件超过 5,000,000 字节返回 41301")
    void singleFileTooLarge() {
        EvidenceService service = TestSupport.services(TestSupport.jdbc(), dir).evidence();
        assertThatThrownBy(() -> service.upload("acc", "a.pdf", pdf(5_000_001)))
                .isInstanceOf(DomainException.class)
                .satisfies(e -> assertThat(((DomainException) e).code()).isEqualTo(41301));
    }

    @Test
    @DisplayName("非 PDF/JPG/PNG 返回 41501")
    void unsupportedType() {
        EvidenceService service = TestSupport.services(TestSupport.jdbc(), dir).evidence();
        assertThatThrownBy(() -> service.upload("acc", "a.pdf", "hello".getBytes()))
                .isInstanceOf(DomainException.class)
                .satisfies(e -> assertThat(((DomainException) e).code()).isEqualTo(41501));
    }

    @Test
    @DisplayName("三种允许格式可上传")
    void allowedTypes() {
        EvidenceService service = TestSupport.services(TestSupport.jdbc(), dir).evidence();
        assertThat(service.upload("acc", "a.pdf", pdf(10)).contentType()).isEqualTo("application/pdf");
        byte[] jpg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x01};
        assertThat(service.upload("acc", "a.jpg", jpg).contentType()).isEqualTo("image/jpeg");
        byte[] png = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        assertThat(service.upload("acc", "a.png", png).contentType()).isEqualTo("image/png");
    }

    @Test
    @DisplayName("绑定到同一申请总量超过 20,000,000 字节返回 41301")
    void claimTotalTooLarge() {
        TestSupport.Services svc = TestSupport.services(TestSupport.jdbc(), dir);
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ids.add(svc.evidence().upload("acc", "a.pdf", pdf(4_999_000)).id());
        }
        assertThatThrownBy(() -> svc.claims().submit("acc", UUID.randomUUID().toString(),
                new ClaimRequest("sch", ids, null, "n", "i", "e@x.org", "s", List.of())))
                .isInstanceOf(DomainException.class)
                .satisfies(e -> assertThat(((DomainException) e).code()).isEqualTo(41301));
    }
}
