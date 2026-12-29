package com.yourco.agro.planting;

import com.yourco.agro.catalog.CropCatalogDtos.Selection;
import com.yourco.agro.planting.PlantingDtos.MaterialLotRequest;
import com.yourco.agro.planting.PlantingDtos.MaterialType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PlantingMaterialTest {
  private static final long FARM_ID = 800L;
  private static final long CYCLE_ID = 900L;
  private static final PlantingMaterial HARTON = new PlantingMaterial(400L, 500L, "Plátano", "Hartón");

  @Test
  void fromReceiptUsesTheActualVarietyWhenOnlyTheCropHasACatalogId() {
    var crop = new Selection(400L, null, "Plátano", null);
    var request = new MaterialLotRequest(FARM_ID, CYCLE_ID, 400L, null, MaterialType.COLINO,
      "Plátano", "  Hartón  ", "Vivero", "Recepción", null, BigDecimal.TEN, "Conforme");

    var material = PlantingMaterial.fromReceipt(request, crop);

    assertThat(material).isEqualTo(new PlantingMaterial(400L, null, "Plátano", "Hartón"));
  }

  @Test
  void canUseLotPrefersCatalogIdsOverMatchingOrOutdatedLabels() {
    var lot = Map.<String, Object>of("farm_id", 800L, "cycle_id", 900L, "status", "ACCEPTED",
      "crop_catalog_id", 400L, "variety_id", 500L, "crop", "Plátano", "variety", "Hartón");
    var cycle = Map.<String, Object>of("id", 900L, "crop_catalog_id", 400L, "variety_id", 500L,
      "crop", "Etiqueta antigua", "variety", "Nombre anterior");

    assertThat(PlantingMaterial.canUseLot(lot, FARM_ID, cycle)).isTrue();
    assertThat(HARTON.matchesCycle(Map.of("crop_catalog_id", 401L, "crop", "Plátano"))).isFalse();
    assertThat(HARTON.matchesCycle(Map.of("crop_catalog_id", 400L, "variety_id", 501L, "variety", "Hartón"))).isFalse();
  }

  @Test
  void matchesCycleComparesTrimmedNamesWhenAnIdIsMissingOnEitherSide() {
    var legacy = new PlantingMaterial(null, null, " PLÁTANO ", " hartón ");

    assertThat(legacy.matchesCycle(Map.of("crop_catalog_id", 400L, "variety_id", 500L,
      "crop", "Plátano", "variety", "Hartón"))).isTrue();
    assertThat(HARTON.matchesCycle(Map.of("crop", " plátano ", "variety", " HARTÓN "))).isTrue();
    assertThat(HARTON.matchesCycle(Map.of("crop", "Plátano", "variety", "Dominico"))).isFalse();
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "Variedad por definir", " VARIEDAD POR DEFINIR "})
  void canUseForAllowsAnUnspecifiedVarietyOnlyOnTheCycle(String unspecifiedVariety) {
    var unspecified = new PlantingMaterial(400L, null, "Plátano", unspecifiedVariety);
    var cycle = new PlantingMaterial.Cycle(CYCLE_ID, "ACTIVE", unspecified);
    var otherCrop = new PlantingMaterial(401L, null, "Banano", "Cavendish");

    assertThat(new PlantingMaterial.Lot(FARM_ID, null, "ACCEPTED", HARTON).canUseFor(FARM_ID, cycle)).isTrue();
    assertThat(new PlantingMaterial.Lot(FARM_ID, null, "ACCEPTED", unspecified).canUseFor(FARM_ID, cycle)).isFalse();
    assertThat(new PlantingMaterial.Lot(FARM_ID, null, "ACCEPTED", otherCrop).canUseFor(FARM_ID, cycle)).isFalse();
  }

  @Test
  void canUseForRejectsLotsFromAnotherFarmOrCycleAndUnacceptedLots() {
    var cycle = new PlantingMaterial.Cycle(CYCLE_ID, "ACTIVE", HARTON);
    var otherFarm = new PlantingMaterial.Lot(FARM_ID + 1, null, "ACCEPTED", HARTON);
    var otherCycle = new PlantingMaterial.Lot(FARM_ID, CYCLE_ID + 1, "ACCEPTED", HARTON);
    var pending = new PlantingMaterial.Lot(FARM_ID, CYCLE_ID, "RECEIVED", HARTON);
    var rejected = new PlantingMaterial.Lot(FARM_ID, CYCLE_ID, "REJECTED", HARTON);

    assertThat(otherFarm.canUseFor(FARM_ID, cycle)).isFalse();
    assertThat(otherCycle.canUseFor(FARM_ID, cycle)).isFalse();
    assertThat(pending.canUseFor(FARM_ID, cycle)).isFalse();
    assertThat(rejected.canUseFor(FARM_ID, cycle)).isFalse();
  }
}
