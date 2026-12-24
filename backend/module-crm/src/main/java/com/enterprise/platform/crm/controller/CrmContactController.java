package com.enterprise.platform.crm.controller;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import com.enterprise.platform.common.audit.AuditLog;
import com.enterprise.platform.crm.dto.CrmDtos.ContactFilter;
import com.enterprise.platform.crm.dto.CrmDtos.ContactSaveRequest;
import com.enterprise.platform.crm.dto.CrmDtos.ContactView;
import com.enterprise.platform.crm.service.CrmContactService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/crm/contacts")
@Tag(name = "CRM Contacts", description = "Contacts attached to CRM customers")
public class CrmContactController {

  private final CrmContactService contactService;

  public CrmContactController(CrmContactService contactService) {
    this.contactService = contactService;
  }

  @GetMapping
  @PreAuthorize("hasAuthority('crm:contact:list')")
  public Result<PageResult<ContactView>> list(@ModelAttribute ContactFilter filter) {
    return Result.success(contactService.list(filter));
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAuthority('crm:contact:list')")
  public Result<ContactView> get(@PathVariable long id) {
    return Result.success(contactService.get(id));
  }

  @PostMapping
  @PreAuthorize("hasAuthority('crm:contact:create')")
  @AuditLog(module = "crm", action = "contact-create", resource = "crm_contact")
  public Result<ContactView> create(@Valid @RequestBody ContactSaveRequest request) {
    return Result.success(contactService.create(request));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('crm:contact:update')")
  @AuditLog(module = "crm", action = "contact-update", resource = "crm_contact")
  public Result<ContactView> update(
      @PathVariable long id, @Valid @RequestBody ContactSaveRequest request) {
    return Result.success(contactService.update(id, request));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('crm:contact:delete')")
  @AuditLog(module = "crm", action = "contact-delete", resource = "crm_contact")
  public Result<Void> delete(@PathVariable long id) {
    contactService.delete(id);
    return Result.success();
  }
}
