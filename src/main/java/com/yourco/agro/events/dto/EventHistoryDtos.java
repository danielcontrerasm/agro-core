package com.yourco.agro.events.dto;

import com.yourco.agro.events.entity.EventType;

import java.time.Instant;
import java.util.List;

public interface EventHistoryDtos {
  /**
   * Events from newest to oldest. Pass nextCursor back as cursor to continue; it is null on the last page.
   * total counts every event that matches the filters and is present only on the first page.
   */
  record EventPage(List<EventItem> events, String nextCursor, Long total) {}

  /** block is null when the event was recorded only on a row, as in the event resource. */
  record EventItem(Long id, EventType eventType, Instant occurredAt, String notes, String status, Long createdByUserId,
                   Integer plantIndexStart, Integer plantIndexEnd, BlockRef block, RowRef row) {}

  record FarmRef(Long id) {}
  record FieldRef(Long id, String name, FarmRef farm) {}
  record BlockRef(Long id, String code, FieldRef field) {}
  record RowRef(Long id, String rowCode, BlockRef block) {}
}
