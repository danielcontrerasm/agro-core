package com.yourco.agro.inspections;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "inspection_treatment_followup")
@DynamicInsert
public class InspectionTreatmentFollowup {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "inspection_id", nullable = false)
  private Long inspectionId;

  @Column(name = "request_id")
  private UUID requestId;

  @Column(name = "description", nullable = false)
  private String description;

  @Column(name = "product", length = 250)
  private String product;

  @Column(name = "authorized_by_user_id", nullable = false)
  private Long authorizedByUserId;

  @Column(name = "authorized_at", nullable = false)
  private Instant authorizedAt;

  @Column(name = "treatment_id")
  private Long treatmentId;

  @Column(name = "product_lot", length = 80)
  private String productLot;

  @Column(name = "verified_by_user_id")
  private Long verifiedByUserId;

  @Column(name = "verified_at")
  private Instant verifiedAt;

  @Column(name = "outcome", length = 20)
  private String outcome;

  @Column(name = "verification_notes")
  private String verificationNotes;

  @Column(name = "version", nullable = false)
  private Long version = 0L;

  @Column(name = "inventory_product_id")
  private Long inventoryProductId;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getInspectionId() { return inspectionId; }
  public void setInspectionId(Long inspectionId) { this.inspectionId = inspectionId; }

  public UUID getRequestId() { return requestId; }
  public void setRequestId(UUID requestId) { this.requestId = requestId; }

  public String getDescription() { return description; }
  public void setDescription(String description) { this.description = description; }

  public String getProduct() { return product; }
  public void setProduct(String product) { this.product = product; }

  public Long getAuthorizedByUserId() { return authorizedByUserId; }
  public void setAuthorizedByUserId(Long authorizedByUserId) { this.authorizedByUserId = authorizedByUserId; }

  public Instant getAuthorizedAt() { return authorizedAt; }
  public void setAuthorizedAt(Instant authorizedAt) { this.authorizedAt = authorizedAt; }

  public Long getTreatmentId() { return treatmentId; }
  public void setTreatmentId(Long treatmentId) { this.treatmentId = treatmentId; }

  public String getProductLot() { return productLot; }
  public void setProductLot(String productLot) { this.productLot = productLot; }

  public Long getVerifiedByUserId() { return verifiedByUserId; }
  public void setVerifiedByUserId(Long verifiedByUserId) { this.verifiedByUserId = verifiedByUserId; }

  public Instant getVerifiedAt() { return verifiedAt; }
  public void setVerifiedAt(Instant verifiedAt) { this.verifiedAt = verifiedAt; }

  public String getOutcome() { return outcome; }
  public void setOutcome(String outcome) { this.outcome = outcome; }

  public String getVerificationNotes() { return verificationNotes; }
  public void setVerificationNotes(String verificationNotes) { this.verificationNotes = verificationNotes; }

  public Long getVersion() { return version; }
  public void setVersion(Long version) { this.version = version; }

  public Long getInventoryProductId() { return inventoryProductId; }
  public void setInventoryProductId(Long inventoryProductId) { this.inventoryProductId = inventoryProductId; }
}
