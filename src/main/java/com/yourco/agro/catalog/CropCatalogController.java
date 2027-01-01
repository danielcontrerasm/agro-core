package com.yourco.agro.catalog;

import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static com.yourco.agro.catalog.CropCatalogDtos.*;

@RestController
@RequestMapping("/api/v1/catalog")
public class CropCatalogController {
  private final CropCatalogService service;

  public CropCatalogController(CropCatalogService service) { this.service = service; }

  @GetMapping("/crops")
  public List<Crop> list(@RequestParam long farmId) { return service.list(farmId); }

  @PostMapping("/crops")
  @ResponseStatus(HttpStatus.CREATED)
  public Crop create(@Valid @RequestBody CreateCrop request) { return service.create(request); }

  @PostMapping("/crops/{cropId}/varieties")
  @ResponseStatus(HttpStatus.CREATED)
  public Variety variety(@PathVariable long cropId, @Valid @RequestBody CreateVariety request) {
    return service.createVariety(cropId, request);
  }

  @PutMapping("/crops/{cropId}")
  @ApiResponse(responseCode = "200", description = "Cultivo actualizado.")
  @ApiResponse(responseCode = "409", description = "El cultivo cambió después de la revisión enviada.")
  public Crop update(@PathVariable long cropId, @Valid @RequestBody UpdateEntry request) { return service.update(cropId, request); }

  @PutMapping("/crops/{cropId}/varieties/{varietyId}")
  @ApiResponse(responseCode = "200", description = "Variedad actualizada.")
  @ApiResponse(responseCode = "409", description = "La variedad cambió después de la revisión enviada.")
  public Variety updateVariety(@PathVariable long cropId, @PathVariable long varietyId, @Valid @RequestBody UpdateEntry request) {
    return service.updateVariety(cropId, varietyId, request);
  }

  @GetMapping("/crops/{cropId}/changes")
  public List<Change> changes(@PathVariable long cropId) { return service.listChanges(cropId); }

  @ExceptionHandler(ResponseStatusException.class)
  public ProblemDetail requestError(ResponseStatusException exception) { return exception.getBody(); }
}
