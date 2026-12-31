package com.yourco.agro.farm.controller;

import com.yourco.agro.farm.dto.FieldDtos;
import com.yourco.agro.farm.repo.FieldRepository;
import com.yourco.agro.farm.service.FieldService;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import com.yourco.agro.auth.FarmAccess;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/fields")
public class FieldController {
  private final FieldRepository repo;
  private final FieldService service;
  private final FarmAccess access;

  public FieldController(FieldRepository repo, FieldService service, FarmAccess access) {
    this.repo = repo;
    this.service = service;
    this.access = access;
  }

  @PostMapping
  public Object create(@Valid @RequestBody FieldDtos.CreateFieldRequest req) {
    access.require(req.farmId, true);
    return service.create(req);
  }

  @GetMapping
  public Object list(@RequestParam(required = false) Long farmId) {
    if (farmId != null) access.require(farmId, false);
    return farmId == null ? repo.findByFarm_IdInOrderByIdAsc(access.farmIds()) : repo.findByFarm_Id(farmId);
  }

  @GetMapping("/{id}")
  public Object get(@PathVariable Long id) {
    access.require(access.fieldFarm(id), false);
    return repo.findById(id).orElseThrow();
  }

  @DeleteMapping("/{id}")
  @ApiResponse(responseCode = "200", description = "Campo eliminado.")
  @ApiResponse(responseCode = "409", description = "El campo o sus bloques tienen registros históricos.")
  public void delete(@PathVariable Long id) {
    service.delete(id);
  }
}
