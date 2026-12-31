package com.yourco.agro.events.service;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.events.dto.EventHistoryDtos.BlockRef;
import com.yourco.agro.events.dto.EventHistoryDtos.EventItem;
import com.yourco.agro.events.dto.EventHistoryDtos.EventPage;
import com.yourco.agro.events.dto.EventHistoryDtos.FarmRef;
import com.yourco.agro.events.dto.EventHistoryDtos.FieldRef;
import com.yourco.agro.events.dto.EventHistoryDtos.RowRef;
import com.yourco.agro.events.entity.EventType;
import com.yourco.agro.events.repo.EventHistoryQueries.HistoryFilter;
import com.yourco.agro.events.repo.EventHistoryQueries.HistoryPosition;
import com.yourco.agro.events.repo.EventHistoryQueries.HistoryRow;
import com.yourco.agro.events.repo.FieldEventRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

@Service
public class EventHistoryService {
  private static final int MAX_PAGE_SIZE = 200;
  private static final int MAX_SEARCH_LENGTH = 100;

  private final FieldEventRepository events;
  private final FarmAccess access;

  public EventHistoryService(FieldEventRepository events, FarmAccess access) {
    this.events = events;
    this.access = access;
  }

  /** Null or empty values do not filter. searchTypes are the activity types whose name matches the search. */
  public record Query(long farmId, List<EventType> eventTypes, Long fieldId, Long blockId, Long rowId,
                      Instant from, Instant to, String search, List<EventType> searchTypes) {}

  @Transactional(readOnly = true)
  public EventPage page(Query query, String cursor, int limit) {
    access.require(query.farmId(), false);
    if (limit < 1 || limit > MAX_PAGE_SIZE) {
      throw badRequest("limit debe estar entre 1 y " + MAX_PAGE_SIZE + ".");
    }
    if (query.from() != null && query.to() != null && query.to().isBefore(query.from())) {
      throw badRequest("to debe ser igual o posterior a from.");
    }
    var position = cursor == null ? null : decode(cursor);
    var filter = new HistoryFilter(query.farmId(), emptyIfNull(query.eventTypes()), query.fieldId(), query.blockId(),
      query.rowId(), query.from(), query.to(), searchPattern(query.search()), emptyIfNull(query.searchTypes()));
    // One extra row tells whether another page follows.
    var rows = events.findHistory(filter, position, limit + 1);
    var visible = rows.subList(0, Math.min(limit, rows.size()));
    var nextCursor = rows.size() > limit ? encode(visible.get(limit - 1)) : null;
    var total = position == null ? events.countHistory(filter) : null;
    return new EventPage(visible.stream().map(EventHistoryService::toItem).toList(), nextCursor, total);
  }

  private static List<EventType> emptyIfNull(List<EventType> types) {
    return types == null ? List.of() : types;
  }

  private static String searchPattern(String search) {
    if (search == null || search.isBlank()) {
      return null;
    }
    if (search.length() > MAX_SEARCH_LENGTH) {
      throw badRequest("search admite hasta " + MAX_SEARCH_LENGTH + " caracteres.");
    }
    // The wildcards of LIKE are searched as plain text.
    var text = search.toLowerCase(Locale.ROOT).replace("!", "!!").replace("%", "!%").replace("_", "!_");
    return "%" + text + "%";
  }

  private static EventItem toItem(HistoryRow row) {
    var block = new BlockRef(row.blockId(), row.blockCode(),
      new FieldRef(row.fieldId(), row.fieldName(), new FarmRef(row.farmId())));
    return new EventItem(row.id(), row.eventType(), row.occurredAt(), row.notes(), row.status(), row.createdByUserId(),
      row.plantIndexStart(), row.plantIndexEnd(), row.ownBlockId() == null ? null : block,
      row.rowId() == null ? null : new RowRef(row.rowId(), row.rowCode(), block));
  }

  private static String encode(HistoryRow last) {
    var text = last.occurredAt() + "|" + last.id();
    return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
  }

  private static HistoryPosition decode(String cursor) {
    try {
      var parts = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split("\\|", 2);
      if (parts.length == 2) {
        return new HistoryPosition(Instant.parse(parts[0]), Long.parseLong(parts[1]));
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
