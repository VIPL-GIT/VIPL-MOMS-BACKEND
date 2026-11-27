package com.tattvamedha.moms.notification.controller;

import com.tattvamedha.moms.notification.dto.*;
import com.tattvamedha.moms.notification.service.NotificationInboxService;
import com.tattvamedha.moms.notification.util.CurrentActorService;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/notifications/v1/inbox")
public class NotificationInboxController {
    private final NotificationInboxService inbox; private final CurrentActorService actors;
    public NotificationInboxController(NotificationInboxService inbox,CurrentActorService actors){this.inbox=inbox;this.actors=actors;}
    @GetMapping @PreAuthorize("hasAuthority('notification.inbox.read') or hasAuthority('platform.admin')") public com.tattvamedha.moms.common.api.PageResponse<InboxNotificationResponse> list(@RequestParam(defaultValue="ALL") String filter,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return inbox.list(actors.requiredUserId(),filter,page,size);}
    @GetMapping("/unread-count") @PreAuthorize("hasAuthority('notification.inbox.read') or hasAuthority('platform.admin')") public InboxCountResponse unread(){return inbox.unreadCount(actors.requiredUserId());}
    @GetMapping("/{id}") @PreAuthorize("hasAuthority('notification.inbox.read') or hasAuthority('platform.admin')") public InboxNotificationResponse get(@PathVariable UUID id){return inbox.get(actors.requiredUserId(),id);}
    @PostMapping("/{id}/read") @PreAuthorize("hasAuthority('notification.inbox.update') or hasAuthority('platform.admin')") public InboxOperationResponse read(@PathVariable UUID id){return inbox.markRead(actors.requiredUserId(),id);}
    @PostMapping("/read-all") @PreAuthorize("hasAuthority('notification.inbox.update') or hasAuthority('platform.admin')") public InboxOperationResponse readAll(){return inbox.markAllRead(actors.requiredUserId());}
    @PostMapping("/{id}/archive") @PreAuthorize("hasAuthority('notification.inbox.update') or hasAuthority('platform.admin')") public InboxOperationResponse archive(@PathVariable UUID id){return inbox.archive(actors.requiredUserId(),id);}
    @PostMapping("/archive-read") @PreAuthorize("hasAuthority('notification.inbox.update') or hasAuthority('platform.admin')") public InboxOperationResponse archiveRead(){return inbox.archiveRead(actors.requiredUserId());}
}
