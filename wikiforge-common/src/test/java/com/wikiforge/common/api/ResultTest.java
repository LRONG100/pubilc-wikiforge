package com.wikiforge.common.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ResultTest {

    @Test
    @DisplayName("ok：携带数据，成功标志为真")
    void ok_carries_data() {
        Result<String> r = Result.ok("pong");
        assertThat(r.isSuccess()).isTrue();
        assertThat(r.code()).isZero();
        assertThat(r.data()).isEqualTo("pong");
    }

    @Test
    @DisplayName("error(ErrorCode)：携带错误码与默认文案")
    void error_carries_code_and_message() {
        Result<Void> r = Result.error(ErrorCode.NOT_FOUND);
        assertThat(r.isSuccess()).isFalse();
        assertThat(r.code()).isEqualTo(404);
        assertThat(r.message()).isEqualTo("资源不存在");
    }

    @Test
    @DisplayName("error(code, message)：支持业务自定义码")
    void error_supports_custom_code() {
        Result<Void> r = Result.error(10001, "工单不存在");
        assertThat(r.code()).isEqualTo(10001);
        assertThat(r.message()).isEqualTo("工单不存在");
    }
}
