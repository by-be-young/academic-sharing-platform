package com.asp.scholar.domain;

import java.time.Duration;
import java.util.List;

import static com.asp.scholar.domain.ClaimProblem.require;

/** 认领验证、审核状态与材料上限。 */
public final class ClaimRules {
    public static final int MAX_FILE_BYTES = 5_000_000;
    public static final int MAX_CLAIM_BYTES = 20_000_000;
    public static final Duration CONDITIONS_PERIOD = Duration.ofDays(7);
    public static final Duration UPLOAD_PERIOD = Duration.ofHours(24);
    public static final Duration RETENTION_PERIOD = Duration.ofDays(90);

    private ClaimRules() {}

    public enum Status {
        submitted, verifying, pending_conditions, pending_review, approved, rejected, expired;

        public boolean terminal() {
            return this == approved || this == rejected || this == expired;
        }
    }

    public enum Queue { normal, held }

    public enum Decision {
        approve, reject;

        public Status outcome() {
            return this == approve ? Status.approved : Status.rejected;
        }
    }

    public enum Format {
        pdf("application/pdf", "%PDF-".getBytes(java.nio.charset.StandardCharsets.US_ASCII)),
        jpg("image/jpeg", new byte[]{(byte) 0xff, (byte) 0xd8, (byte) 0xff}),
        png("image/png", new byte[]{(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a});

        public final String mediaType;
        private final byte[] signature;

        Format(String mediaType, byte[] signature) {
            this.mediaType = mediaType;
            this.signature = signature;
        }

        /** 检查内容签名，格式识别独立于文件名与 multipart 声明。 */
        public static Format detect(byte[] bytes) {
            require(bytes.length <= MAX_FILE_BYTES, 41301, "材料单件不得超过 5000000 字节");
            for (var format : values()) {
                if (bytes.length >= format.signature.length
                        && java.util.Arrays.equals(bytes, 0, format.signature.length,
                        format.signature, 0, format.signature.length)) {
                    return format;
                }
            }
            throw new ClaimProblem(41501, "材料内容仅支持 PDF、JPG、PNG");
        }
    }

    public static Status afterVerification(boolean hasEvidence) {
        return hasEvidence ? Status.pending_review : Status.pending_conditions;
    }

    public static List<String> missing(Status status) {
        return status == Status.pending_conditions ? List.of("请上传至少一份认领证明材料") : List.of();
    }

    public static void checkVersion(long expected, long actual) {
        require(expected == actual, 40901, "申请版本已更新，请刷新后重试");
    }

    public static void checkSupplement(Status status, long expected, long actual) {
        require(status == Status.pending_conditions, 40904, "仅待补件申请可补件");
        checkVersion(expected, actual);
    }

    public static void checkReview(boolean selfReview, Status status, long expected, long actual,
                                   Queue queue, Decision decision, boolean clear, boolean valid, boolean consistent) {
        require(!selfReview, 40301, "申请人不得审核自己的申请");
        require(!status.terminal(), 40903, "申请已终结");
        checkVersion(expected, actual);
        require(status == Status.pending_review && queue == Queue.normal, 40904, "申请当前不可审核");
        require(decision != Decision.approve || clear && valid && consistent, 42201, "批准须通过全部三项核对");
    }
}
