package com.yourco.agro.workforce;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

interface WorkforceAttendanceRepository extends JpaRepository<WorkforceAttendance, Long> {
  String ATTENDANCE_VIEW = """
    select new com.yourco.agro.workforce.WorkforceAttendanceRepository$AttendanceView(
      a.id, a.userId, u.name, a.attendanceDate, a.status, a.hours, a.notes, a.version)
    from WorkforceAttendance a join AppUser u on u.id = a.userId
    """;
  String DAY = " where a.farmId = :farmId and a.attendanceDate = :date";
  String ORDER = " order by u.name, a.userId";

  @Query(ATTENDANCE_VIEW + DAY + ORDER)
  List<AttendanceView> findDay(@Param("farmId") Long farmId, @Param("date") LocalDate date);

  @Query(ATTENDANCE_VIEW + DAY + " and a.userId = :userId" + ORDER)
  List<AttendanceView> findUserDay(@Param("farmId") Long farmId, @Param("date") LocalDate date,
                                   @Param("userId") Long userId);

  @Query(ATTENDANCE_VIEW + " where a.id = :attendanceId")
  Optional<AttendanceView> findAttendance(@Param("attendanceId") Long attendanceId);

  @Query("select a.farmId from WorkforceAttendance a where a.id = :attendanceId")
  Optional<Long> findFarmId(@Param("attendanceId") Long attendanceId);

  @Modifying(flushAutomatically = true)
  @Query("""
    update WorkforceAttendance a set a.status = :status, a.hours = :hours, a.notes = :notes, a.updatedBy = :updatedBy,
      a.updatedAt = instant, a.version = a.version + 1
    where a.id = :attendanceId and a.version = :version
    """)
  int updateAttendance(@Param("attendanceId") Long attendanceId, @Param("version") Integer version,
                       @Param("status") String status, @Param("hours") BigDecimal hours, @Param("notes") String notes,
                       @Param("updatedBy") Long updatedBy);

  record AttendanceView(Long id, Long userId, String userName, LocalDate date, String status, BigDecimal hours,
                        String notes, Integer version) {
    WorkforceDtos.Attendance toAttendance() {
      return new WorkforceDtos.Attendance(id, userId, userName, date, WorkforceDtos.AttendanceStatus.valueOf(status),
        hours, notes, version);
    }
  }
}
