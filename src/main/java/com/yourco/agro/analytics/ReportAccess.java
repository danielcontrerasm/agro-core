package com.yourco.agro.analytics;

import com.yourco.agro.auth.FarmAccess;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class ReportAccess {
  private final FarmAccess access;

  ReportAccess(FarmAccess access) {
    this.access = access;
  }

  Long userId() {
    return access.userId();
  }

  /** Requires membership of the farm and hides the locations of other farms. A null location covers the whole farm. */
  void require(Long farmId, Long fieldId, Long blockId) {
    access.require(farmId, false);
    boolean foreignField = fieldId != null && !farmId.equals(access.fieldFarm(fieldId));
    boolean foreignBlock = blockId != null && !farmId.equals(access.blockFarm(blockId));
    if (foreignField || foreignBlock) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Resource not found");
  }
}
