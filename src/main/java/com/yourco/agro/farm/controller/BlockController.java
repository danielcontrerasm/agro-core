package com.yourco.agro.farm.controller;

import com.yourco.agro.farm.dto.BlockDtos;
import com.yourco.agro.farm.dto.LocationGeometryDtos.Change;
import com.yourco.agro.farm.dto.LocationGeometryDtos.Shape;
import com.yourco.agro.farm.dto.LocationGeometryDtos.UpdatePolygon;
import com.yourco.agro.farm.repo.BlockRepository;
import com.yourco.agro.farm.service.BlockService;
import com.yourco.agro.farm.service.LocationReshapeService;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import com.yourco.agro.auth.FarmAccess;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/blocks")
public class BlockController {
  private final BlockRepository repo;
  private final BlockService service;
  private final LocationReshapeService reshapes;
  private final FarmAccess access;

  public BlockController(BlockRepository repo, BlockService service, LocationReshapeService reshapes, FarmAccess access) {
    this.repo = repo;
    this.service = service;
    this.reshapes = reshapes;
    this.access = access;
  }

  @PostMapping
  public Object create(@Valid @RequestBody BlockDtos.CreateBlockRequest req) {
    access.require(access.fieldFarm(req.fieldId), true);
    return service.create(req);
  }

  @GetMapping
  public Object list(@RequestParam(required = false) Long fieldId) {
    if (fieldId != null) access.require(access.fieldFarm(fieldId), false);
    return fieldId == null ? repo.findByField_Farm_IdInOrderByIdAsc(access.farmIds()) : repo.findByField_Id(fieldId);
  }

  @GetMapping("/{id}")
  public Object get(@PathVariable Long id) {
    access.require(access.blockFarm(id), false);
    return repo.findById(id).orElseThrow();
  }

  @PutMapping("/{id}/geometry")
  @ApiResponse(responseCode = "200", description = "Contorno guardado. Las medidas y los registros no cambian.")
  @ApiResponse(responseCode = "400", description = "El contorno no es válido.")
  @ApiResponse(responseCode = "409", description = "El bloque cambió o el contorno afecta otra ubicación.")
  public Shape reshape(@PathVariable Long id, @Valid @RequestBody UpdatePolygon request) {
    return reshapes.reshapeBlock(id, request);
  }

  @GetMapping("/{id}/geometry-changes")
  public List<Change> listGeometryChanges(@PathVariable Long id) {
    return reshapes.listBlockChanges(id);
  }

  @DeleteMapping("/{id}")
  @ApiResponse(responseCode = "200", description = "Bloque eliminado.")
  @ApiResponse(responseCode = "409", description = "El bloque tiene registros históricos.")
  public void delete(@PathVariable Long id) {
    service.delete(id);
  }
}
