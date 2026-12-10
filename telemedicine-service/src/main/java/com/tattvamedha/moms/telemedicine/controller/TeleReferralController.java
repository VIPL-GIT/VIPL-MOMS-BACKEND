package com.tattvamedha.moms.telemedicine.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.telemedicine.dto.ReferralDtos.*;
import com.tattvamedha.moms.telemedicine.entity.enums.Specialty;
import com.tattvamedha.moms.telemedicine.entity.enums.TeleReferralStatus;
import com.tattvamedha.moms.telemedicine.service.TeleAttachmentService;
import com.tattvamedha.moms.telemedicine.service.TeleReferralService;
import com.tattvamedha.moms.telemedicine.video.JoinTicket;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Spoke-to-hub teleconsultation referrals. Referring needs the clinical permission to document encounters (MO / CHO);
 * answering at the hub needs the consultation permission. The caller's working hospital decides the side.
 */
@RestController
@RequestMapping("/api/v1/telemedicine/referrals")
@Tag(name = "Spoke-to-hub referrals")
public class TeleReferralController {

    private static final String READ = "hasAnyAuthority('appointment.read', 'treatment.read')";
    private static final String REFER = "hasAnyAuthority('treatment.encounter.manage', 'appointment.consult')";
    private static final String ANSWER = "hasAuthority('appointment.consult')";

    private final TeleReferralService service;
    private final com.tattvamedha.moms.telemedicine.service.TeleAttachmentService attachments;

    public TeleReferralController(TeleReferralService service, com.tattvamedha.moms.telemedicine.service.TeleAttachmentService attachments) {
        this.service = service;
        this.attachments = attachments;
    }

    @GetMapping("/specialties")
    @PreAuthorize(READ)
    public ApiResponse<List<Specialty>> specialties() {
        return ApiResponse.ok(Arrays.asList(Specialty.values()));
    }

    @GetMapping("/hubs")
    @Operation(summary = "Hubs this facility can refer to, nearest first, with who is on duty now")
    @PreAuthorize(READ)
    public ApiResponse<List<HubOption>> hubs(@RequestParam(required = false) Specialty specialty) {
        return ApiResponse.ok(service.hubs(specialty));
    }

    @PostMapping
    @Operation(summary = "Refer a patient to a hub specialist (consent recorded)")
    @PreAuthorize(REFER)
    public ResponseEntity<ApiResponse<ReferralResponse>> create(@Valid @RequestBody CreateReferralRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("TELE_REFERRAL_REQUESTED", "Referral sent to the hub.", service.create(r)));
    }

    @GetMapping
    @Operation(summary = "INCOMING (this hospital as hub, most urgent first) or OUTGOING (as spoke, newest first)")
    @PreAuthorize(READ)
    public ApiResponse<PageResponse<ReferralResponse>> list(@RequestParam(defaultValue = "INCOMING") String box,
                                                            @RequestParam(required = false) TeleReferralStatus status,
                                                            @RequestParam(defaultValue = "false") boolean overdue,
                                                            @RequestParam(defaultValue = "0") int page,
                                                            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.list(box, status, overdue, page, size));
    }

    @GetMapping("/{id}")
    @PreAuthorize(READ)
    public ApiResponse<ReferralResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @GetMapping("/{id}/events")
    @PreAuthorize(READ)
    public ApiResponse<List<ReferralEventResponse>> events(@PathVariable UUID id) {
        return ApiResponse.ok(service.events(id));
    }

    @PostMapping("/{id}/accept")
    @PreAuthorize(ANSWER)
    public ApiResponse<ReferralResponse> accept(@PathVariable UUID id, @Valid @RequestBody(required = false) AcceptReferralRequest r) {
        return ApiResponse.ok("TELE_REFERRAL_ACCEPTED", "Referral accepted.", service.accept(id, r));
    }

    @PostMapping("/{id}/decline")
    @PreAuthorize(ANSWER)
    public ApiResponse<ReferralResponse> decline(@PathVariable UUID id, @Valid @RequestBody ReasonRequest r) {
        return ApiResponse.ok("TELE_REFERRAL_DECLINED", "Referral declined.", service.decline(id, r.reason()));
    }

    @PostMapping("/{id}/escalate")
    @Operation(summary = "Pass the referral to the next hub up the network")
    @PreAuthorize(ANSWER)
    public ApiResponse<ReferralResponse> escalate(@PathVariable UUID id, @Valid @RequestBody ReasonRequest r) {
        return ApiResponse.ok("TELE_REFERRAL_ESCALATED", "Referral escalated.", service.escalate(id, r.reason()));
    }

    @PostMapping("/{id}/advice")
    @PreAuthorize(ANSWER)
    public ApiResponse<ReferralResponse> advise(@PathVariable UUID id, @Valid @RequestBody AdviceRequest r) {
        return ApiResponse.ok("TELE_REFERRAL_ADVISED", "Advice sent to the referring facility.", service.advise(id, r));
    }

    @PostMapping("/{id}/close")
    @PreAuthorize(REFER)
    public ApiResponse<ReferralResponse> close(@PathVariable UUID id, @Valid @RequestBody(required = false) CloseReferralRequest r) {
        return ApiResponse.ok("TELE_REFERRAL_CLOSED", "Referral closed.", service.close(id, r == null ? null : r.note()));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize(REFER)
    public ApiResponse<ReferralResponse> cancel(@PathVariable UUID id, @Valid @RequestBody ReasonRequest r) {
        return ApiResponse.ok("TELE_REFERRAL_CANCELLED", "Referral cancelled.", service.cancel(id, r.reason()));
    }

    @PostMapping("/{id}/pmjay")
    @Operation(summary = "Record the patient's PM-JAY (Ayushman Bharat) cover, as checked by staff")
    @PreAuthorize("hasAnyAuthority('treatment.encounter.manage', 'appointment.consult', 'appointment.checkin', 'billing.payer.manage')")
    public ApiResponse<ReferralResponse> pmjay(@PathVariable UUID id, @Valid @RequestBody PmjayRequest r) {
        return ApiResponse.ok("TELE_REFERRAL_PMJAY_RECORDED", "PM-JAY status recorded.", service.recordPmjay(id, r));
    }

    @GetMapping("/{id}/transfer-options")
    @Operation(summary = "Hospitals above the referring facility, with PM-JAY empanelment, for a transfer")
    @PreAuthorize(READ)
    public ApiResponse<List<TransferOption>> transferOptions(@PathVariable UUID id) {
        return ApiResponse.ok(service.transferOptions(id));
    }

    // ------------------------------------------------------------------ store-and-forward

    @PostMapping("/{id}/request-info")
    @Operation(summary = "Hub: ask the referring facility for more information or files")
    @PreAuthorize(ANSWER)
    public ApiResponse<ReferralResponse> requestInfo(@PathVariable UUID id, @Valid @RequestBody InfoRequest r) {
        return ApiResponse.ok("TELE_REFERRAL_INFO_REQUESTED", "Question sent to the referring facility.", service.requestInfo(id, r.question()));
    }

    @PostMapping("/{id}/info-reply")
    @Operation(summary = "Spoke: answer the hub's question")
    @PreAuthorize("hasAnyAuthority('treatment.encounter.manage', 'appointment.consult', 'appointment.checkin')")
    public ApiResponse<ReferralResponse> replyInfo(@PathVariable UUID id, @Valid @RequestBody InfoReplyRequest r) {
        return ApiResponse.ok("TELE_REFERRAL_INFO_PROVIDED", "Reply sent to the hub.", service.replyInfo(id, r.reply()));
    }

    @GetMapping("/{id}/attachments")
    @PreAuthorize(READ)
    public ApiResponse<List<AttachmentResponse>> attachments(@PathVariable UUID id) {
        return ApiResponse.ok(attachments.list(id));
    }

    @PostMapping("/{id}/attachments")
    @Operation(summary = "Attach an uploaded file (ECG, X-ray, photograph, report) to the referral")
    @PreAuthorize("hasAnyAuthority('treatment.encounter.manage', 'appointment.consult', 'appointment.checkin')")
    public ResponseEntity<ApiResponse<AttachmentResponse>> attach(@PathVariable UUID id, @Valid @RequestBody AttachmentRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("TELE_FILE_ADDED", "File attached.", attachments.add(id, r)));
    }

    @GetMapping("/{id}/attachments/{attachmentId}/content")
    @Operation(summary = "Open a referral file (referring facility or the hub holding the referral)")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> content(@PathVariable UUID id, @PathVariable UUID attachmentId,
                                          @RequestParam(defaultValue = "false") boolean download) {
        TeleAttachmentService.Download d = attachments.content(id, attachmentId);
        String name = d.filename() == null ? "referral-file" : d.filename().replaceAll("[\\r\\n\"]", "_");
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(d.contentType()))
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.builder(download ? "attachment" : "inline")
                        .filename(name, java.nio.charset.StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(d.bytes());
    }

    @PostMapping("/{id}/attachments/{attachmentId}/review")
    @Operation(summary = "Hub specialist: record the finding on one file")
    @PreAuthorize(ANSWER)
    public ApiResponse<AttachmentResponse> review(@PathVariable UUID id, @PathVariable UUID attachmentId, @Valid @RequestBody FindingRequest r) {
        return ApiResponse.ok("TELE_FILE_REVIEWED", "Finding saved.", attachments.review(id, attachmentId, r.finding()));
    }

    @DeleteMapping("/{id}/attachments/{attachmentId}")
    @PreAuthorize("hasAnyAuthority('treatment.encounter.manage', 'appointment.consult', 'appointment.checkin')")
    public ApiResponse<Void> removeAttachment(@PathVariable UUID id, @PathVariable UUID attachmentId) {
        attachments.remove(id, attachmentId);
        return ApiResponse.ok("TELE_FILE_REMOVED", "File removed.", null);
    }

    /** Hub: the accepted specialist (moderator). Spoke: the health worker with the patient. Personal token, no-store. */
    @PostMapping("/{id}/join")
    @PreAuthorize("hasAnyAuthority('appointment.consult', 'treatment.encounter.manage', 'appointment.checkin')")
    public ResponseEntity<ApiResponse<JoinTicket>> join(@PathVariable UUID id, @RequestParam(required = false) Boolean audioOnly) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.ok(service.join(id, audioOnly)));
    }
}
