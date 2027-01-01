package com.campusmate.buddy;

import com.campusmate.auth.security.SecurityUtil;
import com.campusmate.buddy.mapper.BuddyExchangeMapper.Summary;
import com.campusmate.common.api.ApiResponse;
import com.campusmate.common.api.PageResult;
import com.campusmate.recruit.ContactService;
import com.campusmate.recruit.dto.ContactMemberDTO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/buddy-exchanges")
public class BuddyExchangeController {
    private final BuddyExchangeService exchanges;
    private final ContactService contacts;

    public BuddyExchangeController(BuddyExchangeService exchanges, ContactService contacts) {
        this.exchanges = exchanges;
        this.contacts = contacts;
    }

    @GetMapping
    public ApiResponse<PageResult<Summary>> list(@RequestParam(required = false) Long postId,
            @RequestParam(required = false) Long id, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(exchanges.list(SecurityUtil.currentUserId(), postId, id, page, size));
    }

    public record Decision(String channel) {}

    @PostMapping("/{id}/{action:accept|reject|revoke}")
    public ApiResponse<Void> decide(@PathVariable long id, @PathVariable String action,
                                    @RequestBody(required = false) Decision body) {
        exchanges.decide(SecurityUtil.currentUserId(), id, action, body == null ? null : body.channel());
        return ApiResponse.ok();
    }

    @GetMapping("/{id}/contact")
    public ApiResponse<ContactMemberDTO> contact(@PathVariable long id) {
        return ApiResponse.ok(contacts.buddyContact(id, SecurityUtil.currentUserId()));
    }
}
