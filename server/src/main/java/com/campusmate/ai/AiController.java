package com.campusmate.ai;

import com.campusmate.ai.dto.MatchReasonRequest;
import com.campusmate.ai.dto.MatchReasonResponse;
import com.campusmate.ai.dto.PolishRequest;
import com.campusmate.ai.dto.PolishResponse;
import com.campusmate.auth.security.SecurityUtil;
import com.campusmate.common.api.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 辅助接口（03-api-permissions-events.md §2.6）：
 * - /ai/polish：润色，10 次/日/人（AI-LAT-2）；
 * - /ai/match-reason：推荐理由，30 次/日/人；
 * 均为登录接口，限流/降级见 AiService。
 */
@RestController
@RequestMapping("/api/v1/ai")
public class AiController {

    private final AiService aiService;

    public AiController(AiService aiService) {
        this.aiService = aiService;
    }

    @PostMapping("/polish")
    public ApiResponse<PolishResponse> polish(@Valid @RequestBody PolishRequest req) {
        return ApiResponse.ok(aiService.polish(SecurityUtil.currentUserId(), req));
    }

    @PostMapping("/match-reason")
    public ApiResponse<MatchReasonResponse> matchReason(@Valid @RequestBody MatchReasonRequest req) {
        return ApiResponse.ok(aiService.matchReason(SecurityUtil.currentUserId(), req));
    }
}
