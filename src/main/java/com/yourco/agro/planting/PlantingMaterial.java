package com.yourco.agro.planting;

import com.yourco.agro.catalog.CropCatalogDtos.Selection;
import com.yourco.agro.planting.PlantingDtos.MaterialLotRequest;

record PlantingMaterial(Long cropId, Long varietyId, String crop, String variety) {
  static PlantingMaterial fromReceipt(MaterialLotRequest request, Selection selection) {
    if (selection == null) {
      return new PlantingMaterial(null, null, request.crop().trim(), request.variety().trim());
    }
    String variety = selection.varietyId() == null ? request.variety().trim() : selection.variety();
    return new PlantingMaterial(selection.cropId(), selection.varietyId(), selection.crop(), variety);
  }

  static boolean canUseLot(PlantingMaterialLot lot, long farmId, CropCycle cycle) {
    return Lot.from(lot).canUseFor(farmId, Cycle.from(cycle));
  }

  record Cycle(long id, String status, PlantingMaterial required) {
    static Cycle from(CropCycle cycle) {
      return new Cycle(cycle.getId(), cycle.getStatus(), PlantingMaterial.requiredBy(cycle));
    }
  }

  record Lot(long farmId, Long cycleId, String status, PlantingMaterial material) {
    static Lot from(PlantingMaterialLot lot) {
      return new Lot(lot.getFarmId(), lot.getCycleId(), lot.getStatus(), new PlantingMaterial(lot.getCropCatalogId(),
        lot.getVarietyId(), lot.getCrop(), lot.getVariety()));
    }

    boolean canUseFor(long cycleFarmId, Cycle cycle) {
      return farmId == cycleFarmId && "ACCEPTED".equals(status)
        && (cycleId == null || cycleId == cycle.id())
        && material.matchesCycle(cycle.required());
    }
  }

  private static PlantingMaterial requiredBy(CropCycle cycle) {
    return new PlantingMaterial(cycle.getCropCatalogId(), cycle.getVarietyId(), cycle.getCrop(), cycle.getVariety());
  }

  boolean hasKnownVariety() {
    return varietyId != null || (variety != null && !variety.isBlank()
      && !"Variedad por definir".equalsIgnoreCase(variety.trim()));
  }

  boolean matchesCycle(CropCycle cycle) {
    return matchesCycle(requiredBy(cycle));
  }

  private boolean matchesCycle(PlantingMaterial required) {
    if (!hasKnownVariety() || !matches(cropId, crop, required.cropId(), required.crop())) {
      return false;
    }
    return !required.hasKnownVariety() || matches(varietyId, variety, required.varietyId(), required.variety());
  }

  private static boolean matches(Long lotId, String lotName, Long cycleId, String cycleName) {
    if (lotId != null && cycleId != null) {
      return lotId.equals(cycleId);
    }
    return lotName != null && cycleName != null && lotName.trim().equalsIgnoreCase(cycleName.trim());
  }
}
