package com.yourco.agro.events.repo;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Adds only the conditions in use. With optional conditions such as "(:rowId is null or ...)", the plan that PostgreSQL
 * reuses for a prepared statement expects one row and joins every event with every block.
 */
class EventHistoryQueriesImpl implements EventHistoryQueries {
  private static final String ROW = """
    select new com.yourco.agro.events.repo.EventHistoryQueries$HistoryRow(
      e.id, e.eventType, e.occurredAt, e.notes, e.status, e.createdByUserId, e.plantIndexStart, e.plantIndexEnd,
      e.block.id, r.id, r.rowCode, b.id, b.code, f.id, f.name, f.farm.id)
    """;
  // The block decides the farm, as in FarmAccess.eventFarm.
  private static final String FARM_EVENTS = """
    from FieldEvent e left join e.row r
    join Block b on b.id = coalesce(e.block.id, r.block.id) join b.field f
    where f.farm.id = :farmId
    """;

  @PersistenceContext
  private EntityManager entityManager;

  @Override
  public List<HistoryRow> findHistory(HistoryFilter filter, HistoryPosition after, int limit) {
    var conditions = Conditions.of(filter);
    if (after != null) {
      conditions.add(" and (e.occurredAt < :afterAt or (e.occurredAt = :afterAt and e.id < :afterId))",
        Map.of("afterAt", after.occurredAt(), "afterId", after.id()));
    }
    var query = entityManager.createQuery(
      ROW + FARM_EVENTS + conditions.jpql + " order by e.occurredAt desc, e.id desc", HistoryRow.class);
    return conditions.bind(query).setMaxResults(limit).getResultList();
  }

  @Override
  public long countHistory(HistoryFilter filter) {
    var conditions = Conditions.of(filter);
    return conditions.bind(entityManager.createQuery(
      "select count(e.id) " + FARM_EVENTS + conditions.jpql, Long.class)).getSingleResult();
  }

  private static class Conditions {
    private final StringBuilder jpql = new StringBuilder();
    private final Map<String, Object> parameters = new LinkedHashMap<>();

    static Conditions of(HistoryFilter filter) {
      var conditions = new Conditions();
      conditions.parameters.put("farmId", filter.farmId());
      if (!filter.eventTypes().isEmpty()) {
        conditions.add(" and e.eventType in :eventTypes", Map.of("eventTypes", filter.eventTypes()));
      }
      conditions.addIfPresent(" and f.id = :fieldId", "fieldId", filter.fieldId());
      conditions.addIfPresent(" and b.id = :blockId", "blockId", filter.blockId());
      conditions.addIfPresent(" and r.id = :rowId", "rowId", filter.rowId());
      conditions.addIfPresent(" and e.occurredAt >= :from", "from", filter.from());
      conditions.addIfPresent(" and e.occurredAt <= :to", "to", filter.to());
      if (filter.searchPattern() != null) {
        String text = "lower(concat(coalesce(e.notes, ''), ' ', b.code)) like :searchPattern escape '!'";
        conditions.addIfPresent(filter.searchTypes().isEmpty()
          ? " and " + text : " and (" + text + " or e.eventType in :searchTypes)", "searchPattern", filter.searchPattern());
        if (!filter.searchTypes().isEmpty()) {
          conditions.parameters.put("searchTypes", filter.searchTypes());
        }
      }
      return conditions;
    }

    void addIfPresent(String condition, String parameter, Object value) {
      if (value != null) {
        add(condition, Map.of(parameter, value));
      }
    }

    void add(String condition, Map<String, Object> values) {
      jpql.append(condition);
      parameters.putAll(values);
    }

    <T> TypedQuery<T> bind(TypedQuery<T> query) {
      parameters.forEach(query::setParameter);
      return query;
    }
  }
}
