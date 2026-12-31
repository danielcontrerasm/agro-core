package com.yourco.agro.fertilization;

import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.util.Map;
import static com.yourco.agro.fertilization.FertilizationDtos.*;

@RestController
@RequestMapping("/api/v1/fertilization")
public class FertilizationController {
  private final FertilizationService service;
  private final FertilizationCoverageService coverage;
  private final FertilizationOccurrenceService occurrences;

  public FertilizationController(FertilizationService service, FertilizationCoverageService coverage,
      FertilizationOccurrenceService occurrences) {
    this.service = service;
    this.coverage = coverage;
    this.occurrences = occurrences;
  }
  @GetMapping public Map<String,Object> list(@RequestParam long farmId) { return service.list(farmId); }
  @GetMapping("/profiles") public java.util.List<Map<String,Object>> profiles(@RequestParam long farmId,
      @RequestParam(defaultValue = "false") boolean includeInactive) { return service.profiles(farmId, includeInactive); }
  @PostMapping("/profiles") @ResponseStatus(HttpStatus.CREATED)
  public Map<String,Object> profile(@Valid @RequestBody Profile request) { return service.createProfile(request); }
  @PutMapping("/profiles/{id}")
  public Map<String,Object> updateProfile(@PathVariable long id, @Valid @RequestBody ProfileUpdate request) {
    return service.updateProfile(id, request);
  }
  @PostMapping("/profiles/{id}/deactivate")
  public Map<String,Object> deactivateProfile(@PathVariable long id, @Valid @RequestBody CatalogRevision request) {
    return service.setProfileActive(id, request.revision(), false);
  }
  @PostMapping("/profiles/{id}/activate")
  public Map<String,Object> activateProfile(@PathVariable long id, @Valid @RequestBody CatalogRevision request) {
    return service.setProfileActive(id, request.revision(), true);
  }
  @GetMapping("/products") public java.util.List<Map<String,Object>> products(@RequestParam long farmId,
      @RequestParam(defaultValue = "false") boolean includeInactive) { return service.products(farmId, includeInactive); }
  @PostMapping("/products") @ResponseStatus(HttpStatus.CREATED)
  public Map<String,Object> product(@Valid @RequestBody Product request) { return service.createProduct(request); }
  @PutMapping("/products/{id}")
  public Map<String,Object> updateProduct(@PathVariable long id, @Valid @RequestBody ProductUpdate request) {
    return service.updateProduct(id, request);
  }
  @PostMapping("/products/{id}/deactivate")
  public Map<String,Object> deactivateProduct(@PathVariable long id, @Valid @RequestBody CatalogRevision request) {
    return service.setProductActive(id, request.revision(), false);
  }
  @PostMapping("/products/{id}/activate")
  public Map<String,Object> activateProduct(@PathVariable long id, @Valid @RequestBody CatalogRevision request) {
    return service.setProductActive(id, request.revision(), true);
  }
  @PostMapping("/analyses") @ResponseStatus(HttpStatus.CREATED)
  public Map<String,Object> analysis(@Valid @RequestBody Analysis request) { return service.createAnalysis(request); }
  @PostMapping("/analyses/{id}/review") public Map<String,Object> review(@PathVariable long id,@Valid @RequestBody Review request) { return service.review(id,request); }
  @PostMapping("/plans") @ResponseStatus(HttpStatus.CREATED)
  public Map<String,Object> plan(@Valid @RequestBody Plan request) { return service.createPlan(request); }
  @PostMapping("/plans/{id}/approve") public Map<String,Object> approve(@PathVariable long id,@Valid @RequestBody Decision request) { return service.decision(id,request,true); }
  @PostMapping("/plans/{id}/cancel") public Map<String,Object> cancel(@PathVariable long id,@Valid @RequestBody Decision request) { return service.decision(id,request,false); }
  @PostMapping("/plans/{id}/task") public Map<String,Object> task(@PathVariable long id) { return service.task(id); }
  @PatchMapping("/plans/{id}/tasks/{taskId}/assignment") @ResponseStatus(HttpStatus.NO_CONTENT)
  public void assignTask(@PathVariable long id, @PathVariable long taskId, @Valid @RequestBody TaskAssignment request) {
    service.assignTask(id, taskId, request);
  }
  @PostMapping("/plans/{planId}/occurrences/{taskId}/reschedule")
  public Occurrence rescheduleOccurrence(@PathVariable long planId, @PathVariable long taskId,
      @Valid @RequestBody RescheduleOccurrence request) {
    return occurrences.reschedule(planId, taskId, request);
  }
  @PostMapping("/plans/{planId}/occurrences/{taskId}/cancel-balance")
  public Occurrence cancelOccurrenceBalance(@PathVariable long planId, @PathVariable long taskId,
      @Valid @RequestBody CancelOccurrenceBalance request) {
    return occurrences.cancelBalance(planId, taskId, request);
  }
  @PostMapping("/plans/{id}/applications") @ResponseStatus(HttpStatus.CREATED)
  public Map<String,Object> apply(@PathVariable long id,@Valid @RequestBody Application request) { return service.apply(id,request); }
  @PostMapping("/applications/{id}/corrections") @ResponseStatus(HttpStatus.CREATED)
  public Map<String,Object> correctApplication(@PathVariable long id, @Valid @RequestBody ApplicationCorrectionRequest request) {
    return service.correctApplication(id, request);
  }
  @GetMapping("/plans/{id}/coverage")
  public PlanCoverage getPlanCoverage(@PathVariable long id, @RequestParam(required = false) Long taskId) {
    return coverage.getPlanCoverage(id, taskId);
  }
  @PostMapping("/plans/{id}/followups") @ResponseStatus(HttpStatus.NO_CONTENT)
  public void followup(@PathVariable long id,@Valid @RequestBody Followup request) { service.followup(id,request); }
  @PostMapping(value="/analyses/{id}/report",consumes=MediaType.MULTIPART_FORM_DATA_VALUE) @ResponseStatus(HttpStatus.NO_CONTENT)
  public void report(@PathVariable long id,@RequestParam MultipartFile file) throws IOException { service.report(id,file.getBytes(),file.getContentType()); }
  @GetMapping("/analyses/{id}/report") public ResponseEntity<byte[]> report(@PathVariable long id) {
    return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).header("Content-Disposition","attachment; filename=lab-"+id+".pdf").header("X-Content-Type-Options","nosniff").cacheControl(CacheControl.noStore()).body(service.report(id));
  }
}
