package com.yourco.agro.events.repo;

import com.yourco.agro.events.entity.EventType;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

/** Pages of a farm's events, from newest to oldest. */
public interface EventHistoryQueries {
  /** Returns the events that follow the position, or the newest ones when it is null. */
  List<HistoryRow> findHistory(HistoryFilter filter, HistoryPosition after, int limit);

  long countHistory(HistoryFilter filter);

  /**
   * Null values and empty collections do not filter. An event matches the search by its text or by having one of the
   * search types.
   */
  record HistoryFilter(long farmId, Collection<EventType> eventTypes, Long fieldId, Long blockId, Long rowId,
                       Instant from, Instant to, String searchPattern, Collection<EventType> searchTypes) {}

  record HistoryPosition(Instant occurredAt, long id) {}

  /** ownBlockId is null when the event was recorded only on a row; the other location values are always present. */
  record HistoryRow(Long id, EventType eventType, Instant occurredAt, String notes, String status, Long createdByUserId,
                    Integer plantIndexStart, Integer plantIndexEnd, Long ownBlockId, Long rowId, String rowCode,
                    Long blockId, String blockCode, Long fieldId, String fieldName, Long farmId) {}
}
