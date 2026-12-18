package com.campusmate.post;

import com.campusmate.ai.AiService;
import com.campusmate.ai.dto.PolishRequest;
import com.campusmate.ai.dto.PolishResponse;
import com.campusmate.auth.security.SecurityUtil;
import com.campusmate.common.api.ApiResponse;
import com.campusmate.common.api.PageResult;
import com.campusmate.post.dto.CreateSeekPostRequest;
import com.campusmate.post.dto.PatchSeekPostRequest;
import com.campusmate.post.dto.PostSummaryDTO;
import com.campusmate.post.dto.SeekListQuery;
import com.campusmate.post.dto.SeekPostDetailDTO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 个人求组帖（03-api-permissions-events.md §2.4）。
 * /polish（AI 润色）见 AIService：仅作者，建议不写入（AI-AUT）。
 */
@RestController
@RequestMapping("/api/v1/seek-posts")
public class SeekPostController {

    private final SeekPostService seekPostService;
    private final AiService aiService;

    public SeekPostController(SeekPostService seekPostService, AiService aiService) {
        this.seekPostService = seekPostService;
        this.aiService = aiService;
    }

    @GetMapping
    public ApiResponse<PageResult<PostSummaryDTO>> list(
            @RequestParam(required = false) Long courseId,
            @RequestParam(required = false) String grade,
            @RequestParam(required = false) String major,
            @RequestParam(required = false) String skill,
            @RequestParam(required = false) String expectedRole,
            @RequestParam(required = false) String timeSlot,
            @RequestParam(required = false) Boolean acceptInvitation,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String keyword, // 前端 Mock 历史参数，兼容保留
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) Long teamPostId, // 作者视角匹配
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        SeekListQuery query = new SeekListQuery(courseId, grade, major, skill, expectedRole, timeSlot,
                acceptInvitation, status, q != null ? q : keyword, sort, page, size);
        return ApiResponse.ok(seekPostService.list(query, SecurityUtil.currentUserIdOrNull(), teamPostId));
    }

    @GetMapping("/{id}")
    public ApiResponse<SeekPostDetailDTO> detail(@PathVariable long id,
                                                 @RequestParam(required = false) Long teamPostId) {
        return ApiResponse.ok(seekPostService.detail(id, SecurityUtil.currentUserIdOrNull(), teamPostId));
    }

    @PostMapping
    public ApiResponse<PostSummaryDTO> create(@Valid @RequestBody CreateSeekPostRequest req) {
        return ApiResponse.ok(seekPostService.create(SecurityUtil.currentUserId(), req));
    }

    @PatchMapping("/{id}")
    public ApiResponse<SeekPostDetailDTO> patch(@PathVariable long id,
                                                @Valid @RequestBody PatchSeekPostRequest req) {
        return ApiResponse.ok(seekPostService.patch(SecurityUtil.currentUserId(), id, req));
    }

    @PostMapping("/{id}/pause")
    public ApiResponse<SeekPostDetailDTO> pause(@PathVariable long id) {
        return ApiResponse.ok(seekPostService.pause(SecurityUtil.currentUserId(), id));
    }

    @PostMapping("/{id}/resume")
    public ApiResponse<SeekPostDetailDTO> resume(@PathVariable long id) {
        return ApiResponse.ok(seekPostService.resume(SecurityUtil.currentUserId(), id));
    }

    @PostMapping("/{id}/close")
    public ApiResponse<SeekPostDetailDTO> close(@PathVariable long id) {
        return ApiResponse.ok(seekPostService.close(SecurityUtil.currentUserId(), id));
    }

    @PostMapping("/{id}/reopen")
    public ApiResponse<SeekPostDetailDTO> reopen(@PathVariable long id) {
        return ApiResponse.ok(seekPostService.reopen(SecurityUtil.currentUserId(), id));
    }

    @PostMapping("/{id}/republish")
    public ApiResponse<SeekPostDetailDTO> republish(@PathVariable long id,
                                                    @RequestParam @Min(1) @Max(30) int validityDays) {
        return ApiResponse.ok(seekPostService.republish(SecurityUtil.currentUserId(), id, validityDays));
    }

    @PostMapping("/{id}/polish")
    public ApiResponse<PolishResponse> polish(@PathVariable long id,
                                              @Valid @RequestBody PolishRequest req) {
        return ApiResponse.ok(aiService.polishSeekPost(SecurityUtil.currentUserId(), id, req));
    }
}
