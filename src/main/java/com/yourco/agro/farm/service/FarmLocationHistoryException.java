package com.yourco.agro.farm.service;

/** A field or block cannot be deleted because its records would be lost or left without a location. */
public class FarmLocationHistoryException extends RuntimeException {
  private FarmLocationHistoryException(String message) {
    super(message);
  }

  static FarmLocationHistoryException of(boolean hasAccountedTreatment) {
    return new FarmLocationHistoryException(hasAccountedTreatment
      ? "La ubicación contiene tratamientos contabilizados y no se puede eliminar."
      : "La ubicación tiene registros históricos y debe conservarse.");
  }
}
