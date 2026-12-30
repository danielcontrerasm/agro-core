package com.yourco.agro.planting;

/** Repository fragment that rereads a saved row so responses carry the stored values. */
interface PlantingRecordReload<T> {
  /**
   * Inserts and flushes the entity, then reloads it from the database. Columns filled by defaults and decimals
   * normalized to the column scale then match what a later read returns.
   */
  T insertAndReload(T entity);
}
