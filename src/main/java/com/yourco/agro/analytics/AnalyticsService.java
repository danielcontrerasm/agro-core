package com.yourco.agro.analytics;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.inspections.InspectionService;
import com.yourco.agro.fertilization.FertilizationService;
import com.yourco.agro.irrigation.IrrigationService;
import com.yourco.agro.irrigation.IrrigationMoistureReadingRepository;
import com.yourco.agro.farm.repo.BlockRepository;
import com.yourco.agro.monitoring.CropMonitoringRecordRepository;
import com.yourco.agro.telemetry.SensorDeviceRepository;
import com.yourco.agro.telemetry.SensorReading;
import com.yourco.agro.telemetry.SensorReadingRepository;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.*;

@Service
public class AnalyticsService {
    private final BlockRepository blocks;
    private final SensorDeviceRepository devices;
    private final SensorReadingRepository readings;
    private final CropMonitoringRecordRepository monitoring;
    private final FarmAccess access;
    private final FarmDashboardRepository farmTotals;
    private final WaterUsageRepository waterRecords;
    private final InspectionService inspections;
    private final FertilizationService fertilization;
    private final FertilizerUsageRepository fertilizerUsage;
    private final IrrigationService irrigation;
    private final IrrigationMoistureReadingRepository irrigationMoistureReadings;
    private final ObjectMapper json;

    public AnalyticsService(BlockRepository blocks, SensorDeviceRepository devices, SensorReadingRepository readings, CropMonitoringRecordRepository monitoring,
                            FarmAccess access, FarmDashboardRepository farmTotals, WaterUsageRepository waterRecords,
                            InspectionService inspections, FertilizationService fertilization,
                            FertilizerUsageRepository fertilizerUsage, IrrigationService irrigation,
                            IrrigationMoistureReadingRepository irrigationMoistureReadings, ObjectMapper json) {
        this.blocks = blocks;
        this.devices = devices;
        this.readings = readings;
        this.access = access;
        this.farmTotals = farmTotals;
        this.waterRecords = waterRecords;
        this.monitoring = monitoring;
        this.inspections = inspections;
        this.fertilization = fertilization;
        this.fertilizerUsage = fertilizerUsage;
        this.irrigation = irrigation;
        this.irrigationMoistureReadings = irrigationMoistureReadings;
        this.json = json;
    }

    public Map<String, Object> map(Long farmId, String layer) {
        if (farmId != null) access.require(farmId, false);
        var allowed = farmId == null ? access.farmIds() : List.of(farmId);
        var features = new ArrayList<Map<String, Object>>();
        for (var block : blocks.findByField_Farm_IdInOrderByIdAsc(allowed)) {
            var latest = latestForBlock(block.getId(), block.getField().getFarm().getId());
            var values = new LinkedHashMap<String, Object>();
            values.put("blockId", block.getId());
            values.put("blockCode", block.getCode());
            values.put("crop", block.getCrop());
            values.put("layer", layer == null ? "conditions" : layer);
            var sectors = irrigation.forBlock(block.getId());
            values.put("irrigationSectors", sectors);
            Object moisture = null;
            if (sectors.size() == 1 && sectors.get(0).get("latest") instanceof Map<?, ?> measurement)
                moisture = measurement.get("value");
            values.put("soilMoisture", moisture);
            values.put("airHumidity", latest == null ? null : latest.getAirHumidity());
            values.put("airTemperature", latest == null ? null : latest.getAirTemperature());
            values.put("soilTemperature", latest == null ? null : latest.getSoilTemperature());
            var healthStatus = inspections.healthStatus(block.getId(), java.time.LocalDate.now(java.time.ZoneOffset.UTC));
            var harvest = monitoring.harvestTotals(block.getId());
            values.put("healthStatus", healthStatus);
            values.put("harvestedQuantity", harvest.getHarvestedQuantity());
            values.put("soilAnalysis", fertilization.latestSoil(block.getId()));
            values.put("growthStage", harvest.getGrowthStage());
            values.put("estimatedYield", harvest.getEstimatedYield());
            values.put("areaHa", block.getAreaHa());
            values.put("conditionStatus", sectors.size() == 1 ? sectors.get(0).get("condition") : sectors.isEmpty() ? "NO_DATA" : "MULTIPLE_SECTORS");
            values.put("pestRisk", "NO_DATA");
            var feature = new LinkedHashMap<String, Object>();
            feature.put("type", "Feature");
            feature.put("geometry", block.getGeom());
            feature.put("properties", values);
            features.add(feature);
        }
        return Map.of("type", "FeatureCollection", "features", features);
    }

    public Map<String, Object> dashboard(Long farmId) {
        access.require(farmId, false);
        var totals = farmTotals.findMonitoringTotals(farmId);
        var result = new LinkedHashMap<String, Object>();
        result.put("blocks", totals.blocks());
        // Replaced below by the metered irrigation volume; kept here so the response keeps its field order.
        result.put("water_volume", totals.waterVolume());
        result.put("harvested_quantity", totals.harvestedQuantity());
        result.put("health_observations", totals.healthObservations());
        result.put("fertilizer_quantity", fertilizerUsage.sumAppliedQuantity(farmId));
        result.put("openAlerts", farmTotals.countOpenAlerts(farmId));
        result.put("connectedDevices", farmTotals.countConnectedDevices(farmId));
        var water = farmTotals.findExecutedWater(farmId);
        result.put("water_volume", water.measuredVolumeM3());
        result.put("estimatedWaterVolumeM3", water.estimatedVolumeM3());
        result.put("waterUsageUnit", "m³ measured");
        result.put("fertilizerQuantityUnit", "configured unit");
        result.put("yieldUnit", "configured unit");
        return result;
    }

    public Map<String, Object> waterUsage(Long farmId, LocalDate from, LocalDate until) {
        access.require(farmId, false);
        LocalDate end = until == null ? LocalDate.now(ZoneOffset.UTC) : until;
        LocalDate start = from == null ? end.minusDays(29) : from;
        if (end.isBefore(start))
            throw new ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "El final del periodo debe ser posterior al inicio");
        if (start.plusDays(366).isBefore(end))
            throw new ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "El periodo no puede superar 366 días");

        var sectors = new LinkedHashMap<Long, Map<String, Object>>();
        for (var row : waterRecords.findSectors(farmId)) {
            long sectorId = row.sectorId();
            var details = decode(row.details());
            var value = new LinkedHashMap<String, Object>();
            value.put("sectorId", sectorId);
            value.put("sectorName", Objects.toString(details.get("name"), "Sector " + sectorId));
            value.put("blockId", row.blockId());
            value.put("blockCode", row.blockCode());
            value.put("areaHa", row.areaHa());
            value.put("moistureUnit", details.get("unit"));
            value.put("plannedVolumeM3", BigDecimal.ZERO);
            value.put("actualVolumeM3", BigDecimal.ZERO);
            value.put("measuredVolumeM3", BigDecimal.ZERO);
            value.put("estimatedVolumeM3", BigDecimal.ZERO);
            value.put("rainfallMm", BigDecimal.ZERO);
            value.put("requiredVolumeM3", BigDecimal.ZERO);
            value.put("balanceAppliedVolumeM3", BigDecimal.ZERO);
            value.put("deficitMm", BigDecimal.ZERO);
            value.put("plannedPlanCount", 0L);
            value.put("executedPlanCount", 0L);
            value.put("meteredExecutionCount", 0L);
            value.put("estimatedExecutionCount", 0L);
            value.put("moistureAverage", null);
            value.put("moistureReadingCount", 0L);
            sectors.put(sectorId, value);
        }

        for (var plan : waterRecords.findPlans(farmId)) {
            var value = sectors.get(plan.sectorId());
            if (value == null || !"SCHEDULED".equals(plan.status())) continue;
            var details = decode(plan.details());
            LocalDate scheduledOn = LocalDate.parse(Objects.toString(details.get("scheduledOn")));
            if (scheduledOn.isBefore(start) || scheduledOn.isAfter(end)) continue;
            add(value, "plannedVolumeM3", details.get("volumeM3"));
            increment(value, "plannedPlanCount");
        }

        var executedPlans = new HashMap<Long, Set<Long>>();
        for (var execution : waterRecords.findExecutions(farmId)) {
            var value = sectors.get(execution.sectorId());
            if (value == null) continue;
            LocalDate executedOn = execution.startedAt().atZone(ZoneOffset.UTC).toLocalDate();
            if (executedOn.isBefore(start) || executedOn.isAfter(end)) continue;
            add(value, "actualVolumeM3", execution.volumeM3());
            if ("METER".equals(execution.volumeMode())) {
                add(value, "measuredVolumeM3", execution.volumeM3());
                increment(value, "meteredExecutionCount");
            }
            if ("FLOW".equals(execution.volumeMode())) {
                add(value, "estimatedVolumeM3", execution.volumeM3());
                increment(value, "estimatedExecutionCount");
            }
            executedPlans.computeIfAbsent(execution.sectorId(), ignored -> new HashSet<>()).add(execution.planId());
        }
        executedPlans.forEach((sectorId, planIds) -> {
            var value = sectors.get(sectorId);
            if (value != null) value.put("executedPlanCount", (long) planIds.size());
        });

        for (var balance : waterRecords.findBalances(farmId, start, end)) {
            var value = sectors.get(balance.sectorId());
            if (value == null) continue;
            add(value, "rainfallMm", balance.rainfallMm());
            add(value, "requiredVolumeM3", balance.requiredVolumeM3());
            add(value, "balanceAppliedVolumeM3", balance.appliedVolumeM3());
            add(value, "deficitMm", balance.deficitMm());
        }

        var moistureSums = new HashMap<Long, BigDecimal>();
        var moistureCounts = new HashMap<Long, Long>();
        var periodStart = start.atStartOfDay(ZoneOffset.UTC).toInstant();
        var periodEnd = end.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        for (var reading : waterRecords.findMeasurements(farmId, periodStart, periodEnd)) {
            var value = sectors.get(reading.sectorId());
            if (value == null) continue;
            var details = decode(reading.details());
            if (details.get("value") == null) continue;
            long sectorId = reading.sectorId();
            moistureSums.merge(sectorId, decimal(details.get("value")), BigDecimal::add);
            moistureCounts.merge(sectorId, 1L, Long::sum);
        }
        for (var reading : irrigationMoistureReadings.findReliableForFarm(farmId, periodStart, periodEnd)) {
            var sector = sectors.get(reading.sectorId());
            if (sector == null || (reading.moisture() > 100 && !"KPA".equals(sector.get("moistureUnit")))) {
                continue;
            }
            moistureSums.merge(reading.sectorId(), BigDecimal.valueOf(reading.moisture()), BigDecimal::add);
            moistureCounts.merge(reading.sectorId(), 1L, Long::sum);
        }
        moistureSums.forEach((sectorId, sum) -> {
            var value = sectors.get(sectorId);
            long count = moistureCounts.getOrDefault(sectorId, 0L);
            value.put("moistureAverage", sum.divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP));
            value.put("moistureReadingCount", count);
        });

        var summary = new LinkedHashMap<String, Object>();
        for (var key : List.of("plannedVolumeM3", "actualVolumeM3", "measuredVolumeM3", "estimatedVolumeM3", "rainfallMm", "requiredVolumeM3", "balanceAppliedVolumeM3", "deficitMm"))
            summary.put(key, BigDecimal.ZERO);
        for (var value : sectors.values()) {
            for (var key : List.of("plannedVolumeM3", "actualVolumeM3", "measuredVolumeM3", "estimatedVolumeM3", "rainfallMm", "requiredVolumeM3", "balanceAppliedVolumeM3", "deficitMm"))
                add(summary, key, value.get(key));
            for (var key : List.of("plannedPlanCount", "executedPlanCount", "meteredExecutionCount", "estimatedExecutionCount", "moistureReadingCount"))
                increment(summary, key, ((Number) value.get(key)).longValue());
        }
        BigDecimal planned = decimal(summary.get("plannedVolumeM3"));
        BigDecimal actual = decimal(summary.get("actualVolumeM3"));
        BigDecimal required = decimal(summary.get("requiredVolumeM3"));
        BigDecimal balanceApplied = decimal(summary.get("balanceAppliedVolumeM3"));
        summary.put("varianceM3", actual.subtract(planned));
        summary.put("coveragePercent", percent(actual, planned));
        summary.put("balanceCoveragePercent", percent(balanceApplied, required));
        summary.put("sectorCount", (long) sectors.size());
        for (var value : sectors.values()) {
            BigDecimal sectorPlanned = decimal(value.get("plannedVolumeM3"));
            BigDecimal sectorActual = decimal(value.get("actualVolumeM3"));
            BigDecimal sectorRequired = decimal(value.get("requiredVolumeM3"));
            BigDecimal sectorApplied = decimal(value.get("balanceAppliedVolumeM3"));
            value.put("varianceM3", sectorActual.subtract(sectorPlanned));
            value.put("coveragePercent", percent(sectorActual, sectorPlanned));
            value.put("balanceCoveragePercent", percent(sectorApplied, sectorRequired));
        }

        var result = new LinkedHashMap<String, Object>();
        result.put("farmId", farmId);
        result.put("from", start);
        result.put("until", end);
        result.put("summary", summary);
        result.put("sectors", sectors.values());
        return result;
    }

    private Map<String, Object> decode(Object value) {
        try {
            return json.readValue(Objects.toString(value), new TypeReference<LinkedHashMap<String, Object>>() {
            });
        } catch (Exception exception) {
            throw new IllegalStateException("No se pudo leer un detalle de riego", exception);
        }
    }

    private BigDecimal decimal(Object value) {
        return value == null ? BigDecimal.ZERO : new BigDecimal(value.toString());
    }

    private void add(Map<String, Object> target, String key, Object value) {
        target.put(key, decimal(target.get(key)).add(decimal(value)));
    }

    private void increment(Map<String, Object> target, String key) {
        increment(target, key, 1L);
    }

    private void increment(Map<String, Object> target, String key, long value) {
        target.put(key, ((Number) target.getOrDefault(key, 0L)).longValue() + value);
    }

    private BigDecimal percent(BigDecimal numerator, BigDecimal denominator) {
        return denominator.signum() == 0 ? null : numerator.multiply(BigDecimal.valueOf(100)).divide(denominator, 2, RoundingMode.HALF_UP);
    }

    private SensorReading latestForBlock(Long blockId, Long farmId) {
        return devices.findByFarm_Id(farmId).stream().filter(device -> device.getBlock() != null && blockId.equals(device.getBlock().getId()))
                .map(device -> readings.findTopByDevice_IdOrderByRecordedAtDesc(device.getId())).filter(Objects::nonNull)
                .max(Comparator.comparing(SensorReading::getRecordedAt)).orElse(null);
    }

}
