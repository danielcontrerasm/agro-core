package com.yourco.agro.workforce;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.auth.FarmMembershipRepository;
import com.yourco.agro.farm.repo.FarmRepository;
import com.yourco.agro.workforce.WorkforceDtos.*;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class WorkforceService {
  private static final Set<String> MANAGERS = Set.of("ADMIN", "SUPERVISOR");
  private final WorkforceCrewRepository crews;
  private final WorkforceCrewMemberRepository crewMembers;
  private final WorkforceAttendanceRepository attendances;
  private final FarmMembershipRepository memberships;
  private final FarmAccess access;
  private final FarmRepository farms;

  public WorkforceService(WorkforceCrewRepository crews, WorkforceCrewMemberRepository crewMembers,
                          WorkforceAttendanceRepository attendances, FarmMembershipRepository memberships,
                          FarmAccess access, FarmRepository farms) {
    this.crews = crews;
    this.crewMembers = crewMembers;
    this.attendances = attendances;
    this.memberships = memberships;
    this.access = access;
    this.farms = farms;
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Workforce get(long farmId, LocalDate date) {
    long userId = access.userId();
    String role = memberships.findRole(farmId, userId)
      .orElseThrow(() -> failure(HttpStatus.FORBIDDEN, "No tienes acceso a esta finca."));
    boolean manager = MANAGERS.contains(role);

    var crewMemberIds = new HashMap<Long, List<Long>>();
    var visibleMembers = manager ? crewMembers.findMembers(farmId) : crewMembers.findMemberships(farmId, userId);
    for (var member : visibleMembers) {
      crewMemberIds.computeIfAbsent(member.crewId(), ignored -> new ArrayList<>()).add(member.userId());
    }
    var visibleCrews = crews.findCrews(farmId).stream()
      .map(crew -> new Crew(crew.id(), crew.name(), crewMemberIds.getOrDefault(crew.id(), List.of()), crew.version()))
      .filter(crew -> manager || !crew.memberIds().isEmpty()).toList();
    var attendance = (manager ? attendances.findDay(farmId, date) : attendances.findUserDay(farmId, date, userId))
      .stream().map(WorkforceAttendanceRepository.AttendanceView::toAttendance).toList();
    return new Workforce(visibleCrews, attendance);
  }

  @Transactional
  public Crew createCrew(CreateCrew request) {
    long farmId = request.farmId();
    access.require(farmId, true);
    lockFarmForManager(farmId);
    var memberIds = validateCrewMembers(farmId, 0, request.memberIds());
    String name = request.name().strip();
    var crew = new WorkforceCrew();
    crew.setFarmId(farmId);
    crew.setName(name);
    crew.setNameKey(name.toLowerCase(Locale.ROOT));
    long id;
    try {
      id = crews.saveAndFlush(crew).getId();
    } catch (DataIntegrityViolationException exception) {
      throw uniqueViolation(exception, "Ya existe una cuadrilla con ese nombre.");
    }
    addCrewMembers(farmId, id, memberIds);
    return new Crew(id, name, memberIds, 0);
  }

  @Transactional
  public Crew updateCrew(long id, UpdateCrew request) {
    long farmId = crews.findFarmId(id).orElseThrow(WorkforceService::missingRecord);
    access.require(farmId, true);
    lockFarmForManager(farmId);
    var memberIds = validateCrewMembers(farmId, id, request.memberIds());
    String name = request.name().strip();
    int updated;
    try {
      updated = crews.updateCrew(id, request.version(), name, name.toLowerCase(Locale.ROOT));
    } catch (DataIntegrityViolationException exception) {
      throw uniqueViolation(exception, "Ya existe una cuadrilla con ese nombre.");
    }
    requireUpdated(updated, "La cuadrilla cambió. Actualiza los datos antes de volver a editarla.");
    crewMembers.deleteActiveCrewMembers(farmId, id);
    addCrewMembers(farmId, id, memberIds);
    return new Crew(id, name, memberIds, request.version() + 1);
  }

  @Transactional
  public Attendance createAttendance(CreateAttendance request) {
    long farmId = request.farmId();
    access.require(farmId, true);
    validateHours(request.status(), request.hours());
    if (memberships.lockMember(farmId, request.userId()).isEmpty()) throw failure(HttpStatus.BAD_REQUEST, "La persona debe pertenecer a la finca.");

    long actor = access.userId();
    var attendance = new WorkforceAttendance();
    attendance.setFarmId(farmId);
    attendance.setUserId(request.userId());
    attendance.setAttendanceDate(request.date());
    attendance.setStatus(request.status().name());
    attendance.setHours(request.hours());
    attendance.setNotes(notes(request.notes()));
    attendance.setCreatedBy(actor);
    attendance.setUpdatedBy(actor);
    long id;
    try {
      id = attendances.saveAndFlush(attendance).getId();
    } catch (DataIntegrityViolationException exception) {
      throw uniqueViolation(exception, "Ya hay asistencia registrada para esta persona y fecha.");
    }
    return getAttendance(id);
  }

  @Transactional
  public Attendance updateAttendance(long id, UpdateAttendance request) {
    long farmId = attendances.findFarmId(id).orElseThrow(WorkforceService::missingRecord);
    access.require(farmId, true);
    validateHours(request.status(), request.hours());
    int updated = attendances.updateAttendance(id, request.version(), request.status().name(), request.hours(),
      notes(request.notes()), access.userId());
    requireUpdated(updated, "La asistencia cambió. Actualiza los datos antes de volver a editarla.");
    return getAttendance(id);
  }

  private void lockFarmForManager(long farmId) {
    if (farms.lockIdForUpdate(farmId).isEmpty()) {
      throw failure(HttpStatus.NOT_FOUND, "No se encontró la finca.");
    }
    access.require(farmId, true);
  }

  private List<Long> validateCrewMembers(long farmId, long crewId, List<Long> requested) {
    var memberIds = requested.stream().distinct().sorted().toList();
    if (memberIds.isEmpty()) return memberIds;

    var farmMembers = new HashSet<>(crewMembers.findFarmMemberIds(farmId));
    if (!farmMembers.containsAll(memberIds)) {
      throw failure(HttpStatus.BAD_REQUEST, "Todos los integrantes deben pertenecer a la finca.");
    }
    var assigned = new HashSet<>(crewMembers.findUserIdsInOtherCrews(farmId, crewId));
    if (memberIds.stream().anyMatch(assigned::contains)) {
      throw failure(HttpStatus.CONFLICT, "Un integrante ya pertenece a otra cuadrilla de esta finca.");
    }
    return memberIds;
  }

  private void addCrewMembers(long farmId, long crewId, List<Long> memberIds) {
    for (long userId : memberIds) {
      crewMembers.insertCrewMember(farmId, crewId, userId);
    }
  }

  private static ResponseStatusException missingRecord() {
    return failure(HttpStatus.NOT_FOUND, "No se encontró el registro solicitado.");
  }

  private Attendance getAttendance(long id) {
    return attendances.findAttendance(id).orElseThrow().toAttendance();
  }

  private static void validateHours(AttendanceStatus status, BigDecimal hours) {
    if ((status == AttendanceStatus.PRESENT) != (hours.signum() > 0)) {
      throw failure(HttpStatus.BAD_REQUEST, "Registra horas positivas para una asistencia y cero para una ausencia.");
    }
  }

  private static String notes(String notes) { return notes == null || notes.isBlank() ? null : notes.strip(); }

  private static void requireUpdated(int updated, String message) {
    if (updated == 0) throw failure(HttpStatus.CONFLICT, message);
  }

  // Only a unique violation is a duplicate; any other integrity failure stays a server error.
  private static RuntimeException uniqueViolation(DataIntegrityViolationException exception, String message) {
    if (exception.getCause() instanceof ConstraintViolationException constraint && "23505".equals(constraint.getSQLState())) {
      return failure(HttpStatus.CONFLICT, message);
    }
    return exception;
  }

  private static ResponseStatusException failure(HttpStatus status, String message) {
    return new ResponseStatusException(status, message);
  }
}
