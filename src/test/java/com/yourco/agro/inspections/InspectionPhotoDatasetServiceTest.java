package com.yourco.agro.inspections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class InspectionPhotoDatasetServiceTest {
  private static final LocalDate VISIT_DAY = LocalDate.of(2026, 6, 15);

  private static InspectionPhotoDatasetRepository.CycleView cycle(Long rowId, String crop, String variety,
                                                                  LocalDate plantedOn, LocalDate closedOn) {
    return new InspectionPhotoDatasetRepository.CycleView(1L, rowId, crop, variety, plantedOn, closedOn);
  }

  @Test
  void cycleAtVisitPrefersTheRowCycleOverTheBlockCycle() {
    var block = cycle(null, "banana", "Williams", VISIT_DAY.minusYears(1), null);
    var row = cycle(7L, "plantain", "Harton", VISIT_DAY.minusMonths(2), null);

    assertEquals(row, InspectionPhotoDatasetService.cycleAtVisit(7L, VISIT_DAY, List.of(block, row)));
    assertEquals(block, InspectionPhotoDatasetService.cycleAtVisit(8L, VISIT_DAY, List.of(block, row)));
  }

  @Test
  void cycleAtVisitCountsPlantingAndClosingDaysAndIgnoresOtherPeriods() {
    var closedThatDay = cycle(null, "banana", "Williams", VISIT_DAY.minusYears(1), VISIT_DAY);
    var plantedNextDay = cycle(null, "plantain", "Harton", VISIT_DAY.plusDays(1), null);
    var plantedThatDay = cycle(null, "plantain", "Dominico", VISIT_DAY, null);

    assertEquals(closedThatDay, InspectionPhotoDatasetService.cycleAtVisit(null, VISIT_DAY, List.of(closedThatDay, plantedNextDay)));
    assertEquals(plantedThatDay, InspectionPhotoDatasetService.cycleAtVisit(null, VISIT_DAY, List.of(closedThatDay, plantedThatDay)));
    assertNull(InspectionPhotoDatasetService.cycleAtVisit(null, VISIT_DAY, List.of(plantedNextDay)));
  }

  @Test
  void cycleAtVisitWithoutRowUsesRowCyclesOnlyWhenTheyAgree() {
    var first = cycle(7L, "plantain", "Harton", VISIT_DAY.minusMonths(3), null);
    var same = cycle(8L, "plantain", "Harton", VISIT_DAY.minusMonths(2), null);
    var other = cycle(9L, "banana", "Williams", VISIT_DAY.minusMonths(1), null);

    assertEquals(same, InspectionPhotoDatasetService.cycleAtVisit(null, VISIT_DAY, List.of(first, same)));
    assertNull(InspectionPhotoDatasetService.cycleAtVisit(null, VISIT_DAY, List.of(first, same, other)));
  }

  @Test
  void cursorRoundTripsAndRejectsMalformedValues() {
    var cursor = new InspectionPhotoDatasetService.Cursor(Instant.parse("2026-06-15T10:15:30.123456Z"), "photo-1");

    assertEquals(cursor, InspectionPhotoDatasetService.Cursor.decode(cursor.encode()));
    for (var malformed : List.of("%%%", "c2luLXNlcGFyYWRvcg", "bm8tZXMtdW5hLWZlY2hhfHBob3Rv")) {
      assertThrows(ResponseStatusException.class,
        () -> InspectionPhotoDatasetService.Cursor.decode(malformed));
    }
  }
}
