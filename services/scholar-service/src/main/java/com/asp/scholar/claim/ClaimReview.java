package com.asp.scholar.claim;

/** 契约 ClaimReview：decision + 三项人工核对 + 乐观锁 version。 */
public record ClaimReview(
        String decision,
        String reason,
        long version,
        boolean checkClear,
        boolean checkValid,
        boolean checkConsistent) {

    public boolean approve() {
        return "approve".equalsIgnoreCase(decision);
    }

    public boolean allChecked() {
        return checkClear && checkValid && checkConsistent;
    }
}
