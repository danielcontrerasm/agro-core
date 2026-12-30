package com.yourco.agro.events.service;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.events.dto.LegacyObservationDtos.Edit;
import com.yourco.agro.events.dto.LegacyObservationDtos.Observation;
import com.yourco.agro.events.dto.LegacyObservationDtos.Revision;
import com.yourco.agro.events.dto.LegacyObservationDtos.Snapshot;
import com.yourco.agro.events.repo.LegacyObservationRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Service
public class LegacyObservationService {
  private final LegacyObservationRepository observations;
  private final FarmAccess access;

  public LegacyObservationService(LegacyObservationRepository observations, FarmAccess access) {
    this.observations = observations;
    this.access = access;
  }

  @Transactional(readOnly = true)
  public Observation get(long id) {
    access.require(access.eventFarm(id), false);
    return observation(id, current(id));
  }

  @Transactional
  public Observation edit(long id, Edit request) {
    access.requireAgronomic(access.eventFarm(id));
    observations.lockEvent(id).orElseThrow(LegacyObservationService::notFound);
    var previous = current(id);
    if (request.getVersion() != previous.version()) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "La observación cambió. Actualiza antes de editar.");
    }
    var before = previous.snapshot();
    var after = replacement(request, before);
    if (before.equals(after)) {
      throw badRequest("Cambia al menos un dato de la observación.");
    }

    long version = previous.version() + 1;
    int changed = observations.updateDetail(id, after.symptoms(), after.severity(), after.problemCode());
    if (changed == 0) {
      observations.insertDetail(id, after.symptoms(), after.severity(), after.problemCode());
    }
    observations.updateEvent(id, after.notes(), version);
    observations.insertRevision(id, version, access.userId(), request.getReason().strip(),
      before.notes(), before.symptoms(), before.severity(), before.problemCode(),
      after.notes(), after.symptoms(), after.severity(), after.problemCode());
    return observation(id, new Current(version, previous.suspectedCatalogId(), after));
  }

  private record Current(long version, Long suspectedCatalogId, Snapshot snapshot) {}

  private Current current(long id) {
    return observations.findCurrent(id).stream().findFirst()
      .map(row -> new Current(row.version(), row.suspectedCatalogId(),
        new Snapshot(row.notes(), row.symptoms(), row.severity(), row.problemCode())))
      .orElseThrow(LegacyObservationService::notFound);
  }

  private Observation observation(long id, Current current) {
    List<Revision> history = observations.findHistory(id, current.version()).stream()
      .map(row -> new Revision(row.version(), row.editedAt(), row.editedByUserId(), row.editorName(), row.reason(),
        new Snapshot(row.beforeNotes(), row.beforeSymptoms(), row.beforeSeverity(), row.beforeProblemCode()),
        new Snapshot(row.afterNotes(), row.afterSymptoms(), row.afterSeverity(), row.afterProblemCode())))
      .toList();
    var value = current.snapshot();
    return new Observation(id, current.version(), value.notes(), value.symptoms(), value.severity(),
      value.problemCode(), current.suspectedCatalogId(), history);
  }

  private Snapshot replacement(Edit request, Snapshot before) {
    String notes = request.hasNotes() ? editableText(request.getNotes(), before.notes()) : before.notes();
    String symptoms = request.hasSymptoms() ? editableText(request.getSymptoms(), before.symptoms()) : before.symptoms();
    Integer severity = request.hasSeverity() ? request.getSeverity() : before.severity();
    if (!Objects.equals(severity, before.severity()) && severity != null && (severity < 1 || severity > 5)) {
      throw badRequest("La severidad debe estar entre 1 y 5.");
    }
    String problem = request.hasProblemCode() ? normalizeProblemCode(request.getProblemCode()) : before.problemCode();
    if (problem != null && !Objects.equals(problem, before.problemCode())
        && observations.findActiveProblemCode(problem).isEmpty()) {
      throw badRequest("Selecciona un problema fitosanitario activo del catálogo.");
    }
    return new Snapshot(notes, symptoms, severity, problem);
  }

  private static String normalizeProblemCode(String input) {
    return input == null || input.isBlank() ? null : input.strip().toUpperCase(Locale.ROOT);
  }

  private static String editableText(String input, String previous) {
    if (Objects.equals(input, previous)) return previous;
    if (input == null || input.isBlank()) return null;
    String text = input.strip();
    if (text.length() > 4000) throw badRequest("Cada texto de la observación admite hasta 4.000 caracteres.");
    return text;
  }

  private static ResponseStatusException notFound() {
    return new ResponseStatusException(HttpStatus.NOT_FOUND, "Observación histórica no encontrada.");
  }

  private static ResponseStatusException badRequest(String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }
}
