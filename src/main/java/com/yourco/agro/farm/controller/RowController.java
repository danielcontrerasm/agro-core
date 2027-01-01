package com.yourco.agro.farm.controller;

import com.yourco.agro.farm.dto.RowDtos;
import com.yourco.agro.farm.dto.LocationGeometryDtos.Change;
import com.yourco.agro.farm.dto.LocationGeometryDtos.Shape;
import com.yourco.agro.farm.dto.LocationGeometryDtos.UpdateLine;
import com.yourco.agro.farm.repo.RowRepository;
import com.yourco.agro.farm.service.LocationReshapeService;
import com.yourco.agro.farm.service.RowService;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import com.yourco.agro.auth.FarmAccess;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/rows")
public class RowController {
  private final RowRepository repo;
  private final RowService service;
  private final LocationReshapeService reshapes;
  private final FarmAccess access;

  public RowController(RowRepository repo, RowService service, LocationReshapeService reshapes, FarmAccess access) {
    this.repo = repo;
    this.service = service;
    this.reshapes = reshapes;
    this.access = access;
  }

  @PostMapping
  public Object create(@Valid @RequestBody RowDtos.CreateRowRequest req) {
    access.require(access.blockFarm(req.blockId), true);
    return service.create(req);
  }

  @GetMapping
  public Object list(@RequestParam(required = false) Long blockId) {
    if (blockId != null) access.require(access.blockFarm(blockId), false);
    return blockId == null ? repo.findByBlock_Field_Farm_IdInOrderByIdAsc(access.farmIds()) : repo.findByBlock_Id(blockId);
  }

  @GetMapping("/{id}")
  public Object get(@PathVariable Long id) {
    access.require(access.rowFarm(id), false);
    return repo.findById(id).orElseThrow();
  }

  @PutMapping("/{id}/geometry")
  @ApiResponse(responseCode = "200", description = "Contorno guardado. Las medidas y los registros no cambian.")
  @ApiResponse(responseCode = "400", description = "El contorno no es válido.")
  @ApiResponse(responseCode = "409", description = "El surco cambió o el contorno afecta otra ubicación.")
  public Shape reshape(@PathVariable Long id, @Valid @RequestBody UpdateLine request) {
    return reshapes.reshapeRow(id, request);
  }

  @GetMapping("/{id}/geometry-changes")
  public List<Change> listGeometryChanges(@PathVariable Long id) {
    return reshapes.listRowChanges(id);
  }

  @DeleteMapping("/{id}")
  @ApiResponse(responseCode = "200", description = "Surco eliminado.")
  @ApiResponse(responseCode = "409", description = "El surco tiene registros históricos.")
  public void delete(@PathVariable Long id) {
    service.delete(id);
  }
}
