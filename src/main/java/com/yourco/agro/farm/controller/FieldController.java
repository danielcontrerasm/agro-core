package com.yourco.agro.farm.controller;

import com.yourco.agro.farm.dto.FieldDtos;
import com.yourco.agro.farm.dto.LocationGeometryDtos.Change;
import com.yourco.agro.farm.dto.LocationGeometryDtos.Shape;
import com.yourco.agro.farm.dto.LocationGeometryDtos.UpdatePolygon;
import com.yourco.agro.farm.repo.FieldRepository;
import com.yourco.agro.farm.service.FieldService;
import com.yourco.agro.farm.service.LocationReshapeService;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import com.yourco.agro.auth.FarmAccess;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/fields")
public class FieldController {
  private final FieldRepository repo;
  private final FieldService service;
  private final LocationReshapeService reshapes;
  private final FarmAccess access;

  public FieldController(FieldRepository repo, FieldService service, LocationReshapeService reshapes, FarmAccess access) {
    this.repo = repo;
    this.service = service;
    this.reshapes = reshapes;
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

  @PutMapping("/{id}/geometry")
  @ApiResponse(responseCode = "200", description = "Contorno guardado. Las medidas y los registros no cambian.")
  @ApiResponse(responseCode = "400", description = "El contorno no es válido.")
  @ApiResponse(responseCode = "409", description = "El campo cambió o el contorno afecta otra ubicación.")
  public Shape reshape(@PathVariable Long id, @Valid @RequestBody UpdatePolygon request) {
    return reshapes.reshapeField(id, request);
  }

  @GetMapping("/{id}/geometry-changes")
  public List<Change> listGeometryChanges(@PathVariable Long id) {
    return reshapes.listFieldChanges(id);
  }

  @DeleteMapping("/{id}")
  @ApiResponse(responseCode = "200", description = "Campo eliminado.")
  @ApiResponse(responseCode = "409", description = "El campo o sus bloques tienen registros históricos.")
  public void delete(@PathVariable Long id) {
    service.delete(id);
  }
}
