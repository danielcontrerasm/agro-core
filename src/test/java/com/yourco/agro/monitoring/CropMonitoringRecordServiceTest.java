package com.yourco.agro.monitoring;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.farm.entity.Farm;
import com.yourco.agro.farm.entity.Field;
import com.yourco.agro.farm.repo.BlockRepository;
import com.yourco.agro.farm.repo.FieldRepository;
import com.yourco.agro.farm.repo.RowRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CropMonitoringRecordServiceTest {
  private static final LocalDate SUNDAY = LocalDate.of(2026, 1, 4);

  private final CropMonitoringRecordRepository records = mock(CropMonitoringRecordRepository.class);
  private final FieldRepository fields = mock(FieldRepository.class);
  private final CropMonitoringRecordService service = new CropMonitoringRecordService(records, fields,
    mock(BlockRepository.class), mock(RowRepository.class), mock(FarmAccess.class), mock(MonitoringCycleRepository.class),
    mock(HarvestCorrectionRepository.class));

  @BeforeEach
  void createField() {
    var field = mock(Field.class);
    when(field.getFarm()).thenReturn(mock(Farm.class));
    when(fields.findById(1L)).thenReturn(Optional.of(field));
    when(records.save(any())).thenAnswer(call -> call.getArgument(0));
  }

  @Test
  void createWithoutHarvestDateUsesTheColombianDayOfTheRecord() {
    // 20:00 on Sunday in Colombia is already Monday in UTC.
    var harvest = harvestRecordedAt("2026-01-05T01:00:00Z");

    assertThat(service.create(harvest).getActualHarvestDate()).isEqualTo(SUNDAY);
  }

  @Test
  void createAcceptsTheCurrentColombianDayAndRejectsTheNextOne() {
    var harvest = harvestRecordedAt("2026-01-05T01:00:00Z");
    try (var calendar = mockStatic(FarmBusinessDate.class, CALLS_REAL_METHODS)) {
      calendar.when(FarmBusinessDate::today).thenReturn(SUNDAY);

      harvest.actualHarvestDate = SUNDAY.plusDays(1);
      assertThatThrownBy(() -> service.create(harvest))
        .isInstanceOf(ResponseStatusException.class).hasMessageContaining("no puede estar en el futuro");
      verify(records, never()).save(any());

      harvest.actualHarvestDate = SUNDAY;
      assertThat(service.create(harvest).getActualHarvestDate()).isEqualTo(SUNDAY);
    }
  }

  @Test
  void createWithoutHarvestDateRejectsARecordOnAFutureColombianDay() {
    try (var calendar = mockStatic(FarmBusinessDate.class, CALLS_REAL_METHODS)) {
      calendar.when(FarmBusinessDate::today).thenReturn(SUNDAY);

      // Midnight on Monday in Colombia, the first instant after the current day.
      assertThatThrownBy(() -> service.create(harvestRecordedAt("2026-01-05T05:00:00Z")))
        .isInstanceOf(ResponseStatusException.class).hasMessageContaining("no puede estar en el futuro");
      verify(records, never()).save(any());

      assertThat(service.create(harvestRecordedAt("2026-01-05T04:59:59Z")).getActualHarvestDate()).isEqualTo(SUNDAY);
    }
  }

  private static CropMonitoringRecordDtos.CreateRequest harvestRecordedAt(String instant) {
    var request = new CropMonitoringRecordDtos.CreateRequest();
    request.recordType = MonitoringRecordType.HARVEST;
    request.recordedAt = Instant.parse(instant);
    request.fieldId = 1L;
    request.harvestedQuantity = 100.0;
    request.yieldUnit = "kg";
    request.qualityGrade = "A";
    return request;
  }
}
