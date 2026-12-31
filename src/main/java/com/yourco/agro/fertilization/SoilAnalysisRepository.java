package com.yourco.agro.fertilization;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

interface SoilAnalysisRepository extends JpaRepository<SoilAnalysis, Long> {
  // The projection leaves out the PDF report so listing samples does not load every attachment.
  String ANALYSIS_VIEW = """
    select new com.yourco.agro.fertilization.SoilAnalysisRepository$AnalysisView(
      a.id, a.blockId, a.sampledOn, a.details, a.createdBy, a.reportType, a.interpretations, b.crop, b.variety, b.field.farm.id)
    from SoilAnalysis a join Block b on b.id = a.blockId
    """;

  @Query(ANALYSIS_VIEW + " where a.id = :analysisId")
  Optional<AnalysisView> findAnalysis(@Param("analysisId") long analysisId);

  @Query(ANALYSIS_VIEW + """
    where b.field.farm.id = :farmId
    order by a.sampledOn desc, a.id desc
    """)
  List<AnalysisView> findFarmAnalyses(@Param("farmId") long farmId);

  @Query(ANALYSIS_VIEW + " where a.blockId in :blockIds order by a.sampledOn desc, a.id desc")
  List<AnalysisView> findBlockAnalyses(@Param("blockIds") Collection<Long> blockIds);

  @Query(ANALYSIS_VIEW + " where b.field.farm.id = :farmId and a.interpretations is null order by a.id")
  List<AnalysisView> findWithoutSavedInterpretation(@Param("farmId") long farmId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update SoilAnalysis a set a.interpretations = :interpretations
    where a.id = :analysisId and a.interpretations is null
    """)
  int saveInterpretation(@Param("analysisId") long analysisId, @Param("interpretations") String interpretations);

  @Query("select a.report from SoilAnalysis a where a.id = :analysisId")
  byte[] findReport(@Param("analysisId") long analysisId);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
    update SoilAnalysis a set a.report = :report, a.reportType = :reportType
    where a.id = :analysisId and a.reportType is null
    """)
  int attachReport(@Param("analysisId") long analysisId, @Param("report") byte[] report,
    @Param("reportType") String reportType);

  record AnalysisView(Long id, Long blockId, LocalDate sampledOn, String details, Long createdBy,
    String reportType, String interpretations, String crop, String variety, Long farmId) {
  }
}
