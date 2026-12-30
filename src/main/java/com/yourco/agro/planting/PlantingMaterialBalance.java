package com.yourco.agro.planting;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import org.hibernate.annotations.Immutable;

/** Read-only mapping of the {@code planting_material_balance} view, the single definition of lot stock. */
@Entity
@Immutable
@Table(name = "planting_material_balance")
public class PlantingMaterialBalance {
  @Id
  @Column(name = "material_lot_id")
  private Long materialLotId;

  @Column(name = "quantity_accepted")
  private BigDecimal quantityAccepted;

  // The view sums BIGINT values, which PostgreSQL returns as NUMERIC.
  @Column(name = "quantity_consumed")
  private BigDecimal quantityConsumed;

  @Column(name = "quantity_reserved")
  private BigDecimal quantityReserved;

  protected PlantingMaterialBalance() {}

  public Long getMaterialLotId() { return materialLotId; }

  public BigDecimal getQuantityAccepted() { return quantityAccepted; }

  public BigDecimal getQuantityConsumed() { return quantityConsumed; }

  public BigDecimal getQuantityReserved() { return quantityReserved; }
}
