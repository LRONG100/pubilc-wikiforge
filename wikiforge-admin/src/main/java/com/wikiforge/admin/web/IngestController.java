package com.wikiforge.admin.web;

import com.wikiforge.common.api.Result;
import com.wikiforge.ingest.IngestPlan;
import com.wikiforge.ingest.IngestService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * 编译流水线入口（阶段 5 异步版）：
 * 上传/文本 → 秒回 SUBMITTED（编译在 MQ worker 跑）→ 轮询 GET 看状态
 * → PLANNED 后确认/拒绝；失败进 DLQ 可 /retry 拉起（断点续跑）。
 */
@RestController
@RequestMapping("/api/ingest")
public class IngestController {

    private final IngestService ingestService;

    public IngestController(IngestService ingestService) {
        this.ingestService = ingestService;
    }

    public record TextRequest(String title, String content) {
    }

    @PostMapping
    public Result<IngestPlan> upload(@RequestParam("file") MultipartFile file) throws IOException {
        return Result.ok(ingestService.submitBytes(file.getOriginalFilename(), file.getBytes()));
    }

    @PostMapping("/text")
    public Result<IngestPlan> fromText(@RequestBody TextRequest req) {
        return Result.ok(ingestService.submitMarkdown(req.title(), req.content()));
    }

    @GetMapping
    public Result<java.util.List<IngestPlan>> list() {
        return Result.ok(ingestService.list());
    }

    @GetMapping("/{id}")
    public Result<IngestPlan> get(@PathVariable Long id) {
        return Result.ok(ingestService.get(id));
    }

    @PostMapping("/{id}/confirm")
    public Result<IngestPlan> confirm(@PathVariable Long id) {
        return Result.ok(ingestService.confirm(id));
    }

    @PostMapping("/{id}/reject")
    public Result<Void> reject(@PathVariable Long id) {
        ingestService.reject(id);
        return Result.ok();
    }

    /** DLQ/FAILED 任务人工拉起（重新入队，断点续跑） */
    @PostMapping("/{id}/retry")
    public Result<IngestPlan> retry(@PathVariable Long id) {
        return Result.ok(ingestService.retry(id));
    }
}
