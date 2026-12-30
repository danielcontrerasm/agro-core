package com.yourco.agro.irrigation;

/**
 * Inserts a record and reads it back, so responses carry the values the database stored
 * (numeric scale, timestamp precision and column defaults) instead of the request values.
 */
interface InsertedRecordReload<T> {
  T insertAndReload(T record);
}
