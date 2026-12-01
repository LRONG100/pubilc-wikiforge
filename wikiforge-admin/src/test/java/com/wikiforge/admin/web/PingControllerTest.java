package com.wikiforge.admin.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web 层切片测试：不起数据库、不起完整应用，只测 MVC 这一层。
 * （@WebMvcTest = "只装配 Web 相关的 Bean"，比 @SpringBootTest 快一个数量级）
 */
@WebMvcTest(PingController.class)
@AutoConfigureMockMvc(addFilters = false) // 关掉安全过滤器：本测试只验 MVC 契约（鉴权另有其测）
class PingControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("GET /api/ping 返回统一 Result 包装的 pong")
    void ping_returns_pong() throws Exception {
        mockMvc.perform(get("/api/ping"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.message").value("ok"))
                .andExpect(jsonPath("$.data").value("pong"));
    }
}
