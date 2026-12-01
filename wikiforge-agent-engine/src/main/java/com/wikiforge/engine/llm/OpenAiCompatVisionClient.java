package com.wikiforge.engine.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * OpenAI 兼容协议的视觉调用（chat/completions + content 数组 + data URL）。
 * 单独实现而不复用 OpenAiCompatClient：消息体结构不同（content 是数组），隔离更清晰。
 */
public class OpenAiCompatVisionClient implements VisionClient {

    private static final Duration CALL_TIMEOUT = Duration.ofSeconds(120);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final WebClient webClient;
    private final LlmProperties props;

    public OpenAiCompatVisionClient(WebClient webClient, LlmProperties props) {
        this.webClient = Objects.requireNonNull(webClient);
        this.props = Objects.requireNonNull(props);
    }

    @Override
    public String describeImage(byte[] imageBytes, String mimeType, String instruction) {
        if (imageBytes == null || imageBytes.length == 0) {
            throw new LlmException("图片内容为空");
        }
        String baseUrl = props.baseUrl();
        if (baseUrl == null || baseUrl.isBlank() || props.apiKey() == null || props.apiKey().isBlank()) {
            throw new LlmException("LLM_BASE_URL / LLM_API_KEY 未配置");
        }
        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        String dataUrl = "data:" + (mimeType == null ? "image/png" : mimeType) + ";base64,"
                + Base64.getEncoder().encodeToString(imageBytes);

        Map<String, Object> body = Map.of(
                "model", props.model(),
                "messages", List.of(Map.of(
                        "role", "user",
                        "content", List.of(
                                Map.of("type", "text", "text", instruction),
                                Map.of("type", "image_url", "image_url", Map.of("url", dataUrl))))));

        try {
            String resp = webClient.post()
                    .uri(baseUrl + "/chat/completions")
                    .header("Authorization", "Bearer " + props.apiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(body)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, r -> r.bodyToMono(String.class)
                            .defaultIfEmpty("")
                            .flatMap(b -> Mono.error(new LlmException(
                                    "视觉调用失败(" + r.statusCode().value() + ")：" + b))))
                    .bodyToMono(String.class)
                    .block(CALL_TIMEOUT);
            JsonNode root = MAPPER.readTree(resp);
            JsonNode text = root.path("choices").path(0).path("message").path("content");
            if (!text.isTextual() || text.asText().isBlank()) {
                throw new LlmException("视觉调用返回空内容（当前模型可能不支持图片输入，需换多模态模型或启用 OCR 兜底）");
            }
            return text.asText();
        } catch (LlmException e) {
            throw e;
        } catch (Exception e) {
            throw new LlmException("视觉调用失败：" + e.getMessage(), e);
        }
    }
}
