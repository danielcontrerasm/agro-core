package com.yourco.agro.catalog;

import com.yourco.agro.catalog.CropNames.Rename;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CropNamesTest {
  private static final long BANANA = 1;
  private static final long CACAO = 2;

  @Test
  void isSameCropComparesEveryNameOfACropWithoutMixingCrops() {
    var names = new CropNames(List.of(new Rename(CACAO, null, "Cacao fino", "Cacao", "Cacao fino"),
      new Rename(BANANA, null, "Premium", "Exportación", "Premium"), new Rename(BANANA, null, "Premium", "Banano", "Exportación")));

    assertThat(names.isSameCrop("Banano", " premium ")).isTrue();
    assertThat(names.isSameCrop("Premium", "Banano")).isTrue();
    assertThat(names.isSameCrop("Banano", "Cacao fino")).isFalse();
    assertThat(names.isSameCrop("Banano", null)).isFalse();
    assertThat(names.findOtherCropNames("Banano")).containsExactly("premium", "exportación");
  }

  @Test
  void isSameVarietyOnlyAppliesTheRenamesOfItsCrop() {
    var names = new CropNames(List.of(new Rename(BANANA, null, "Premium", "Banano", "Premium"),
      new Rename(BANANA, 7L, "Premium", "Común", "Gran Enano")));

    assertThat(names.isSameVariety("Banano", "Común", "Gran Enano")).isTrue();
    assertThat(names.isSameVariety("Cacao", "Común", "Gran Enano")).isFalse();
    assertThat(names.isSameVariety("Banano", "Común", null)).isFalse();
  }

  @Test
  void withoutRenamesOnlyTheSameNameMatches() {
    var names = new CropNames(List.of());

    assertThat(names.isSameCrop("Banano", "BANANO")).isTrue();
    assertThat(names.isSameCrop("Banano", "Plátano")).isFalse();
  }
}
