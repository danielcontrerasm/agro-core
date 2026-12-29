package com.yourco.agro.planting;

import com.yourco.agro.catalog.CropCatalogDtos.Selection;
import com.yourco.agro.persistence.JpaSql;
import com.yourco.agro.planting.PlantingDtos.MaterialLotRequest;

import java.util.Map;

record PlantingMaterial(Long cropId, Long varietyId, String crop, String variety) {
  static PlantingMaterial fromReceipt(MaterialLotRequest request, Selection selection) {
    if (selection == null) {
      return new PlantingMaterial(null, null, request.crop().trim(), request.variety().trim());
    }
    String variety = selection.varietyId() == null ? request.variety().trim() : selection.variety();
    return new PlantingMaterial(selection.cropId(), selection.varietyId(), selection.crop(), variety);
  }

  static boolean canUseLot(Map<String, Object> lot, long farmId, Map<String, Object> cycle) {
    return Lot.fromRow(new JpaSql.Row(lot)).canUseFor(farmId, Cycle.fromRow(new JpaSql.Row(cycle)));
  }

  record Cycle(long id, String status, PlantingMaterial required) {
    static Cycle fromRow(JpaSql.Row row) {
      return new Cycle(row.longValue("id"), row.text("status"), PlantingMaterial.fromRow(row));
    }
  }

  record Lot(long farmId, Long cycleId, String status, PlantingMaterial material) {
    static Lot fromRow(JpaSql.Row row) {
      return new Lot(row.longValue("farm_id"), row.value("cycle_id", Long.class), row.text("status"),
        PlantingMaterial.fromRow(row));
    }

    boolean canUseFor(long cycleFarmId, Cycle cycle) {
      return farmId == cycleFarmId && "ACCEPTED".equals(status)
        && (cycleId == null || cycleId == cycle.id())
        && material.matchesCycle(cycle.required());
    }
  }

  private static PlantingMaterial fromRow(JpaSql.Row row) {
    return new PlantingMaterial(row.value("crop_catalog_id", Long.class), row.value("variety_id", Long.class),
      row.text("crop"), row.text("variety"));
  }

  boolean hasKnownVariety() {
    return varietyId != null || (variety != null && !variety.isBlank()
      && !"Variedad por definir".equalsIgnoreCase(variety.trim()));
  }

  boolean matchesCycle(Map<String, Object> cycle) {
    return matchesCycle(fromRow(new JpaSql.Row(cycle)));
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
