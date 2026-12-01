package com.wikiforge.engine.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * OpenAI 兼容协议客户端（裸 HTTP，不依赖任何 LLM 框架）。
 *
 * 相对 mini-agent 版的升级（全表见 docs/stage-1-讲解.md）：
 * 1. JDK HttpClient → WebClient：请求执行链可整体替换（ExchangeFunction），
 *    测试零网络、毫秒级，还能捕获请求体做契约断言；
 * 2. throws Exception → LlmException：调用方不被异常签名绑架，错误文案面向人；
 * 3. 配置校验放在 chat() 使用时：没有 KEY 也能启动应用（admin 与 LLM 解耦）；
 * 4. 错误按状态码给可读提示（401 → 查 KEY，404 → 查 base-url...）。
 */
public class OpenAiCompatClient implements LlmClient {

    private static final Duration CALL_TIMEOUT = Duration.ofSeconds(120);
    private static final ObjectMapper ERROR_PARSER = new ObjectMapper();

    private final WebClient webClient;
    private final LlmProperties props;

    public OpenAiCompatClient(WebClient webClient, LlmProperties props) {
        this.webClient = Objects.requireNonNull(webClient, "webClient");
        this.props = Objects.requireNonNull(props, "props");
    }

    @Override
    public String model() {
        return props.model();
    }

    @Override
    public ChatResponse chat(List<Message> messages, List<ToolSpec> tools) {
        if (messages == null || messages.isEmpty()) {
            throw new IllegalArgumentException("messages 不能为空");
        }
        String baseUrl = normalizeBaseUrl(requireConfig(props.baseUrl(), "LLM_BASE_URL"));
        String apiKey = requireConfig(props.apiKey(), "LLM_API_KEY");

        ChatRequest request = new ChatRequest(
                requireConfig(props.model(), "LLM_MODEL"),
                messages,
                (tools == null || tools.isEmpty()) ? null : tools);

        ChatResponse response;
        try {
            response = webClient.post()
                    .uri(baseUrl + "/chat/completions")
                    .header("Authorization", "Bearer " + apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(request)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, resp ->
                            resp.bodyToMono(String.class)
                                    .defaultIfEmpty("")
                                    .flatMap(body -> Mono.error(toLlmException(resp.statusCode(), body))))
                    .bodyToMono(ChatResponse.class)
                    .switchIfEmpty(Mono.error(new LlmException("LLM 返回空响应")))
                    .block(CALL_TIMEOUT);
        } catch (LlmException e) {
            throw e;
        } catch (RuntimeException e) {
            // 网络抖动 / 超时 / JSON 解析失败都在这兜住，保证出口只有 LlmException
            throw new LlmException("LLM 调用失败：" + e.getMessage(), e);
        }
        if (response == null) {
            throw new LlmException("LLM 返回空响应");
        }
        return response;
    }

    /** 校验延迟到使用时：无 KEY 的机器照样能起服务、跑别的模块测试 */
    private static String requireConfig(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new LlmException(name + " 未配置：设置环境变量后重启应用（见 docs/stage-1-讲解.md 验证清单）");
        }
        return value;
    }

    private static String normalizeBaseUrl(String baseUrl) {
        return baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    /** 把 HTTP 错误翻译成人话；能解析出服务端 error.message 就带上 */
    private static LlmException toLlmException(HttpStatusCode status, String body) {
        String hint = switch (status.value()) {
            case 400 -> "请求不合法：可能是模型名不对或不支持 tool calling";
            case 401 -> "鉴权失败：请检查 LLM_API_KEY 是否正确";
            case 403 -> "无权限：该 KEY 可能没有这个模型的访问权";
            case 404 -> "接口不存在：请检查 LLM_BASE_URL 是否是 OpenAI 兼容端点";
            case 429 -> "限流或欠费：稍后重试，或检查账户余额";
            default -> "LLM API 返回 " + status.value();
        };
        String detail = extractErrorMessage(body);
        return new LlmException(detail.isEmpty() ? hint : hint + "；服务端说：" + detail);
    }

    /** OpenAI 风格 {"error":{"message":"..."}}；解析不出来就截断原样返回 */
    private static String extractErrorMessage(String body) {
        if (body == null || body.isBlank()) {
            return "";
        }
        try {
            JsonNode msg = ERROR_PARSER.readTree(body).path("error").path("message");
            if (msg.isTextual()) {
                return msg.asText();
            }
        } catch (Exception ignore) {
            // 不是 JSON，走截断兜底
        }
        return body.length() > 200 ? body.substring(0, 200) + "..." : body;
    }
}
