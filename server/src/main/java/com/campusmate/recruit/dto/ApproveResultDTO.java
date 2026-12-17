package com.campusmate.recruit.dto;

/**
 * 通过申请/接受邀请的事务结果（03-api-permissions-events.md §3.4）。
 */
public record ApproveResultDTO(
        ApproveItemDTO application,
        ApproveItemDTO invitation,
        ApproveMembershipDTO membership,
        ApprovePostDTO post) {

    public record ApproveItemDTO(long id, String status) {
    }

    public record ApproveMembershipDTO(long id, String role, String status) {
    }

    public record ApprovePostDTO(long id, String status, int memberCount) {
    }

    public static ApproveResultDTO ofApplication(long applicationId, long membershipId, long postId,
                                                 String postStatus, int memberCount) {
        return new ApproveResultDTO(new ApproveItemDTO(applicationId, "APPROVED"), null,
                new ApproveMembershipDTO(membershipId, "MEMBER", "ACTIVE"),
                new ApprovePostDTO(postId, postStatus, memberCount));
    }

    public static ApproveResultDTO ofInvitation(long invitationId, long membershipId, long postId,
                                                String postStatus, int memberCount) {
        return new ApproveResultDTO(null, new ApproveItemDTO(invitationId, "ACCEPTED"),
                new ApproveMembershipDTO(membershipId, "MEMBER", "ACTIVE"),
                new ApprovePostDTO(postId, postStatus, memberCount));
    }
}
