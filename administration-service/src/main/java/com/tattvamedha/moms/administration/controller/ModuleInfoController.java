package com.tattvamedha.moms.administration.controller;
import com.tattvamedha.moms.administration.dto.ModuleInfoResponse; import java.util.List; import org.springframework.security.access.prepost.PreAuthorize; import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/administration/v1")
public class ModuleInfoController {
 @GetMapping("/module-info") @PreAuthorize("hasAnyAuthority('administration.view','administration.read','platform.admin')")
 public ModuleInfoResponse moduleInfo(){return new ModuleInfoResponse("administration-service","Staff master, doctors, nurses, allied-health, non-clinical employees, multi-hospital/department assignments, professional registration, qualifications, documents, emergency contacts, shifts, leave, status history, per-staff module access CRUD, Auth authority synchronization and audit.",List.of("controller","dto","service","mapper","entity","repository","specification","security","validation","audit"));}
}
