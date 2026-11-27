package com.tattvamedha.moms.billing.service;

import com.tattvamedha.moms.billing.entity.Invoice;
import com.tattvamedha.moms.billing.entity.enums.InvoiceStatus;
import com.tattvamedha.moms.billing.repository.InvoiceRepository;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.files.FileReferenceClient;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Receipts, supporting documents and refund paperwork of an invoice, kept in the central file store. Financial
 * files are part of the books: they can be removed only while the invoice is a draft, and are never auto-deleted.
 */
@Service
@RequiredArgsConstructor
public class InvoiceAttachmentService {

    public static final String CATEGORY = "BILLING_ATTACHMENT";

    private final InvoiceRepository invoices;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;
    private final FileReferenceClient files;

    @Transactional
    public void add(UUID invoiceId, UUID fileId) {
        Scope scope = scopes.hospitalScope();
        Invoice invoice = lock(scope, invoiceId);
        if (invoice.getStatus() == InvoiceStatus.CANCELLED) {
            throw new InvalidStateTransitionException("Files cannot be added to a cancelled invoice.");
        }
        files.attach(scope, fileId, CATEGORY, invoice.getId());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "INVOICE_ATTACHMENT_ADDED", "Invoice", invoice.getId(),
                invoice.getPatientId(), fileId.toString());
    }

    @Transactional
    public void remove(UUID invoiceId, UUID fileId) {
        Scope scope = scopes.hospitalScope();
        Invoice invoice = lock(scope, invoiceId);
        if (invoice.getStatus() != InvoiceStatus.DRAFT) {
            throw new InvalidStateTransitionException("Files of an issued invoice are part of the financial record and cannot be removed.");
        }
        files.retire(scope, fileId, invoice.getId());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "INVOICE_ATTACHMENT_REMOVED", "Invoice", invoice.getId(),
                invoice.getPatientId(), fileId.toString());
    }

    private Invoice lock(Scope scope, UUID id) {
        return invoices.lockById(id, scope.tenantId(), scope.hospitalId()).orElseThrow(() -> new ResourceNotFoundException("Invoice"));
    }
}
