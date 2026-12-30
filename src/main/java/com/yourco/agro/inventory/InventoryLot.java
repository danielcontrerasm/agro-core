package com.yourco.agro.inventory;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "inventory_lot")
@DynamicInsert
public class InventoryLot {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "farm_id", nullable = false)
  private Long farmId;

  @Column(name = "product_id", nullable = false)
  private Long productId;

  @Column(name = "code", nullable = false, length = 80)
  private String code;

  @Column(name = "expires_on")
  private LocalDate expiresOn;

  @Column(name = "balance", nullable = false, precision = 19, scale = 6)
  private BigDecimal balance = new BigDecimal("0");

  @Column(name = "unit_cost_cop", precision = 14, scale = 2)
  private BigDecimal unitCostCop;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getFarmId() { return farmId; }
  public void setFarmId(Long farmId) { this.farmId = farmId; }

  public Long getProductId() { return productId; }
  public void setProductId(Long productId) { this.productId = productId; }

  public String getCode() { return code; }
  public void setCode(String code) { this.code = code; }

  public LocalDate getExpiresOn() { return expiresOn; }
  public void setExpiresOn(LocalDate expiresOn) { this.expiresOn = expiresOn; }

  public BigDecimal getBalance() { return balance; }
  public void setBalance(BigDecimal balance) { this.balance = balance; }

  public BigDecimal getUnitCostCop() { return unitCostCop; }
  public void setUnitCostCop(BigDecimal unitCostCop) { this.unitCostCop = unitCostCop; }
}
