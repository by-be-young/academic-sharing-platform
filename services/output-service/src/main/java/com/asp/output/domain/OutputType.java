package com.asp.output.domain;

/** 契约 OutputType 的四种传输类型，与 out_output.output_type 判别列一致。 */
public enum OutputType {
    PAPER("paper"), PATENT("patent"), PROJECT("project"), AWARD("award");

    private final String code;

    OutputType(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }

    public static OutputType fromCode(String code) {
        for (OutputType value : values()) {
            if (value.code.equals(code)) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown output type");
    }
}
