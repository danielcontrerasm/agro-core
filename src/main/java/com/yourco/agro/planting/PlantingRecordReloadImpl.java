package com.yourco.agro.planting;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

class PlantingRecordReloadImpl<T> implements PlantingRecordReload<T> {
  @PersistenceContext
  private EntityManager entityManager;

  @Override
  public T insertAndReload(T entity) {
    entityManager.persist(entity);
    entityManager.flush();
    entityManager.refresh(entity);
    return entity;
  }
}
