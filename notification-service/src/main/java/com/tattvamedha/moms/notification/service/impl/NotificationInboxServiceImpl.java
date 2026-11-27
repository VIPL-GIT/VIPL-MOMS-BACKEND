package com.tattvamedha.moms.notification.service.impl;

import com.tattvamedha.moms.notification.dto.*;
import com.tattvamedha.moms.notification.entity.NotificationDelivery;
import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.exception.ResourceNotFoundException;
import com.tattvamedha.moms.notification.repository.NotificationDeliveryRepository;
import com.tattvamedha.moms.notification.service.NotificationInboxService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationInboxServiceImpl implements NotificationInboxService {
    private static final org.slf4j.Logger log=org.slf4j.LoggerFactory.getLogger(NotificationInboxServiceImpl.class);
    private final NotificationDeliveryRepository deliveries;
    public NotificationInboxServiceImpl(NotificationDeliveryRepository deliveries){this.deliveries=deliveries;}
    @Override @Transactional(readOnly=true) public com.tattvamedha.moms.common.api.PageResponse<InboxNotificationResponse> list(UUID userId,String filter,int page,int size){
        String view=filter==null?"ALL":filter.trim().toUpperCase(java.util.Locale.ROOT);
        if(!java.util.Set.of("ALL","UNREAD","READ","ARCHIVED").contains(view)) view="ALL";
        return com.tattvamedha.moms.common.api.PageResponse.of(deliveries.inbox(userId,NotificationChannel.IN_APP,view,com.tattvamedha.moms.common.api.PageRequests.newestFirst(page,size)),this::map);
    }
    @Override @Transactional public InboxNotificationResponse get(UUID userId,UUID id){NotificationDelivery d=owned(userId,id);if(d.getReadAt()==null)d.setReadAt(Instant.now());return map(d);}
    @Override @Transactional(readOnly=true) public InboxCountResponse unreadCount(UUID userId){return new InboxCountResponse(deliveries.countByRecipientUserIdAndChannelAndReadAtIsNullAndArchivedAtIsNull(userId,NotificationChannel.IN_APP));}
    @Override @Transactional public InboxOperationResponse markRead(UUID userId,UUID id){NotificationDelivery d=owned(userId,id);if(d.getReadAt()==null)d.setReadAt(Instant.now());return op("MARK_READ",1,"Notification marked as read");}
    @Override @Transactional public InboxOperationResponse markAllRead(UUID userId){int n=deliveries.markAllRead(userId,NotificationChannel.IN_APP,Instant.now());log.info("Inbox marked all read userId={} count={}",userId,n);return op("MARK_ALL_READ",n,"All notifications marked as read");}
    @Override @Transactional public InboxOperationResponse archive(UUID userId,UUID id){NotificationDelivery d=owned(userId,id);d.setArchivedAt(Instant.now());return op("ARCHIVE",1,"Notification archived");}
    @Override @Transactional public InboxOperationResponse archiveRead(UUID userId){int n=deliveries.archiveRead(userId,NotificationChannel.IN_APP,Instant.now());log.info("Inbox archived read notifications userId={} count={}",userId,n);return op("ARCHIVE_READ",n,"Read notifications archived");}
    private NotificationDelivery owned(UUID userId,UUID id){return deliveries.findByIdAndRecipientUserIdAndChannel(id,userId,NotificationChannel.IN_APP).orElseThrow(()->new ResourceNotFoundException("Inbox notification not found"));}
    private InboxNotificationResponse map(NotificationDelivery d){var n=d.getNotification();return new InboxNotificationResponse(d.getId(),n.getId(),n.getNotificationType(),n.getPriority(),d.getSubject(),d.getBody(),d.getReadAt()!=null,d.getArchivedAt()!=null,d.getCreatedAt(),d.getReadAt(),d.getArchivedAt(),n.getExternalReference());}
    private InboxOperationResponse op(String o,int count,String m){return new InboxOperationResponse(o,count,m,Instant.now());}
}
