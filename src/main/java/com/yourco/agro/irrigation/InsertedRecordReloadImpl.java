package com.yourco.agro.irrigation;

import jakarta.persistence.EntityManager;
import org.springframework.transaction.annotation.Transactional;

class InsertedRecordReloadImpl<T> implements InsertedRecordReload<T> {
  private final EntityManager entityManager;

  InsertedRecordReloadImpl(EntityManager entityManager) {
    this.entityManager = entityManager;
  }

  @Override
  @Transactional
  public T insertAndReload(T record) {
    entityManager.persist(record);
    entityManager.flush();
    entityManager.refresh(record);
    return record;
  }
}
