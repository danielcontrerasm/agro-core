package com.yourco.agro.catalog;

import com.yourco.agro.auth.FarmAccess;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

import static com.yourco.agro.catalog.CropCatalogDtos.*;

@Service
public class CropCatalogService {
  private final CropCatalogRepository crops;
  private final CropVarietyRepository varieties;
  private final FarmAccess access;

  public CropCatalogService(CropCatalogRepository crops, CropVarietyRepository varieties, FarmAccess access) {
    this.crops = crops;
    this.varieties = varieties;
    this.access = access;
  }

  public List<Crop> list(long farmId) {
    access.require(farmId, false);
    var byCrop = new HashMap<Long, List<Variety>>();
    for (var variety : varieties.findFarmVarieties(farmId)) {
      byCrop.computeIfAbsent(variety.getCropId(), ignored -> new ArrayList<>()).add(toVariety(variety));
    }
    return crops.findByFarmIdOrderByNameAscIdAsc(farmId).stream()
      .map(crop -> new Crop(crop.getId(), crop.getFarmId(), crop.getCode(), crop.getName(),
        Boolean.TRUE.equals(crop.getActive()), byCrop.getOrDefault(crop.getId(), List.of())))
      .toList();
  }

  @Transactional
  public Crop create(CreateCrop request) {
    access.requireAgronomic(request.farmId());
    String code = normalize(request.code());
    if (crops.existsByFarmIdAndCode(request.farmId(), code)) {
      throw conflict("Ya existe un cultivo con ese código en la finca");
    }
    var crop = new CropCatalog();
    crop.setFarmId(request.farmId());
    crop.setCode(code);
    crop.setName(request.name().trim());
    crop.setCreatedBy(access.userId());
    long id = crops.saveAndFlush(crop).getId();
    return list(request.farmId()).stream().filter(listed -> listed.id().equals(id)).findFirst().orElseThrow();
  }

  @Transactional
  public Variety createVariety(long cropId, CreateVariety request) {
    var crop = requireActiveCrop(cropId);
    String code = normalize(request.code());
    if (varieties.existsByCropIdAndCode(crop.getId(), code)) {
      throw conflict("Ya existe una variedad con ese código en el cultivo");
    }
    var variety = new CropVariety();
    variety.setCropId(crop.getId());
    variety.setCode(code);
    variety.setName(request.name().trim());
    variety.setCreatedBy(access.userId());
    return toVariety(varieties.saveAndFlush(variety));
  }

  public Selection resolve(long farmId, Long cropId, Long varietyId) {
    access.require(farmId, false);
    if (cropId == null) {
      if (varietyId != null) throw bad("Selecciona el cultivo antes de la variedad");
      return null;
    }
    var selectedCrop = crops.findByIdAndFarmIdAndActiveTrue(cropId, farmId)
      .orElseThrow(() -> bad("El cultivo no pertenece a la finca o está inactivo"));
    if (varietyId == null) return new Selection(selectedCrop.getId(), null, selectedCrop.getName(), null);
    var selectedVariety = varieties.findByIdAndCropIdAndActiveTrue(varietyId, cropId)
      .orElseThrow(() -> bad("La variedad no pertenece al cultivo o está inactiva"));
    return new Selection(selectedCrop.getId(), selectedVariety.getId(), selectedCrop.getName(), selectedVariety.getName());
  }

  private CropCatalog requireActiveCrop(long id) {
    var crop = crops.findById(id)
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cultivo no encontrado"));
    access.requireAgronomic(crop.getFarmId());
    if (!Boolean.TRUE.equals(crop.getActive())) throw bad("El cultivo está inactivo");
    return crop;
  }

  private Variety toVariety(CropVariety variety) {
    return new Variety(variety.getId(), variety.getCropId(), variety.getCode(), variety.getName(),
      Boolean.TRUE.equals(variety.getActive()));
  }

  private String normalize(String value) { return value.trim().toLowerCase(Locale.ROOT); }
  private ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
  private ResponseStatusException conflict(String message) { return new ResponseStatusException(HttpStatus.CONFLICT, message); }
}
