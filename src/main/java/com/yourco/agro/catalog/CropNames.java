package com.yourco.agro.catalog;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The names that renamed crops and varieties of a farm have had. Records copy the name of their time, so the
 * ones saved before and after a rename are compared with these names.
 */
public final class CropNames {
  /** varietyId is null when the rename belongs to the crop. cropName is its current name. */
  public record Rename(Long cropId, Long varietyId, String cropName, String previousName, String name) {
    private Stream<String> names() {
      return Stream.of(previousName, name).map(CropNames::normalize);
    }
  }

  private final List<Rename> cropRenames;
  private final List<Rename> varietyRenames;

  /** Expects the newest rename first. */
  public CropNames(Collection<Rename> renames) {
    cropRenames = renames.stream().filter(rename -> rename.varietyId() == null).toList();
    varietyRenames = renames.stream().filter(rename -> rename.varietyId() != null).toList();
  }

  public boolean isSameCrop(String name, String otherName) {
    if (name == null || otherName == null) return false;
    return name.equalsIgnoreCase(otherName) || findOtherCropNames(name).contains(normalize(otherName));
  }

  public boolean isSameVariety(String crop, String name, String otherName) {
    if (name == null || otherName == null) return false;
    if (name.equalsIgnoreCase(otherName)) return true;
    return varietyRenames.stream()
      .filter(rename -> isSameCrop(crop, rename.cropName()) && rename.names().anyMatch(normalize(name)::equals))
      .anyMatch(rename -> varietyRenames.stream().filter(other -> other.varietyId().equals(rename.varietyId()))
        .flatMap(Rename::names).anyMatch(normalize(otherName)::equals));
  }

  /** Other names of the crops that have had this one, the newest first, in lower case. */
  public Set<String> findOtherCropNames(String name) {
    String requested = normalize(name);
    var names = new LinkedHashSet<String>();
    for (var rename : cropRenames) {
      if (rename.names().anyMatch(requested::equals)) {
        cropRenames.stream().filter(other -> other.cropId().equals(rename.cropId()))
          .flatMap(other -> Stream.of(other.name(), other.previousName())).map(CropNames::normalize).forEach(names::add);
      }
    }
    names.remove(requested);
    return names;
  }

  /** Every name of the renamed crops, in lower case. */
  public Set<String> findRenamedCropNames() {
    var names = new LinkedHashSet<String>();
    cropRenames.forEach(rename -> rename.names().forEach(names::add));
    return names;
  }

  private static String normalize(String name) {
    return name.trim().toLowerCase(Locale.ROOT);
  }
}
