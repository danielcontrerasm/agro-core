package com.yourco.agro.fertilization;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "soil_analysis")
@DynamicInsert
public class SoilAnalysis {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "id", nullable = false)
  private Long id;

  @Column(name = "block_id", nullable = false)
  private Long blockId;

  @Column(name = "sampled_on", nullable = false)
  private LocalDate sampledOn;

  @Column(name = "details", nullable = false)
  private String details;

  @Column(name = "interpretations")
  private String interpretations;

  @Column(name = "created_by", nullable = false)
  private Long createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "report")
  private byte[] report;

  @Column(name = "report_type", length = 30)
  private String reportType;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }

  public Long getBlockId() { return blockId; }
  public void setBlockId(Long blockId) { this.blockId = blockId; }

  public LocalDate getSampledOn() { return sampledOn; }
  public void setSampledOn(LocalDate sampledOn) { this.sampledOn = sampledOn; }

  public String getDetails() { return details; }
  public void setDetails(String details) { this.details = details; }

  public String getInterpretations() { return interpretations; }
  public void setInterpretations(String interpretations) { this.interpretations = interpretations; }

  public Long getCreatedBy() { return createdBy; }
  public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

  public Instant getCreatedAt() { return createdAt; }
  public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

  public byte[] getReport() { return report; }
  public void setReport(byte[] report) { this.report = report; }

  public String getReportType() { return reportType; }
  public void setReportType(String reportType) { this.reportType = reportType; }
}
