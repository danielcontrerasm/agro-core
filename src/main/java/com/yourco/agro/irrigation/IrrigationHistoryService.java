package com.yourco.agro.irrigation;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.irrigation.IrrigationDtos.ExecutionPage;
import com.yourco.agro.irrigation.IrrigationDtos.PlanPage;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

/** Reads the plans and executions of a farm one page at a time. */
@Service
public class IrrigationHistoryService {
  private static final int MAX_PAGE_SIZE = 200;
  private static final Instant OLDEST_END = Instant.parse("0001-01-01T00:00:00Z");
  // No recorded execution ends in the future, so the first page starts before this position.
  private static final ExecutionPosition NEWEST = new ExecutionPosition(Instant.parse("9999-12-31T00:00:00Z"), Long.MAX_VALUE);

  private final FarmAccess access;
  private final IrrigationRepositories records;
  private final IrrigationService irrigation;

  IrrigationHistoryService(FarmAccess access, IrrigationRepositories records, IrrigationService irrigation) {
    this.access = access;
    this.records = records;
    this.irrigation = irrigation;
  }

  private record ExecutionPosition(Instant endedAt, long id) {}

  @Transactional(readOnly = true)
  public PlanPage plans(long farmId, Long sectorId, String cursor, int limit) {
    var sectorIds = requireSectors(farmId, sectorId);
    requireValidLimit(limit);
    long beforeId = cursor == null ? Long.MAX_VALUE : decodePlanCursor(cursor);
    // One extra row tells whether another page follows.
    var rows = records.plans().findPage(sectorIds, beforeId, Limit.of(limit + 1));
    var visible = rows.subList(0, Math.min(limit, rows.size()));
    var nextCursor = rows.size() > limit ? visible.get(limit - 1).getId().toString() : null;
    var total = cursor == null ? records.plans().countBySectorIdIn(sectorIds) : null;
    return new PlanPage(irrigation.presentPlansWithoutSnapshot(visible), nextCursor, total);
  }

  @Transactional(readOnly = true)
  public ExecutionPage executions(long farmId, Long sectorId, String cursor, int limit) {
    var sectorIds = requireSectors(farmId, sectorId);
    requireValidLimit(limit);
    var before = cursor == null ? NEWEST : decodeExecutionCursor(cursor);
    var rows = records.executions().findPage(sectorIds, before.endedAt(), before.id(), Limit.of(limit + 1));
    var visible = rows.subList(0, Math.min(limit, rows.size()));
    var nextCursor = rows.size() > limit ? encode(visible.get(limit - 1).execution()) : null;
    var totals = cursor == null ? records.executions().sumExecutions(sectorIds) : null;
    return new ExecutionPage(visible.stream().map(irrigation::presentExecution).toList(), nextCursor, totals);
  }

  /** The sectors to read: every sector of the farm, or only the given one when it belongs to the farm. */
  private List<Long> requireSectors(long farmId, Long sectorId) {
    access.require(farmId, false);
    var sectorIds = records.sectors().findFarmSectors(farmId).stream().map(IrrigationSector::getId).toList();
    if (sectorId == null) {
      return sectorIds;
    }
    if (!sectorIds.contains(sectorId)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sector de riego no encontrado");
    }
    return List.of(sectorId);
  }

  private static void requireValidLimit(int limit) {
    if (limit < 1 || limit > MAX_PAGE_SIZE) {
      throw badRequest("limit debe estar entre 1 y " + MAX_PAGE_SIZE + ".");
    }
  }

  private static long decodePlanCursor(String cursor) {
    try {
      return Long.parseLong(cursor);
    } catch (NumberFormatException error) {
      throw badRequest("cursor no es válido.");
    }
  }

  private static String encode(IrrigationExecution last) {
    var text = last.getEndedAt() + "|" + last.getId();
    return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
  }

  private static ExecutionPosition decodeExecutionCursor(String cursor) {
    try {
      var parts = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split("\\|", 2);
      if (parts.length == 2) {
        var endedAt = Instant.parse(parts[0]);
        // PostgreSQL cannot compare every instant that Java can read.
        if (!endedAt.isBefore(OLDEST_END) && !endedAt.isAfter(NEWEST.endedAt())) {
          return new ExecutionPosition(endedAt, Long.parseLong(parts[1]));
        }
      }
    } catch (IllegalArgumentException | DateTimeException error) {
      throw badRequest("cursor no es válido.");
    }
    throw badRequest("cursor no es válido.");
  }

  private static ResponseStatusException badRequest(String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }
}
