package com.yourco.agro.catalog;

import com.yourco.agro.auth.FarmAccess;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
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
  private final CropCatalogChangeRepository changes;
  private final FarmAccess access;

  public CropCatalogService(CropCatalogRepository crops, CropVarietyRepository varieties,
                            CropCatalogChangeRepository changes, FarmAccess access) {
    this.crops = crops;
    this.varieties = varieties;
    this.changes = changes;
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
        Boolean.TRUE.equals(crop.getActive()), crop.getRevision(), byCrop.getOrDefault(crop.getId(), List.of())))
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
    try {
      crops.saveAndFlush(crop);
    } catch (DataIntegrityViolationException exception) {
      throw isUniqueViolation(exception) ? conflict("Ya existe un cultivo con ese código en la finca") : exception;
    }
    return findListed(crop);
  }

  @Transactional
  public Crop update(long cropId, UpdateEntry request) {
    access.requireAgronomic(requireFarmId(cropId));
    var crop = crops.lockById(cropId).orElseThrow(this::cropNotFound);
    String name = request.name().trim();
    // Repeating a saved change returns it without another entry in the history.
    if (!crop.getName().equals(name) || !crop.getActive().equals(request.active())) {
      requireCurrent(crop.getRevision(), request.revision());
      changes.save(new CropCatalogChange(cropId, null, crop.getName(), name, crop.getActive(), request.active(), access.userId()));
      crop.setName(name);
      crop.setActive(request.active());
      crop.setRevision(crop.getRevision() + 1);
      crops.saveAndFlush(crop);
    }
    return findListed(crop);
  }

  @Transactional
  public Variety updateVariety(long cropId, long varietyId, UpdateEntry request) {
    access.requireAgronomic(requireFarmId(cropId));
    var variety = varieties.lockById(varietyId).filter(found -> found.getCropId().equals(cropId))
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Variedad no encontrada"));
    String name = request.name().trim();
    if (!variety.getName().equals(name) || !variety.getActive().equals(request.active())) {
      requireCurrent(variety.getRevision(), request.revision());
      changes.save(new CropCatalogChange(cropId, varietyId, variety.getName(), name, variety.getActive(), request.active(), access.userId()));
      variety.setName(name);
      variety.setActive(request.active());
      variety.setRevision(variety.getRevision() + 1);
      varieties.saveAndFlush(variety);
    }
    return toVariety(variety);
  }

  public List<Change> listChanges(long cropId) {
    access.require(requireFarmId(cropId), false);
    return changes.findChanges(cropId);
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
    try {
      return toVariety(varieties.saveAndFlush(variety));
    } catch (DataIntegrityViolationException exception) {
      throw isUniqueViolation(exception) ? conflict("Ya existe una variedad con ese código en el cultivo") : exception;
    }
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

  /** An open cycle keeps receiving material after its crop or variety is deactivated. */
  public Selection resolveForOpenCycle(long farmId, Long cropId, Long varietyId) {
    access.require(farmId, false);
    if (cropId == null) return resolve(farmId, null, varietyId);
    var crop = crops.findByIdAndFarmId(cropId, farmId).orElseThrow(() -> bad("El cultivo no pertenece a la finca"));
    if (varietyId == null) return new Selection(crop.getId(), null, crop.getName(), null);
    var variety = varieties.findByIdAndCropId(varietyId, cropId).orElseThrow(() -> bad("La variedad no pertenece al cultivo"));
    return new Selection(crop.getId(), variety.getId(), crop.getName(), variety.getName());
  }

  private Crop findListed(CropCatalog crop) {
    return list(crop.getFarmId()).stream().filter(listed -> listed.id().equals(crop.getId())).findFirst().orElseThrow();
  }

  private long requireFarmId(long cropId) {
    return crops.findFarmId(cropId).orElseThrow(this::cropNotFound);
  }

  private void requireCurrent(long savedRevision, long requestedRevision) {
    if (savedRevision != requestedRevision) {
      throw conflict("El registro cambió. Actualiza la página antes de guardarlo de nuevo.");
    }
  }

  private static boolean isUniqueViolation(DataIntegrityViolationException exception) {
    return exception.getCause() instanceof ConstraintViolationException constraint && "23505".equals(constraint.getSQLState());
  }

  private ResponseStatusException cropNotFound() {
    return new ResponseStatusException(HttpStatus.NOT_FOUND, "Cultivo no encontrado");
  }

  private CropCatalog requireActiveCrop(long id) {
    var crop = crops.findById(id).orElseThrow(this::cropNotFound);
    access.requireAgronomic(crop.getFarmId());
    if (!Boolean.TRUE.equals(crop.getActive())) throw bad("El cultivo está inactivo");
    return crop;
  }

  private Variety toVariety(CropVariety variety) {
    return new Variety(variety.getId(), variety.getCropId(), variety.getCode(), variety.getName(),
      Boolean.TRUE.equals(variety.getActive()), variety.getRevision());
  }

  private String normalize(String value) { return value.trim().toLowerCase(Locale.ROOT); }
  private ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
  private ResponseStatusException conflict(String message) { return new ResponseStatusException(HttpStatus.CONFLICT, message); }
}
