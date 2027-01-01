package com.yourco.agro;

import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.persistence.JpaSql;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** One stored record of every resource that the API addresses by id, all in the same farm and named after it. */
final class FarmRecords {
  final long owner;
  final String name;
  private final JpaSql queries;
  private final Map<String, Object> ids = new HashMap<>();

  FarmRecords(JpaSql queries, String name, long owner) {
    this.queries = queries;
    this.name = name;
    this.owner = owner;
    saveLocations();
    saveEvents();
    saveTelemetry();
    saveAdministration();
    saveInspection();
    saveFertilization();
    savePlanting();
    saveIrrigation();
    savePrevention();
  }

  Object id(String resource) {
    var id = ids.get(resource);
    if (id == null) throw new IllegalArgumentException("No record was stored for " + resource);
    return id;
  }

  void addMember(long userId, String role) {
    queries.execute("INSERT INTO farm_membership(farm_id, user_id, role) VALUES (?, ?, ?)", id("farm"), userId, role);
  }

  private long save(String resource, String sql, Object... parameters) {
    long id = queries.insert(sql, parameters);
    ids.put(resource, id);
    return id;
  }

  private LocalDate today() {
    return FarmBusinessDate.today();
  }

  private void saveLocations() {
    save("farm", "INSERT INTO farm(name, region) VALUES (?, 'Zona QA')", name);
    addMember(owner, "ADMIN");
    String polygon = "'SRID=4326;POLYGON((-74.1 10.5,-74.11 10.5,-74.11 10.51,-74.1 10.5))'";
    save("field", "INSERT INTO field(farm_id, name, area_ha, geom) VALUES (?, ?, 5, " + polygon + ")", id("farm"), name);
    save("block", "INSERT INTO block(field_id, code, area_ha, geom) VALUES (?, ?, 5, " + polygon + ")", id("field"), name);
    save("row", """
      INSERT INTO row_line(block_id, row_code, geom) VALUES (?, ?, 'SRID=4326;LINESTRING(-74.101 10.501,-74.105 10.501)')
      """, id("block"), name);
    save("crop", "INSERT INTO crop_catalog(farm_id, code, name) VALUES (?, 'qa', ?)", id("farm"), name);
    save("variety", "INSERT INTO crop_variety(crop_id, code, name) VALUES (?, 'qa', ?)", id("crop"), name);
  }

  private void saveEvents() {
    save("event", """
      INSERT INTO field_event(event_type, occurred_at, created_by_user_id, row_id, notes)
      VALUES ('SCOUTING_OBSERVATION', now(), ?, ?, ?)
      """, owner, id("row"), name);
    queries.execute("INSERT INTO observation_detail(event_id, severity) VALUES (?, 3)", id("event"));
    save("harvest", """
      INSERT INTO crop_monitoring_record(record_type, field_id, block_id, recorded_at, created_by_user_id, harvested_quantity, yield_unit, notes)
      VALUES ('HARVEST', ?, ?, now(), ?, 10, 'kg', ?)
      """, id("field"), id("block"), owner, name);
    String photo = UUID.randomUUID().toString();
    queries.execute("""
      INSERT INTO photo_asset(id, event_id, original_name, content_type, size_bytes, image_data, created_by_user_id)
      VALUES (?, ?, ?, 'image/png', 1, decode('00', 'hex'), ?)
      """, photo, id("event"), name, owner);
    ids.put("photo", photo);
  }

  private void saveTelemetry() {
    save("sensor", "INSERT INTO sensor_device(farm_id, block_id, name, device_key) VALUES (?, ?, ?, ?)",
      id("farm"), id("block"), name, UUID.randomUUID().toString());
    save("freeSensor", "INSERT INTO sensor_device(farm_id, block_id, name, device_key) VALUES (?, ?, ?, ?)",
      id("farm"), id("block"), name, UUID.randomUUID().toString());
    long reading = save("reading", "INSERT INTO sensor_reading(device_id, recorded_at, soil_moisture) VALUES (?, now(), 20)",
      id("sensor"));
    long rule = save("rule", """
      INSERT INTO alert_rule(farm_id, metric, operator, threshold, severity, message)
      VALUES (?, 'SOIL_MOISTURE', 'LT', 30, 'INFO', ?)
      """, id("farm"), name);
    save("alert", """
      INSERT INTO sensor_alert(rule_id, reading_id, farm_id, metric, value, severity, message)
      VALUES (?, ?, ?, 'SOIL_MOISTURE', 20, 'INFO', ?)
      """, rule, reading, id("farm"), name);
  }

  private void saveAdministration() {
    save("task", """
      INSERT INTO farm_task(farm_id, block_id, assignee_id, title, activity, scheduled_date, scheduled_time, priority, instructions, created_by_user_id)
      VALUES (?, ?, ?, ?, 'harvest', ?, '08:00', 'Alta', 'Cosecha QA', ?)
      """, id("farm"), id("block"), owner, name, today(), owner);
    save("product", """
      INSERT INTO inventory_product(farm_id, code, name, category, unit, minimum) VALUES (?, 'QA', ?, 'Fertilizante', 'kg', 0)
      """, id("farm"), name);
    save("lot", "INSERT INTO inventory_lot(farm_id, product_id, code, balance, unit_cost_cop) VALUES (?, ?, ?, 50, 100)",
      id("farm"), id("product"), name);
    save("entry", """
      INSERT INTO farm_financial_entry(farm_id, operation_id, entry_date, entry_type, category, amount, description, created_by, updated_by)
      VALUES (?, ?, ?, 'EXPENSE', 'LABOR', 100, ?, ?, ?)
      """, id("farm"), UUID.randomUUID(), today(), name, owner, owner);
    save("crew", "INSERT INTO workforce_crew(farm_id, name, name_key) VALUES (?, ?, ?)", id("farm"), name, name.toLowerCase());
    save("attendance", """
      INSERT INTO workforce_attendance(farm_id, user_id, attendance_date, status, hours) VALUES (?, ?, ?, 'PRESENT', 8)
      """, id("farm"), owner, today());
  }

  private void saveInspection() {
    save("inspection", """
      INSERT INTO phytosanitary_inspection(block_id, problem_code, inspected_at, inspected_plants, affected_plants, affected_area_ha,
        symptoms, severity_percent, severity_method, next_visit, created_by_user_id)
      VALUES (?, 'SIGATOKA', now() - interval '3 days', 10, 2, 1, ?, 5, 'Visual', ?, ?)
      """, id("block"), name, today().minusDays(1), owner);
    Object inspection = id("inspection");
    save("treatment", """
      INSERT INTO inspection_treatment(inspection_id, occurred_at, description, created_by_user_id) VALUES (?, now(), ?, ?)
      """, inspection, name, owner);
    save("evidence", """
      INSERT INTO inspection_evidence(inspection_id, kind, s3_key, created_by_user_id) VALUES (?, 'IMAGE', ?, ?)
      """, inspection, name, owner);
    save("treatmentFollowup", """
      INSERT INTO inspection_treatment_followup(inspection_id, description, authorized_by_user_id, authorized_at)
      VALUES (?, ?, ?, now() - interval '1 hour')
      """, inspection, name, owner);
    save("sample", """
      INSERT INTO inspection_focus_sample(focus_id, inspection_id, request_id, reference, matrix, origin, collected_at, collected_by,
        recorded_by_user_id, current_holder, version, status)
      VALUES (?, ?, ?, ?, 'Hoja', 'Surco', now(), 'QA', ?, 'QA', 2, 'RECEIVED')
      """, inspection, inspection, UUID.randomUUID(), name, owner);
    String custody = """
      INSERT INTO inspection_sample_custody_event(sample_id, inspection_id, request_id, version, type, occurred_at, sender, recipient, recorded_by_user_id)
      VALUES (?, ?, ?, ?, ?, now(), 'QA', ?, ?)
      """;
    queries.execute(custody, id("sample"), inspection, UUID.randomUUID(), 1, "DISPATCHED", name, owner);
    queries.execute(custody, id("sample"), inspection, UUID.randomUUID(), 2, "RECEIVED", name, owner);
    save("laboratoryResult", """
      INSERT INTO inspection_laboratory_result(inspection_id, sample_reference, laboratory, sampled_on, result_on, outcome, created_by_user_id)
      VALUES (?, ?, ?, ?, ?, 'CONFIRMED', ?)
      """, inspection, name, name, today(), today(), owner);
    queries.execute("""
      INSERT INTO inspection_laboratory_report(result_id, original_name, size_bytes, document_bytes, uploaded_by_user_id)
      VALUES (?, 'qa.pdf', 1, decode('00', 'hex'), ?)
      """, id("laboratoryResult"), owner);
    save("measurement", """
      INSERT INTO inspection_measurement(inspection_id, unit, observed_amount, evaluated_amount, method, created_by_user_id)
      VALUES (?, 'LEAVES', 1, 10, ?, ?)
      """, inspection, name, owner);
    save("focusRevision", """
      INSERT INTO inspection_focus_revision(focus_id, inspection_id, version, request_id, geom, capture_method, recorded_by_user_id)
      VALUES (?, ?, 1, ?, 'SRID=4326;POINT(-74.108 10.502)', ?, ?)
      """, inspection, inspection, UUID.randomUUID(), name, owner);
    save("notice", """
      INSERT INTO inspection_formal_notice(focus_id, inspection_id, request_id, block_id, problem_code, cause, authority, protocol,
        protocol_version, created_at, created_by_user_id)
      VALUES (?, ?, ?, ?, 'SIGATOKA', ?, 'ICA', 'QA', '1', now(), ?)
      """, inspection, inspection, UUID.randomUUID(), id("block"), name, owner);
    queries.execute("""
      INSERT INTO inspection_notice_event(notice_id, inspection_id, request_id, version, action, reason, recorded_at, recorded_by_user_id)
      VALUES (?, ?, ?, 1, 'RECOMMEND', ?, now(), ?)
      """, id("notice"), inspection, UUID.randomUUID(), name, owner);
    save("reminder", """
      INSERT INTO inspection_visit_work_event(inspection_id, focus_id, farm_id, request_id, version, action, assignee_id, due_date, reason, recorded_by_user_id)
      VALUES (?, ?, ?, ?, 1, 'REMIND', ?, ?, ?, ?)
      """, inspection, inspection, id("farm"), UUID.randomUUID(), owner, today().minusDays(1), name, owner);
    save("monitoringPlan", """
      INSERT INTO phytosanitary_monitoring_plan(block_id, problem_code, start_date, interval_days) VALUES (?, 'SIGATOKA', ?, 7)
      """, id("block"), today());
    save("monitoringAlert", """
      INSERT INTO phytosanitary_monitoring_alert(plan_id, inspection_id, incidence_percent, threshold_percent) VALUES (?, ?, 20, 10)
      """, id("monitoringPlan"), inspection);
  }

  private void saveFertilization() {
    save("analysis", """
      INSERT INTO soil_analysis(block_id, sampled_on, created_by, report, report_type, details) VALUES (?, ?, ?, decode('00', 'hex'), 'application/pdf', ?)
      """, id("block"), today(), owner, """
      {"blockId":%s,"sampleType":"SOIL","sampledOn":"%s","laboratory":"%s","reference":"%s","depthCm":20,
       "results":[{"nutrient":"N","value":1,"unit":"PERCENT","method":"Kjeldahl"}]}
      """.formatted(id("block"), today(), name, name));
    save("nutrientProfile", """
      INSERT INTO nutrient_reference_profile(farm_id, name, crop, sample_type, version, source, created_by) VALUES (?, ?, 'banana', 'FOLIAR', '1', 'QA', ?)
      """, id("farm"), name, owner);
    queries.execute("""
      INSERT INTO nutrient_reference_range(profile_id, nutrient, unit, lower_bound, upper_bound, method) VALUES (?, 'N', 'PERCENT', 1, 2, 'Kjeldahl')
      """, id("nutrientProfile"));
    save("fertilizer", """
      INSERT INTO fertilizer_product(farm_id, code, name, composition, default_dose_unit, created_by) VALUES (?, 'QA', ?, '10-10-10', 'KG_HA', ?)
      """, id("farm"), name, owner);
    save("fertilizationPlan", """
      INSERT INTO fertilization_plan(block_id, analysis_id, total_quantity, status, task_id, recurrence, recurrence_until, created_by, details)
      VALUES (?, ?, 10, 'APPROVED', ?, 'WEEKLY', ?, ?, ?)
      """, id("block"), id("analysis"), id("task"), today().plusDays(30), owner, """
      {"blockId":%s,"analysisId":%s,"growthStage":"Vegetativa","diagnosis":"QA","objective":"QA","product":"%s","composition":"10-10-10",
       "dose":10,"doseUnit":"KG_HA","coverage":1,"method":"Manual","scheduledOn":"%s","scheduledTime":"08:00:00","assigneeId":%s,
       "followUpOn":"%s","recurrence":"WEEKLY","recurrenceUntil":"%s"}
      """.formatted(id("block"), id("analysis"), name, today(), owner, today(), today().plusDays(30)));
    queries.execute("INSERT INTO fertilization_plan_task(plan_id, task_id, occurrence_on) VALUES (?, ?, ?)",
      id("fertilizationPlan"), id("task"), today());
    save("fertilizationApplication", """
      INSERT INTO fertilization_application(plan_id, event_id, quantity, created_by, task_id, details) VALUES (?, ?, 1, ?, ?, ?)
      """, id("fertilizationPlan"), id("event"), owner, id("task"), """
      {"occurredAt":"%sT12:00:00Z","quantity":1,"coverage":0.1,"method":"Manual","lot":"%s"}
      """.formatted(today(), name));
  }

  private void savePlanting() {
    save("cycle", """
      INSERT INTO crop_cycle(block_id, crop_catalog_id, code, crop, variety, status, planned_planting_from, planned_planting_to, created_by)
      VALUES (?, ?, ?, 'Banano', 'Cavendish', 'PLANNED', ?, ?, ?)
      """, id("block"), id("crop"), name, today(), today().plusDays(30), owner);
    save("siteAssessment", """
      INSERT INTO crop_cycle_site_assessment(cycle_id, previous_use, drainage, flooding_risk, status, created_by)
      VALUES (?, ?, 'Bueno', 'Bajo', 'APPROVED', ?)
      """, id("cycle"), name, owner);
    save("material", """
      INSERT INTO planting_material_lot(farm_id, crop_catalog_id, material_type, crop, variety, supplier, source_reference, quantity_received, quantity_accepted,
        quantity_rejected, health_inspection, status, created_by)
      VALUES (?, ?, 'COLINO', 'Banano', 'Cavendish', ?, 'QA', 1000, 1000, 0, 'Conforme', 'ACCEPTED', ?)
      """, id("farm"), id("crop"), name, owner);
    save("plantingPlan", """
      INSERT INTO planting_plan(cycle_id, material_lot_id, planned_area_ha, planting_system, row_spacing_m, plant_spacing_m, target_density_ha,
        target_plants, window_from, window_to, responsible_id, technical_basis, status, task_id, created_by)
      VALUES (?, ?, 1, 'Triángulo', 2, 2, 2500, 100, ?, ?, ?, ?, 'APPROVED', ?, ?)
      """, id("cycle"), id("material"), today(), today().plusDays(30), owner, name, id("task"), owner);
    save("establishmentCheck", """
      INSERT INTO planting_establishment_check(cycle_id, checked_on, plants_checked, surviving_plants, dead_plants, notes, row_id, created_by)
      VALUES (?, ?, 20, 10, 10, ?, ?, ?)
      """, id("cycle"), today(), name, id("row"), owner);
    save("resowing", """
      INSERT INTO planting_resowing(check_id, task_id, material_lot_id, planned_plants, status, created_by) VALUES (?, ?, ?, 5, 'SCHEDULED', ?)
      """, id("establishmentCheck"), id("task"), id("material"), owner);
    save("calendar", """
      INSERT INTO planting_calendar(farm_id, region, crop_catalog_id, season_name, perennial, preparation_lead_days, created_by)
      VALUES (?, 'Zona QA', ?, ?, TRUE, 5, ?)
      """, id("farm"), id("crop"), name, owner);
  }

  private void saveIrrigation() {
    save("sector", "INSERT INTO irrigation_sector(block_id, sensor_device_id, created_by, details) VALUES (?, ?, ?, ?)",
      id("block"), id("sensor"), owner, """
      {"blockId":%s,"name":"%s","areaHa":1,"system":"Goteo","waterSource":"Pozo","flowM3h":5,"unit":"VWC_PERCENT","depthCm":30,
       "sensorDeviceId":%s,"lowerBound":20,"upperBound":30,"maxAgeHours":24,"technicalBasis":"QA"}
      """.formatted(id("block"), name, id("sensor")));
    save("irrigationPlan", """
      INSERT INTO irrigation_plan(sector_id, scheduled_on, task_id, created_by, details) VALUES (?, ?, ?, ?, ?)
      """, id("sector"), today(), id("task"), owner, """
      {"sectorId":%s,"scheduledOn":"%s","scheduledTime":"08:00:00","durationMinutes":60,"volumeM3":10,"assigneeId":%s,
       "justification":"%s","instructions":"QA"}
      """.formatted(id("sector"), today(), owner, name));
    save("recurringSchedule", """
      INSERT INTO irrigation_recurring_schedule(sector_id, start_date, end_date, scheduled_time, recurrence_unit, recurrence_interval,
        duration_minutes, volume_m3, assignee_id, justification, instructions, created_by)
      VALUES (?, ?, ?, '08:00', 'WEEKLY', 1, 60, 10, ?, ?, 'QA', ?)
      """, id("sector"), today(), today().plusDays(30), owner, name, owner);
    save("waterSource", "INSERT INTO irrigation_water_source(farm_id, name, source_type, created_by) VALUES (?, ?, 'WELL', ?)",
      id("farm"), name, owner);
    save("waterQuality", "INSERT INTO irrigation_water_quality(source_id, sampled_on, notes, created_by) VALUES (?, ?, ?, ?)",
      id("waterSource"), today(), name, owner);
    save("infrastructure", "INSERT INTO irrigation_infrastructure(farm_id, asset_type, code, created_by) VALUES (?, 'PUMP', ?, ?)",
      id("farm"), name, owner);
    save("waterBalance", "INSERT INTO irrigation_water_balance(sector_id, balance_date, notes, created_by) VALUES (?, ?, ?, ?)",
      id("sector"), today(), name, owner);
    save("maintenance", """
      INSERT INTO irrigation_maintenance(sector_id, maintenance_type, scheduled_on, notes, created_by) VALUES (?, 'PUMP_CHECK', ?, ?, ?)
      """, id("sector"), today(), name, owner);
    save("sensorCheck", """
      INSERT INTO irrigation_sensor_check(sector_id, sensor_device_id, checked_on, calibration_status, notes, created_by)
      VALUES (?, ?, ?, 'VALID', ?, ?)
      """, id("sector"), id("sensor"), today(), name, owner);
  }

  private void savePrevention() {
    save("template", """
      INSERT INTO preventive_measure_template(farm_id, code, name, category, instructions, created_by_user_id) VALUES (?, 'qa', ?, 'OTHER', 'QA', ?)
      """, id("farm"), name, owner);
    save("assignment", """
      INSERT INTO preventive_measure_assignment(template_id, block_id, scheduled_for, created_by_user_id) VALUES (?, ?, ?, ?)
      """, id("template"), id("block"), today(), owner);
  }
}
