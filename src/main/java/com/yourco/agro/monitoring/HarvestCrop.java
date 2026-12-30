package com.yourco.agro.monitoring;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

enum HarvestCrop {
  BANANA("Banano", List.of("banano", "banana")),
  PLANTAIN("Plátano", List.of("plátano", "platano", "plantain"));

  final String label;
  final List<String> names;

  HarvestCrop(String label, List<String> names) {
    this.label = label;
    this.names = names;
  }

  static Optional<HarvestCrop> find(String value) {
    String normalized = value.trim().toLowerCase(Locale.ROOT);
    return Arrays.stream(values()).filter(crop -> crop.names.contains(normalized)).findFirst();
  }

  static HarvestCrop require(String value) {
    return find(value).orElseThrow(() -> ProductionRecordRules.bad("El cultivo debe ser banano o plátano"));
  }
}
