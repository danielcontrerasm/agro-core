package com.yourco.agro.analytics;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.analytics.BlockSheetDtos.BlockSheet;
import com.yourco.agro.analytics.BlockSheetDtos.SectorMoisture;
import com.yourco.agro.analytics.BlockSheetDtos.SoilSample;
import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.fertilization.FertilizationService;
import com.yourco.agro.inspections.InspectionService;
import com.yourco.agro.irrigation.IrrigationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class BlockSheetService {
  private final ReportAccess access;
  private final BlockSheetRepository records;
  private final InspectionService inspections;
  private final IrrigationService irrigation;
  private final FertilizationService fertilization;
  private final ObjectMapper json;

  public BlockSheetService(ReportAccess access, BlockSheetRepository records, InspectionService inspections,
                           IrrigationService irrigation, FertilizationService fertilization, ObjectMapper json) {
    this.access = access;
    this.records = records;
    this.inspections = inspections;
    this.irrigation = irrigation;
    this.fertilization = fertilization;
    this.json = json;
  }

  /** Health, moisture and soil come from the same rules as the map, so both views agree. */
  @Transactional(readOnly = true)
  public BlockSheet sheet(Long farmId, Long blockId) {
    access.require(farmId, null, blockId);
    var block = List.of(blockId);
    var healthStatus = inspections.healthStatuses(block, FarmBusinessDate.today()).get(blockId);
    var sectors = irrigation.sectorsByBlock(block).getOrDefault(blockId, List.of()).stream()
      .map(sector -> json.convertValue(sector, SectorMoisture.class)).toList();
    var soilAnalysis = json.convertValue(fertilization.latestSoils(block).get(blockId), SoilSample.class);
    return new BlockSheet(farmId, records.findProfile(blockId), healthStatus, sectors, records.findCycles(blockId), soilAnalysis);
  }
}
