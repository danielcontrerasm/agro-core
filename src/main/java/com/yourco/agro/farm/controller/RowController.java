package com.yourco.agro.farm.controller;

import com.yourco.agro.farm.dto.RowDtos;
import com.yourco.agro.farm.repo.RowRepository;
import com.yourco.agro.farm.service.RowService;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import com.yourco.agro.auth.FarmAccess;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/rows")
public class RowController {
  private final RowRepository repo;
  private final RowService service;
  private final FarmAccess access;

  public RowController(RowRepository repo, RowService service, FarmAccess access) {
    this.repo = repo;
    this.service = service;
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

  @DeleteMapping("/{id}")
  @ApiResponse(responseCode = "200", description = "Surco eliminado.")
  @ApiResponse(responseCode = "409", description = "El surco tiene registros históricos.")
  public void delete(@PathVariable Long id) {
    service.delete(id);
  }
}
