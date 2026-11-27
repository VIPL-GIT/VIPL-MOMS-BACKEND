package com.tattvamedha.moms.records.files;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.CurrentActor;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Uploading and opening files. Permission is checked per file: who may upload depends on the record the file is for,
 * who may open it on the kind of file and the organisation (and, for clinical documents, the hospital).
 */
@RestController
@RequestMapping("/api/v1/files")
public class FileController {

    private final FileService files;
    private final ScopeResolver scopes;

    public FileController(FileService files, ScopeResolver scopes) {
        this.files = files;
        this.scopes = scopes;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<Map<String, Object>>> upload(@RequestParam FileCategory category,
                                                                   @RequestParam UUID ownerId,
                                                                   @RequestPart("file") MultipartFile file) {
        var stored = files.upload(category, ownerId, file);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("FILE_UPLOADED", "File uploaded.", stored.view()));
    }

    /** Attached files of one record (e.g. a lab order's attachments) that the caller may see. */
    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<List<Map<String, Object>>> list(@RequestParam String category, @RequestParam UUID ownerId) {
        try {
            FileCategory.valueOf(category);
        } catch (IllegalArgumentException ex) {
            throw new com.tattvamedha.moms.common.exception.BusinessRuleException("FILE_CATEGORY_UNKNOWN", "This kind of file is not supported.");
        }
        return ApiResponse.ok(files.listForOwner(category, ownerId));
    }

    /** The limits and accepted types for each kind of upload, as they apply to the caller. */
    @GetMapping("/rules")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<Map<String, Object>> rules() {
        return ApiResponse.ok(files.clientRules());
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<Map<String, Object>> metadata(@PathVariable UUID id) {
        return ApiResponse.ok(files.metadata(id).view());
    }

    @GetMapping("/{id}/content")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Resource> content(@PathVariable UUID id, @RequestParam(defaultValue = "false") boolean thumbnail,
                                            @RequestParam(defaultValue = "false") boolean download) {
        FileService.Content c = files.content(id, thumbnail);
        String name = c.file().originalFilename() != null ? c.file().originalFilename() : "file." + c.file().extension();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(c.contentType()))
                .cacheControl(CacheControl.noStore().cachePrivate())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, (download ? ContentDisposition.attachment() : ContentDisposition.inline())
                        .filename(name, java.nio.charset.StandardCharsets.UTF_8).build().toString())
                .body(new FileSystemResource(c.path()));
    }

    /** Cancels an upload that has not been linked to any record yet. */
    @DeleteMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<Void> cancel(@PathVariable UUID id) {
        files.cancelPending(id);
        return ApiResponse.ok("FILE_REMOVED", "Upload removed.", null);
    }

    @GetMapping("/storage/overview")
    @PreAuthorize("hasAnyAuthority('files.storage.view', 'files.settings.platform.manage')")
    public ApiResponse<Map<String, Object>> overview(@RequestParam(required = false) UUID tenantId) {
        CurrentActor actor = ActorResolver.current();
        boolean platform = actor.primeSuperAdmin() || actor.has("files.settings.platform.manage");
        UUID tenant = platform ? tenantId : scopes.tenantScope();
        return ApiResponse.ok(files.overview(platform, tenant));
    }

    @PostMapping("/storage/cleanup")
    @PreAuthorize("hasAuthority('files.settings.platform.manage')")
    public ApiResponse<FileService.CleanupResult> cleanup() {
        return ApiResponse.ok("FILE_CLEANUP_DONE", "Clean-up finished.", files.cleanup(java.time.Instant.now()));
    }
}
