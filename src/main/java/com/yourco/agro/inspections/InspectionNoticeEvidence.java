package com.yourco.agro.inspections;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.Objects;
import org.hibernate.annotations.DynamicInsert;

@Entity
@Table(name = "inspection_notice_evidence")
@DynamicInsert
@IdClass(InspectionNoticeEvidence.Key.class)
public class InspectionNoticeEvidence {
  @Id
  @Column(name = "notice_id", nullable = false)
  private Long noticeId;

  @Id
  @Column(name = "position", nullable = false)
  private Integer position;

  @Column(name = "inspection_id", nullable = false)
  private Long inspectionId;

  @Column(name = "photo_id", length = 36)
  private String photoId;

  @Column(name = "evidence_id")
  private Long evidenceId;

  @Column(name = "result_id")
  private Long resultId;

  @Column(name = "label", nullable = false)
  private String label;

  public Long getNoticeId() { return noticeId; }
  public void setNoticeId(Long noticeId) { this.noticeId = noticeId; }

  public Integer getPosition() { return position; }
  public void setPosition(Integer position) { this.position = position; }

  public Long getInspectionId() { return inspectionId; }
  public void setInspectionId(Long inspectionId) { this.inspectionId = inspectionId; }

  public String getPhotoId() { return photoId; }
  public void setPhotoId(String photoId) { this.photoId = photoId; }

  public Long getEvidenceId() { return evidenceId; }
  public void setEvidenceId(Long evidenceId) { this.evidenceId = evidenceId; }

  public Long getResultId() { return resultId; }
  public void setResultId(Long resultId) { this.resultId = resultId; }

  public String getLabel() { return label; }
  public void setLabel(String label) { this.label = label; }

  public static class Key implements Serializable {
    private Long noticeId;
    private Integer position;

    protected Key() {
    }

    public Key(Long noticeId, Integer position) {
      this.noticeId = noticeId;
      this.position = position;
    }

    public Long getNoticeId() { return noticeId; }
    public Integer getPosition() { return position; }

    @Override
    public boolean equals(Object other) {
      return other instanceof Key key && Objects.equals(noticeId, key.noticeId) && Objects.equals(position, key.position);
    }

    @Override
    public int hashCode() {
      return Objects.hash(noticeId, position);
    }
  }
}
