package com.yourco.agro.preventive;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

interface PreventiveMeasureAssignmentRepository extends JpaRepository<PreventiveMeasureAssignment, Long> {
  String ASSIGNMENT_VIEW = """
    select new com.yourco.agro.preventive.PreventiveMeasureAssignmentRepository$AssignmentView(
      a.id, f.farm.id, a.templateId, t.code, coalesce(a.templateName, t.name),
      coalesce(a.templateCategory, t.category), coalesce(a.templateInstructions, t.instructions), a.blockId, b.code,
      a.scheduledFor, a.assignedToUserId, assigned.name, a.status, a.completionNotes,
      a.completedAt, a.completedByUserId, completed.name,
      a.createdByUserId, creator.name, a.createdAt, a.updatedAt, a.version)
    from PreventiveMeasureAssignment a
    join PreventiveMeasureTemplate t on t.id = a.templateId
    join Block b on b.id = a.blockId
    join b.field f
    left join AppUser assigned on assigned.id = a.assignedToUserId
    left join AppUser completed on completed.id = a.completedByUserId
    join AppUser creator on creator.id = a.createdByUserId
    """;
  String ORDER = " order by case when a.status = 'COMPLETED' then 1 else 0 end, a.scheduledFor, a.id";

  @Query(ASSIGNMENT_VIEW + " where f.farm.id = :farmId" + ORDER)
  List<AssignmentView> findFarmAssignments(@Param("farmId") Long farmId);

  @Query(ASSIGNMENT_VIEW + " where f.farm.id = :farmId and a.status = :status" + ORDER)
  List<AssignmentView> findFarmAssignmentsByStatus(@Param("farmId") Long farmId, @Param("status") String status);

  @Query(ASSIGNMENT_VIEW + " where a.id = :assignmentId")
  List<AssignmentView> findAssignment(@Param("assignmentId") Long assignmentId);

  @Modifying(flushAutomatically = true)
  @Query("""
    update PreventiveMeasureAssignment a
    set a.status = :status, a.completionNotes = :notes, a.completedAt = :completedAt,
      a.completedByUserId = :completedBy, a.version = a.version + 1, a.updatedAt = instant
    where a.id = :assignmentId and a.version = :version
    """)
  int updateStatus(@Param("assignmentId") Long assignmentId, @Param("version") Long version,
                   @Param("status") String status, @Param("notes") String notes,
                   @Param("completedAt") Instant completedAt, @Param("completedBy") Long completedBy);

  @Modifying(flushAutomatically = true)
  @Query("""
    update PreventiveMeasureAssignment a
    set a.assignedToUserId = :assigneeId, a.version = a.version + 1, a.updatedAt = instant
    where a.id = :assignmentId and a.version = :version and a.status <> 'COMPLETED'
    """)
  int updateAssignee(@Param("assignmentId") Long assignmentId, @Param("version") Long version,
                     @Param("assigneeId") Long assigneeId);

  @Modifying(flushAutomatically = true)
  @Query("""
    update PreventiveMeasureAssignment a
    set a.templateName = :name, a.templateCategory = :category, a.templateInstructions = :instructions
    where a.templateId = :templateId and a.templateInstructions is null
    """)
  int keepTemplateText(@Param("templateId") Long templateId, @Param("name") String name,
                       @Param("category") String category, @Param("instructions") String instructions);

  record AssignmentView(Long id, Long farmId, Long templateId, String templateCode, String templateName,
                        String category, String instructions, Long blockId, String blockCode,
                        LocalDate scheduledFor, Long assignedToUserId, String assignedToName,
                        String status, String completionNotes, Instant completedAt,
                        Long completedByUserId, String completedByName, Long createdByUserId,
                        String creatorName, Instant createdAt, Instant updatedAt, Long version) {}
}
