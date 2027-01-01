package com.yourco.agro.fertilization;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.auth.FarmMembershipRepository;
import com.yourco.agro.catalog.CropCatalogChangeRepository;
import com.yourco.agro.catalog.CropNames;
import com.yourco.agro.events.entity.EventType;
import com.yourco.agro.events.entity.FieldEvent;
import com.yourco.agro.farm.FarmBusinessDate;
import com.yourco.agro.finances.FinanceDtos;
import com.yourco.agro.finances.FinanceService;
import com.yourco.agro.fertilization.FertilizationApplicationRepository.ApplicationView;
import com.yourco.agro.fertilization.FertilizationApplicationRepository.PlanQuantity;
import com.yourco.agro.fertilization.FertilizationFollowupRepository.FollowupView;
import com.yourco.agro.fertilization.FertilizationFollowupRepository.PlanFollowup;
import com.yourco.agro.fertilization.FertilizationPlanRepository.PlanView;
import com.yourco.agro.fertilization.FertilizerProductRepository.ProductView;
import com.yourco.agro.fertilization.NutrientAnalysisReviewRepository.ReviewView;
import com.yourco.agro.fertilization.NutrientReferenceProfileRepository.ProfileRangeView;
import com.yourco.agro.fertilization.SoilAnalysisRepository.AnalysisView;
import com.yourco.agro.inventory.InventoryDtos;
import com.yourco.agro.inventory.InventoryService;
import com.yourco.agro.tasks.TaskDtos;
import com.yourco.agro.tasks.TaskService;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.yourco.agro.fertilization.FertilizationDtos.*;

@Service
public class FertilizationService {
    private record ApplicationDetails(Instant occurredAt, BigDecimal quantity, BigDecimal coverage,
                                      String method, String lot, String notes,
                                      @JsonInclude(JsonInclude.Include.NON_NULL) CoveragePolygon coverageGeometry) {
        private ApplicationDetails withQuantity(BigDecimal correctedQuantity) {
            return new ApplicationDetails(occurredAt, correctedQuantity, coverage, method, lot, notes, coverageGeometry);
        }
    }

    private final SoilAnalysisRepository analyses;
    private final FertilizationPlanRepository plans;
    private final FertilizationPlanTaskRepository planTasks;
    private final FertilizationApplicationRepository applications;
    private final FertilizationApplicationCorrectionRepository corrections;
    private final FertilizationFollowupRepository followups;
    private final FertilizerProductRepository products;
    private final NutrientReferenceProfileRepository profiles;
    private final NutrientReferenceRangeRepository ranges;
    private final NutrientAnalysisReviewRepository reviews;
    private final FertilizationTaskRepository farmTasks;
    private final FertilizationScopeRepository scopes;
    private final FertilizationEventRepository events;
    private final FarmMembershipRepository memberships;
    private final FarmAccess access;
    private final TaskService tasks;
    private final InventoryService inventory;
    private final FinanceService finance;
    private final FertilizationCoverageService coverage;
    private final FertilizationOccurrenceService occurrences;
    private final CropCatalogChangeRepository cropChanges;
    private final ObjectMapper json;

    public FertilizationService(SoilAnalysisRepository analyses, FertilizationPlanRepository plans,
                                FertilizationPlanTaskRepository planTasks, FertilizationApplicationRepository applications,
                                FertilizationApplicationCorrectionRepository corrections,
                                FertilizationFollowupRepository followups, FertilizerProductRepository products,
                                NutrientReferenceProfileRepository profiles, NutrientReferenceRangeRepository ranges,
                                NutrientAnalysisReviewRepository reviews, FertilizationTaskRepository farmTasks,
                                FertilizationScopeRepository scopes, FertilizationEventRepository events,
                                FarmMembershipRepository memberships, FarmAccess access, TaskService tasks,
                                InventoryService inventory, FinanceService finance, FertilizationCoverageService coverage,
                                FertilizationOccurrenceService occurrences, CropCatalogChangeRepository cropChanges,
                                ObjectMapper json) {
        this.analyses = analyses;
        this.plans = plans;
        this.planTasks = planTasks;
        this.applications = applications;
        this.corrections = corrections;
        this.followups = followups;
        this.products = products;
        this.profiles = profiles;
        this.ranges = ranges;
        this.reviews = reviews;
        this.farmTasks = farmTasks;
        this.scopes = scopes;
        this.events = events;
        this.memberships = memberships;
        this.access = access;
        this.tasks = tasks;
        this.inventory = inventory;
        this.finance = finance;
        this.coverage = coverage;
        this.occurrences = occurrences;
        this.cropChanges = cropChanges;
        this.json = json;
    }

    private ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private String encode(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private Map<String, Object> decode(String value) {
        try {
            return json.readValue(value, new TypeReference<LinkedHashMap<String, Object>>() {
            });
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private List<Map<String, Object>> decodeList(String value) {
        try {
            return json.readValue(value, new TypeReference<List<Map<String, Object>>>() {
            });
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private AnalysisView analysisRow(long id) {
        var row = analyses.findAnalysis(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Análisis no encontrado"));
        access.require(access.blockFarm(row.blockId()), false);
        return row;
    }

    private PlanView planRow(long id, boolean manage, boolean lock) {
        var row = plans.findPlan(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Registro no encontrado"));
        access.require(access.blockFarm(row.blockId()), manage);
        if (lock) return plans.lockPlan(id).orElseThrow();
        return row;
    }

    private Map<String, Object> presentAnalysis(AnalysisView row) {
        return presentAnalyses(List.of(row), row.farmId()).get(0);
    }

    private List<Map<String, Object>> presentAnalyses(List<AnalysisView> rows, long farmId) {
        boolean needsRanges = rows.stream().anyMatch(row -> row.interpretations() == null);
        return presentAnalyses(rows, needsRanges ? findReferences(farmId) : References.NONE);
    }

    private List<Map<String, Object>> presentAnalyses(List<AnalysisView> rows, References references) {
        var reviewByAnalysis = reviews.findReviews(rows.stream().map(AnalysisView::id).toList()).stream()
                .collect(Collectors.toMap(ReviewView::analysisId, Function.identity()));
        return rows.stream().map(row -> {
            var result = decode(row.details());
            result.put("id", row.id());
            result.put("createdBy", row.createdBy());
            result.put("hasReport", row.reportType() != null);
            result.put("interpretations", row.interpretations() == null
                    ? interpret(row, references).results() : decodeList(row.interpretations()));
            result.put("review", presentReview(reviewByAnalysis.get(row.id())));
            return result;
        }).toList();
    }

    private Map<String, Object> presentPlan(PlanView row) {
        return presentPlans(List.of(row)).get(0);
    }

    private List<Map<String, Object>> presentPlans(List<PlanView> rows) {
        var planIds = rows.stream().map(PlanView::id).toList();
        var approvedRecurringIds = rows.stream().filter(row -> !"NONE".equals(row.recurrence()) && "APPROVED".equals(row.status()))
                .map(PlanView::id).collect(Collectors.toSet());
        var appliedByPlan = applications.sumQuantities(planIds).stream()
                .collect(Collectors.toMap(PlanQuantity::planId, PlanQuantity::quantity));
        var occurrencesByPlan = occurrences.listOccurrences(planIds, approvedRecurringIds);
        var followupsByPlan = followups.findPlanFollowups(planIds).stream()
                .collect(Collectors.groupingBy(PlanFollowup::planId, Collectors.mapping(PlanFollowup::view, Collectors.toList())));
        return rows.stream().map(row -> presentPlan(row, appliedByPlan.getOrDefault(row.id(), BigDecimal.ZERO),
                occurrencesByPlan.getOrDefault(row.id(), List.of()), followupsByPlan.getOrDefault(row.id(), List.of()))).toList();
    }

    private Map<String, Object> presentPlan(PlanView row, BigDecimal appliedQuantity, List<Occurrence> planOccurrences,
                                            List<FollowupView> planFollowups) {
        var result = decode(row.details());
        // Dates and instants are published as ISO text, as the plan contract has always done.
        result.put("id", row.id());
        result.put("status", row.status());
        result.put("version", row.version());
        result.put("taskId", row.taskId());
        result.put("totalQuantity", row.totalQuantity());
        result.put("createdBy", row.createdBy());
        result.put("approvedBy", row.approvedBy());
        result.put("approvedAt", Objects.toString(row.approvedAt(), null));
        result.put("decisionReason", row.decisionReason());
        result.put("productId", row.productId());
        result.put("recurrence", row.recurrence());
        result.put("recurrenceUntil", Objects.toString(row.recurrenceUntil(), null));
        result.put("inventoryProductId", row.inventoryProductId());
        result.put("appliedQuantity", appliedQuantity);
        boolean recurring = !"NONE".equals(row.recurrence());
        result.put("tasks", planOccurrences);
        BigDecimal totalQuantity = row.totalQuantity();
        if (recurring && !planOccurrences.isEmpty()) {
            totalQuantity = totalQuantity.multiply(BigDecimal.valueOf(planOccurrences.size()));
        }
        var canceledQuantity = planOccurrences.stream().map(Occurrence::canceledQuantity).reduce(BigDecimal.ZERO, BigDecimal::add);
        result.put("totalQuantity", totalQuantity);
        result.put("canceledQuantity", canceledQuantity);
        result.put("pendingQuantity", totalQuantity.subtract(appliedQuantity).subtract(canceledQuantity).max(BigDecimal.ZERO));
        result.put("canceledBy", row.canceledBy());
        result.put("canceledAt", row.canceledAt());
        result.put("followups", planFollowups);
        return result;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Map<String, Object> list(long farmId) {
        access.require(farmId, false);
        var farmAnalyses = presentAnalyses(analyses.findFarmAnalyses(farmId), farmId);
        var farmPlans = presentPlans(plans.findFarmPlans(farmId));
        boolean includeFinance = canReadFinance(farmId);
        var farmApplications = presentApplications(applications.findFarmApplications(farmId), includeFinance);
        return Map.of("analyses", farmAnalyses, "plans", farmPlans, "applications", farmApplications);
    }

    private boolean canReadFinance(long farmId) {
        return memberships.findRole(farmId, access.userId()).filter("ADMIN"::equals).isPresent();
    }

    private Map<String, Object> presentApplication(ApplicationView row, boolean includeFinance) {
        return presentApplications(List.of(row), includeFinance).get(0);
    }

    private List<Map<String, Object>> presentApplications(List<ApplicationView> rows, boolean includeFinance) {
        var correctionsByApplication = corrections.findByApplicationIdInOrderByIdDesc(rows.stream().map(ApplicationView::id).toList())
                .stream().collect(Collectors.groupingBy(FertilizationApplicationCorrection::getApplicationId));
        return rows.stream().map(row -> {
            var result = presentApplicationRecord(row, includeFinance);
            result.put("version", row.version());
            result.put("corrections", correctionsByApplication.getOrDefault(row.id(), List.of()).stream()
                    .map(correction -> presentCorrection(correction, includeFinance)).toList());
            return result;
        }).toList();
    }

    private static ApplicationCorrection presentCorrection(FertilizationApplicationCorrection correction, boolean includeFinance) {
        return new ApplicationCorrection(correction.getId(), correction.getPreviousQuantity(), correction.getQuantity(),
                correction.getReason(), correction.getCorrectedBy(), correction.getCorrectedAt(), correction.getInventoryMovementId(),
                includeFinance ? correction.getPreviousCostCop() : null, includeFinance ? correction.getCostCop() : null);
    }

    private Map<String, Object> presentApplicationRecord(ApplicationView row, boolean includeFinance) {
        var result = decode(row.details());
        result.put("id", row.id());
        result.put("planId", row.planId());
        result.put("taskId", row.taskId());
        result.put("eventId", row.eventId());
        result.put("createdBy", row.createdBy());
        if (row.operationId() != null) {
            result.put("operationId", row.operationId());
            result.put("inventoryLotId", row.inventoryLotId());
            result.put("inventoryMovementId", row.inventoryMovementId());
            if (includeFinance) {
                result.put("financialEntryId", row.financialEntryId());
                result.put("costCop", row.costCop());
            }
        }
        return result;
    }

    public List<Map<String, Object>> profiles(long farmId, boolean includeInactive) {
        access.require(farmId, false);
        var farmRanges = includeInactive ? profiles.findRanges(farmId) : profiles.findActiveRanges(farmId);
        return farmRanges.stream()
                .collect(Collectors.groupingBy(ProfileRangeView::id, LinkedHashMap::new, Collectors.toList()))
                .values().stream().map(this::presentProfile).toList();
    }

    public List<Map<String, Object>> products(long farmId, boolean includeInactive) {
        access.require(farmId, false);
        var farmProducts = includeInactive ? products.findProducts(farmId) : products.findActiveProducts(farmId);
        return farmProducts.stream().map(this::presentProduct).toList();
    }

    @Transactional
    public Map<String, Object> createProduct(Product request) {
        access.requireAgronomic(request.farmId());
        var product = new FertilizerProduct();
        product.setFarmId(request.farmId());
        product.setCode(request.code().trim());
        product.setName(request.name().trim());
        product.setComposition(request.composition().trim());
        product.setDefaultDoseUnit(request.defaultDoseUnit().name());
        product.setNotes(request.notes());
        product.setCreatedBy(access.userId());
        // Leaves created_at to the database default, which the response reads back.
        product.setCreatedAt(null);
        try {
            return product(products.saveAndFlush(product).getId());
        } catch (DataIntegrityViolationException exception) {
            throw productCodeFailure(exception);
        }
    }

    /** Plans keep the name, composition and unit they were created with. */
    @Transactional
    public Map<String, Object> updateProduct(long id, ProductUpdate request) {
        requireCatalogProduct(id);
        int updated;
        try {
            updated = products.updateProduct(id, request.revision(), request.code().trim(), request.name().trim(),
                    request.composition().trim(), request.defaultDoseUnit().name(), request.notes(), access.userId());
        } catch (DataIntegrityViolationException exception) {
            throw productCodeFailure(exception);
        }
        if (updated == 0) throw staleCatalog();
        return product(id);
    }

    @Transactional
    public Map<String, Object> setProductActive(long id, long revision, boolean active) {
        requireCatalogProduct(id);
        if (products.updateActive(id, revision, active, access.userId()) == 0) throw staleCatalog();
        return product(id);
    }

    private void requireCatalogProduct(long id) {
        var product = products.findProduct(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Producto fertilizante no encontrado"));
        access.requireAgronomic(product.farmId());
    }

    private static RuntimeException productCodeFailure(DataIntegrityViolationException exception) {
        return isUniqueViolation(exception)
                ? new ResponseStatusException(HttpStatus.CONFLICT, "El código del producto ya existe en la finca")
                : exception;
    }

    private static ResponseStatusException staleCatalog() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "El registro cambió. Actualiza la página antes de guardarlo de nuevo.");
    }

    private static boolean isUniqueViolation(DataIntegrityViolationException exception) {
        return exception.getCause() instanceof ConstraintViolationException constraint
                && "23505".equals(constraint.getSQLState());
    }

    private Map<String, Object> product(long id) {
        var row = products.findProduct(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Producto fertilizante no encontrado"));
        return presentProduct(row);
    }

    private Map<String, Object> presentProduct(ProductView row) {
        var result = new LinkedHashMap<String, Object>();
        result.put("id", row.id());
        result.put("farmId", row.farmId());
        result.put("code", row.code());
        result.put("name", row.name());
        result.put("composition", row.composition());
        result.put("defaultDoseUnit", row.defaultDoseUnit());
        result.put("notes", row.notes());
        result.put("active", row.active());
        result.put("createdBy", row.createdBy());
        result.put("createdAt", row.createdAt());
        result.put("revision", row.revision());
        result.put("updatedBy", row.updatedBy());
        result.put("updatedAt", row.updatedAt());
        return result;
    }

    private ProductView productForPlan(Long productId, long farmId) {
        if (productId == null) return null;
        return products.findActiveFarmProduct(productId, farmId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Producto fertilizante no encontrado en la finca"));
    }

    private Recurrence recurrence(Plan plan) {
        return plan.recurrence() == null ? Recurrence.NONE : plan.recurrence();
    }

    @Transactional
    public Map<String, Object> createProfile(Profile request) {
        access.requireAgronomic(request.farmId());
        validateRanges(request.ranges());
        // Readings already obtained with earlier profiles stay as they are.
        saveInterpretations(request.farmId());
        var profile = new NutrientReferenceProfile();
        profile.setFarmId(request.farmId());
        profile.setName(request.name());
        profile.setCrop(request.crop());
        profile.setVariety(request.variety());
        profile.setSampleType(request.sampleType().name());
        profile.setVersion(request.version());
        profile.setSource(request.source());
        profile.setCreatedBy(access.userId());
        long id = profiles.saveAndFlush(profile).getId();
        saveRanges(id, request.ranges());
        saveInterpretations(request.farmId());
        return profile(id);
    }

    /**
     * Saved readings keep the range they used. A change that affects how samples are read needs its own version
     * label, so a reading and the current profile never show different content under the same version.
     */
    @Transactional
    public Map<String, Object> updateProfile(long id, ProfileUpdate request) {
        var current = requireReferenceProfile(id);
        long farmId = current.get(0).farmId();
        validateRanges(request.ranges());
        if (current.get(0).version().equals(request.version()) && changesReading(current, request)) {
            throw bad("Indica una versión nueva del perfil para cambiar su cultivo, variedad, tipo de muestra, fuente o rangos");
        }
        saveInterpretations(farmId);
        int updated = profiles.updateProfile(id, request.revision(), request.name(), request.crop(), request.variety(),
                request.sampleType().name(), request.version(), request.source(), access.userId());
        if (updated == 0) throw staleCatalog();
        ranges.deleteProfileRanges(id);
        saveRanges(id, request.ranges());
        saveInterpretations(farmId);
        return profile(id);
    }

    @Transactional
    public Map<String, Object> setProfileActive(long id, long revision, boolean active) {
        long farmId = requireReferenceProfile(id).get(0).farmId();
        saveInterpretations(farmId);
        if (profiles.updateActive(id, revision, active, access.userId()) == 0) throw staleCatalog();
        saveInterpretations(farmId);
        return profile(id);
    }

    private List<ProfileRangeView> requireReferenceProfile(long id) {
        var rows = profiles.findProfileRanges(id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Perfil nutricional no encontrado");
        access.requireAgronomic(rows.get(0).farmId());
        return rows;
    }

    private static boolean changesReading(List<ProfileRangeView> current, ProfileUpdate request) {
        var saved = current.get(0);
        boolean sameSample = saved.crop().equals(request.crop()) && Objects.equals(saved.variety(), request.variety())
                && saved.sampleType().equals(request.sampleType().name()) && saved.source().equals(request.source());
        return !sameSample || current.size() != request.ranges().size()
                || !request.ranges().stream().allMatch(range -> current.stream().anyMatch(row -> isSameRange(row, range)));
    }

    private static boolean isSameRange(ProfileRangeView saved, Range range) {
        return saved.nutrient().equals(range.nutrient().name()) && saved.unit().equals(range.unit().name())
                && isSameMethod(saved.method(), range.method())
                && saved.lowerBound().compareTo(range.lowerBound()) == 0
                && saved.upperBound().compareTo(range.upperBound()) == 0;
    }

    private void saveRanges(long id, List<Range> profileRanges) {
        for (var range : profileRanges) {
            var referenceRange = new NutrientReferenceRange();
            referenceRange.setProfileId(id);
            referenceRange.setNutrient(range.nutrient().name());
            referenceRange.setUnit(range.unit().name());
            referenceRange.setMethod(range.method().strip());
            referenceRange.setLowerBound(range.lowerBound());
            referenceRange.setUpperBound(range.upperBound());
            ranges.save(referenceRange);
        }
        ranges.flush();
    }

    private void validateRanges(List<Range> profileRanges) {
        var nutrients = new HashSet<Nutrient>();
        for (var range : profileRanges) {
            if (!nutrients.add(range.nutrient())) throw bad("No repitas un nutriente en el perfil");
            validateRange(range);
        }
    }

    private void validateRange(Range range) {
        if (range.lowerBound().compareTo(range.upperBound()) >= 0)
            throw bad("El límite inferior debe ser menor que el superior");
        if ((range.nutrient() == Nutrient.PH) != (range.unit() == Unit.PH))
            throw bad("Unidad de pH incorrecta en el perfil");
        if (range.nutrient() == Nutrient.PH && range.upperBound().compareTo(BigDecimal.valueOf(14)) > 0)
            throw bad("pH debe estar entre 0 y 14");
        if (range.unit() == Unit.PERCENT && range.upperBound().compareTo(BigDecimal.valueOf(100)) > 0)
            throw bad("Porcentaje fuera de rango");
    }

    private Map<String, Object> profile(long id) {
        var rows = profiles.findProfileRanges(id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Perfil nutricional no encontrado");
        return presentProfile(rows);
    }

    private Map<String, Object> presentProfile(List<ProfileRangeView> rows) {
        var first = rows.get(0);
        var result = new LinkedHashMap<String, Object>();
        result.put("id", first.id());
        result.put("farmId", first.farmId());
        result.put("name", first.name());
        result.put("crop", first.crop());
        result.put("variety", first.variety());
        result.put("sampleType", first.sampleType());
        result.put("version", first.version());
        result.put("source", first.source());
        result.put("active", first.active());
        result.put("revision", first.revision());
        result.put("ranges", rows.stream().map(row -> {
            var range = new LinkedHashMap<String, Object>();
            range.put("nutrient", row.nutrient());
            range.put("unit", row.unit());
            range.put("method", row.method());
            range.put("lowerBound", row.lowerBound());
            range.put("upperBound", row.upperBound());
            return range;
        }).toList());
        return result;
    }

    @Transactional
    public Map<String, Object> review(long id, Review request) {
        var sample = analysisRow(id);
        access.requireAgronomic(access.blockFarm(sample.blockId()));
        if (reviews.updateReview(id, request.decision().name(), request.notes(), access.userId()) == 0) {
            reviews.insertReview(id, request.decision().name(), request.notes(), access.userId());
        }
        return presentReview(reviews.findReviews(List.of(id)).get(0));
    }

    private Map<String, Object> presentReview(ReviewView row) {
        if (row == null) return null;
        var result = new LinkedHashMap<String, Object>();
        result.put("decision", row.decision());
        result.put("notes", row.notes());
        result.put("reviewedBy", row.reviewedBy());
        result.put("reviewedAt", row.reviewedAt());
        return result;
    }

    private record Interpretation(boolean applied, List<Map<String, Object>> results) {
    }

    private record References(List<ProfileRangeView> ranges, CropNames names) {
        private static final References NONE = new References(List.of(), new CropNames(List.of()));
    }

    private References findReferences(long farmId) {
        return new References(profiles.findActiveRanges(farmId), new CropNames(cropChanges.findRenames(farmId)));
    }

    /** Keeps the current reading of every analysis that a profile can interpret and that has none saved. */
    private void saveInterpretations(long farmId) {
        var pending = analyses.findWithoutSavedInterpretation(farmId);
        if (pending.isEmpty()) return;
        var references = findReferences(farmId);
        for (var row : pending) {
            var interpretation = interpret(row, references);
            if (interpretation.applied()) analyses.saveInterpretation(row.id(), encode(interpretation.results()));
        }
    }

    @SuppressWarnings("unchecked")
    private Interpretation interpret(AnalysisView row, References references) {
        var analysis = decode(row.details());
        var results = (List<Map<String, Object>>) analysis.get("results");
        var selected = selectProfile(row, analysis.get("sampleType"), results, references);
        boolean applied = results.stream().anyMatch(item -> findRange(selected, item).isPresent());
        return new Interpretation(applied, results.stream().map(item -> interpretResult(item, selected)).toList());
    }

    /**
     * The profile that applies to a sample: one for the exact variety before a crop-wide one, then the newest.
     * A profile with an earlier name of the crop or variety goes after one with the name of the block.
     * A profile whose methods match no result gives way to one that can interpret the sample.
     */
    private List<ProfileRangeView> selectProfile(AnalysisView row, Object sampleType, List<Map<String, Object>> results,
                                                 References references) {
        var names = references.names();
        var candidates = references.ranges().stream()
                .filter(range -> names.isSameCrop(range.crop(), row.crop()) && range.sampleType().equals(sampleType)
                        && (range.variety() == null || names.isSameVariety(row.crop(), range.variety(), row.variety())))
                .collect(Collectors.groupingBy(ProfileRangeView::id, LinkedHashMap::new, Collectors.toList()))
                .values().stream().sorted(Comparator
                        .comparing((List<ProfileRangeView> profile) -> profile.get(0).variety() == null)
                        .thenComparing(profile -> !hasCurrentNames(profile.get(0), row))).toList();
        return candidates.stream()
                .filter(profile -> results.stream().anyMatch(item -> findRange(profile, item).isPresent()))
                .findFirst().orElse(candidates.isEmpty() ? List.of() : candidates.get(0));
    }

    private static boolean hasCurrentNames(ProfileRangeView range, AnalysisView row) {
        return range.crop().equalsIgnoreCase(row.crop())
                && (range.variety() == null || range.variety().equalsIgnoreCase(row.variety()));
    }

    private static Optional<ProfileRangeView> findRange(List<ProfileRangeView> profile, Map<String, Object> item) {
        return profile.stream().filter(range -> range.nutrient().equals(item.get("nutrient")) && range.unit().equals(item.get("unit"))
                && isSameMethod(range.method(), item.get("method"))).findFirst();
    }

    private static boolean isSameMethod(String rangeMethod, Object resultMethod) {
        return rangeMethod != null && resultMethod != null
                && normalizeMethod(rangeMethod).equalsIgnoreCase(normalizeMethod(resultMethod.toString()));
    }

    private static String normalizeMethod(String method) {
        return method.strip().replaceAll("\\s+", " ");
    }

    private Map<String, Object> interpretResult(Map<String, Object> item, List<ProfileRangeView> selected) {
        var interpretation = new LinkedHashMap<String, Object>();
        interpretation.put("nutrient", item.get("nutrient"));
        interpretation.put("value", item.get("value"));
        interpretation.put("unit", item.get("unit"));
        var range = findRange(selected, item).orElse(null);
        String status = "UNKNOWN";
        String reason;
        if (range == null)
            reason = selected.isEmpty() ? "No hay un perfil activo compatible con este cultivo y tipo de muestra." : "No hay un rango compatible para este nutriente, unidad y método de laboratorio.";
        else {
            var value = new BigDecimal(item.get("value").toString());
            var lower = range.lowerBound();
            var upper = range.upperBound();
            status = value.compareTo(lower) < 0 ? "LOW" : value.compareTo(upper) > 0 ? "HIGH" : "ADEQUATE";
            reason = "Rango de referencia: " + lower + "–" + upper + " " + range.unit() + " (" + range.method() + "). Requiere revisión técnica.";
            interpretation.put("profileId", range.id());
            interpretation.put("profileName", range.name());
            interpretation.put("profileVersion", range.version());
            interpretation.put("source", range.source());
        }
        String label = "UNKNOWN".equals(status) ? "Sin interpretar" : "PH".equals(item.get("nutrient")) ? "LOW".equals(status) ? "pH ácido" : "HIGH".equals(status) ? "pH alcalino" : "pH en rango" : "LOW".equals(status) ? "Bajo" : "HIGH".equals(status) ? "Alto" : "En rango";
        interpretation.put("status", status);
        interpretation.put("label", label);
        interpretation.put("requiresTechnicalReview", true);
        interpretation.put("reason", reason);
        return interpretation;
    }

    @Transactional
    public Map<String, Object> createAnalysis(Analysis request) {
        access.require(access.blockFarm(request.blockId()), false);
        if ((request.latitude() == null) != (request.longitude() == null))
            throw bad("Indica ambas coordenadas o ninguna");
        var nutrients = new HashSet<Nutrient>();
        for (var result : request.results()) {
            if (!nutrients.add(result.nutrient())) throw bad("No repitas un nutriente en la muestra");
            if ((result.nutrient() == Nutrient.PH) != (result.unit() == Unit.PH)) throw bad("Unidad de pH incorrecta");
            if (result.nutrient() == Nutrient.PH && result.value().compareTo(BigDecimal.valueOf(14)) > 0)
                throw bad("pH debe estar entre 0 y 14");
            if (result.unit() == Unit.PERCENT && result.value().compareTo(BigDecimal.valueOf(100)) > 0)
                throw bad("Porcentaje fuera de rango");
        }
        var analysis = new SoilAnalysis();
        analysis.setBlockId(request.blockId());
        analysis.setSampledOn(request.sampledOn());
        analysis.setDetails(encode(request));
        analysis.setCreatedBy(access.userId());
        long id = analyses.saveAndFlush(analysis).getId();
        saveInterpretations(access.blockFarm(request.blockId()));
        return presentAnalysis(analysisRow(id));
    }

    public static BigDecimal total(Plan request) {
        return request.dose().multiply(request.coverage()).divide(request.doseUnit() == DoseUnit.G_PLANT || request.doseUnit() == DoseUnit.ML_PLANT ? BigDecimal.valueOf(1000) : BigDecimal.ONE, 6, RoundingMode.HALF_UP);
    }

    @Transactional
    public Map<String, Object> createPlan(Plan request) {
        long farmId = access.blockFarm(request.blockId());
        access.require(farmId, true);
        var sample = analysisRow(request.analysisId());
        if (!sample.blockId().equals(request.blockId()))
            throw bad("El análisis debe pertenecer al bloque del plan");
        Analysis analysis = json.convertValue(decode(sample.details()), Analysis.class);
        if (request.scheduledOn().isBefore(analysis.sampledOn()) || request.followUpOn().isBefore(request.scheduledOn()))
            throw bad("Revisa las fechas de muestra, aplicación y seguimiento");
        if (request.doseUnit() == DoseUnit.G_PLANT || request.doseUnit() == DoseUnit.ML_PLANT) {
            if (request.coverage().stripTrailingZeros().scale() > 0) throw bad("El número de plantas debe ser entero");
        } else {
            var area = scopes.findBlockAreaHa(request.blockId());
            if (area.isPresent() && request.coverage().compareTo(BigDecimal.valueOf(area.get())) > 0)
                throw bad("El área supera el bloque");
        }
        if (request.inspectionId() != null) {
            var inspection = scopes.findInspection(request.inspectionId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Registro no encontrado"));
            if (!inspection.blockId().equals(request.blockId()) || inspection.canceledAt() != null)
                throw bad("La inspección debe estar vigente y pertenecer al bloque");
        }
        if (memberships.findRole(farmId, request.assigneeId()).isEmpty())
            throw bad("El responsable debe pertenecer a la finca");
        Recurrence recurrence = recurrence(request);
        if (recurrence == Recurrence.NONE && request.recurrenceUntil() != null)
            throw bad("Una aplicación única no puede tener fecha de recurrencia");
        if (recurrence != Recurrence.NONE && (request.recurrenceUntil() == null || request.recurrenceUntil().isBefore(request.scheduledOn()) || request.recurrenceUntil().isAfter(request.scheduledOn().plusYears(2))))
            throw bad("La recurrencia debe terminar entre la fecha programada y dos años después");
        var catalogProduct = productForPlan(request.productId(), farmId);
        if (catalogProduct != null && !request.doseUnit().name().equals(catalogProduct.defaultDoseUnit()))
            throw bad("La unidad de dosis no coincide con la unidad estándar del producto");
        String productName = catalogProduct == null ? request.product() : catalogProduct.name();
        if (request.inventoryProductId() == null && (productName == null || productName.isBlank())) {
            throw bad("Indica el producto del plan o selecciona un producto de inventario");
        }
        String expectedName = catalogProduct != null || request.inventoryProductId() == null ? productName : null;
        var inventoryProduct = inventory.findApplicationProduct(farmId, request.inventoryProductId(), expectedName, quantityUnit(request.doseUnit()));
        Long inventoryProductId = inventoryProduct == null ? null : inventoryProduct.id();
        BigDecimal total = total(request);
        if (total.signum() <= 0 || total.precision() - total.scale() > 10) throw bad("Cantidad total fuera de rango");
        var details = new LinkedHashMap<String, Object>(json.convertValue(request, new TypeReference<Map<String, Object>>() {
        }));
        if (catalogProduct != null) {
            details.put("composition", catalogProduct.composition());
        }
        if (catalogProduct == null && request.inventoryProductId() != null) {
            productName = inventoryProduct.name();
        }
        details.put("product", productName);
        details.put("recurrence", recurrence.name());
        var plan = new FertilizationPlan();
        plan.setBlockId(request.blockId());
        plan.setAnalysisId(request.analysisId());
        plan.setInspectionId(request.inspectionId());
        plan.setDetails(encode(details));
        plan.setTotalQuantity(total);
        plan.setProductId(request.productId());
        plan.setRecurrence(recurrence.name());
        plan.setRecurrenceUntil(request.recurrenceUntil());
        plan.setCreatedBy(access.userId());
        plan.setInventoryProductId(inventoryProductId);
        long id = plans.saveAndFlush(plan).getId();
        return presentPlan(planRow(id, true, false));
    }

    @Transactional
    public Map<String, Object> decision(long id, Decision request, boolean approve) {
        var row = planRow(id, true, true);
        if (!row.version().equals(request.version()) || (approve && !"DRAFT".equals(row.status())) || "CANCELED".equals(row.status()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El plan cambió o ya fue decidido");
        if (!approve && row.taskId() != null)
            throw bad("Un plan con tarea no puede anularse; bloquea la tarea y conserva la trazabilidad");
        if (approve)
            plans.approvePlan(id, request.reason(), access.userId());
        else
            plans.cancelPlan(id, request.reason(), access.userId());
        if (approve && !"NONE".equals(row.recurrence())) task(id);
        return presentPlan(planRow(id, true, false));
    }

    @Transactional
    public Map<String, Object> task(long id) {
        var row = planRow(id, true, true);
        if (!"APPROVED".equals(row.status())) throw bad("Aprueba el plan antes de generar tareas");
        Plan plan = json.convertValue(decode(row.details()), Plan.class);
        Recurrence recurrence = recurrence(plan);
        var occurrence = plan.scheduledOn();
        var last = recurrence == Recurrence.NONE ? occurrence : plan.recurrenceUntil();
        Long firstTask = row.taskId();
        while (!occurrence.isAfter(last)) {
            var existing = planTasks.findTaskIds(id, occurrence);
            if (existing.isEmpty()) {
                var task = tasks.create(new TaskDtos.CreateRequest(access.blockFarm(plan.blockId()), null, plan.blockId(), plan.assigneeId(), "Fertilización #" + id + " · " + plan.product().substring(0, Math.min(100, plan.product().length())), TaskDtos.Activity.fertilization, occurrence, plan.scheduledTime(), TaskDtos.Priority.Media,
                        "Plan aprobado #" + id + ". Producto: " + plan.product() + ". Composición: " + plan.composition() + ". Dosis: " + plan.dose() + " " + plan.doseUnit() + ". Cobertura: " + plan.coverage() + ". Total: " + row.totalQuantity() + " " + quantityUnit(plan.doseUnit()) + ". Método: " + plan.method() + ". Seguimiento: " + plan.followUpOn() + "."));
                planTasks.linkTask(id, Long.parseLong(task.id()), occurrence);
                if (firstTask == null) firstTask = Long.valueOf(task.id());
            } else if (firstTask == null) firstTask = existing.get(0);
            occurrence = nextOccurrence(occurrence, recurrence);
        }
        if (row.taskId() == null && firstTask != null)
            plans.linkFirstTask(id, firstTask);
        return presentPlan(planRow(id, true, false));
    }

    private LocalDate nextOccurrence(LocalDate date, Recurrence recurrence) {
        return switch (recurrence) {
            case WEEKLY -> date.plusWeeks(1);
            case BIWEEKLY -> date.plusWeeks(2);
            case MONTHLY -> date.plusMonths(1);
            case NONE -> date.plusYears(10);
        };
    }

    @Transactional
    public void assignTask(long id, long taskId, TaskAssignment request) {
        var plan = planRow(id, true, true);
        if (!"APPROVED".equals(plan.status())) throw bad("Aprueba el plan antes de asignar sus tareas");
        long farmId = access.blockFarm(plan.blockId());
        if (!Objects.equals(taskId, plan.taskId()) && !planTasks.existsByPlanIdAndTaskId(id, taskId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "La tarea no pertenece al plan");
        }
        if (occurrences.isBalanceCanceled(id, taskId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La ocurrencia tiene el saldo cancelado.");
        }
        if (memberships.lockMember(farmId, request.assigneeId()).isEmpty()) {
            throw bad("El responsable debe pertenecer a la finca");
        }
        int changed = farmTasks.reassignPendingTask(taskId, farmId, request.assigneeId(), request.version());
        if (changed == 0) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Solo puedes reasignar una tarea pendiente con su versión actual");
    }

    public static String quantityUnit(DoseUnit unit) {
        return unit == DoseUnit.L_HA || unit == DoseUnit.ML_PLANT ? "L" : "kg";
    }

    @Transactional
    public Map<String, Object> apply(long id, Application request) {
        var row = planRow(id, false, true);
        Plan plan = json.convertValue(decode(row.details()), Plan.class);
        long farmId = access.blockFarm(plan.blockId());
        long userId = access.userId();
        Recurrence recurrence = recurrence(plan);
        Long taskId = request.taskId();
        if (taskId == null && recurrence == Recurrence.NONE && row.taskId() != null)
            taskId = row.taskId();
        var coverageGeometry = coverage.normalizePolygon(request.coverageGeometry());
        var previous = applications.findOperation(id, request.operationId()).stream().findFirst();
        if (previous.isPresent()) {
            var saved = previous.get();
            if (saved.createdBy() != userId || !sameApplication(saved, taskId, request, coverageGeometry)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Este identificador ya corresponde a otra aplicación. Consulta los registros de fertilización.");
            }
            return presentApplication(saved, canReadFinance(farmId));
        }

        if (!"APPROVED".equals(row.status()) || row.taskId() == null)
            throw bad("Se requiere un plan aprobado con tarea");
        if (recurrence != Recurrence.NONE && request.taskId() == null)
            throw bad("Selecciona la ocurrencia de la tarea recurrente");
        if (request.taskId() != null && !planTasks.existsByPlanIdAndTaskId(id, request.taskId()))
            throw bad("La tarea no pertenece a la ocurrencia del plan");
        var task = farmTasks.lockTask(taskId).orElseThrow();
        if (task.assigneeId() != userId) access.require(farmId, true);
        if (recurrence != Recurrence.NONE && occurrences.isBalanceCanceled(id, taskId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La ocurrencia tiene el saldo cancelado.");
        }
        if (!Set.of("pending", "progress").contains(task.status()))
            throw bad("La tarea debe estar pendiente o en progreso");
        LocalDate appliedOn = FarmBusinessDate.from(request.occurredAt());
        if (request.occurredAt().isAfter(Instant.now()) || appliedOn.isBefore(json.convertValue(decode(analysisRow(plan.analysisId()).details()), Analysis.class).sampledOn()))
            throw bad("Fecha de aplicación inválida");
        if (request.coverage().compareTo(plan.coverage()) > 0 || ((plan.doseUnit() == DoseUnit.G_PLANT || plan.doseUnit() == DoseUnit.ML_PLANT) && request.coverage().stripTrailingZeros().scale() > 0))
            throw bad("Cobertura inválida");
        BigDecimal applied = recurrence == Recurrence.NONE
                ? applications.sumPlanQuantity(id)
                : applications.sumTaskQuantity(id, taskId);
        if (applied.add(request.quantity()).compareTo(row.totalQuantity()) > 0)
            throw bad("La cantidad acumulada supera el plan aprobado; requiere un nuevo plan");
        coverage.validateBlockContainment(plan.blockId(), coverageGeometry);
        String unit = quantityUnit(plan.doseUnit());
        Long boundProductId = row.inventoryProductId();
        var inventoryProduct = inventory.findApplicationProduct(farmId, boundProductId, boundProductId == null ? plan.product() : null, unit);
        if (inventoryProduct == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No se encontró en inventario el producto del plan con la unidad aplicada.");
        }
        var consumption = inventory.consumeForApplication(farmId, request.inventoryLotId(), request.operationId(),
                request.quantity(), inventoryProduct.id(), appliedOn, "Fertilización · plan #" + id);
        if (boundProductId == null) {
            plans.bindInventoryProduct(id, inventoryProduct.id());
        }
        var details = new ApplicationDetails(request.occurredAt(), request.quantity(), request.coverage(),
                request.method(), consumption.lotCode(), request.notes(), coverageGeometry);
        String eventNotes = String.join(" · ", "Plan #" + id, plan.product(), request.quantity() + " " + unit,
                "Lote " + consumption.lotCode(), Objects.toString(request.notes(), ""));
        var event = new FieldEvent();
        event.setEventType(EventType.FERTILIZER_APPLICATION);
        event.setOccurredAt(request.occurredAt());
        event.setCreatedByUserId(userId);
        event.setBlock(scopes.getReferenceById(plan.blockId()));
        event.setNotes(eventNotes);
        long eventId = events.saveAndFlush(event).getId();
        var application = new FertilizationApplication();
        application.setPlanId(id);
        application.setEventId(eventId);
        application.setTaskId(taskId);
        application.setQuantity(request.quantity());
        application.setDetails(encode(details));
        application.setCreatedBy(userId);
        application.setOperationId(request.operationId());
        application.setInventoryLotId(request.inventoryLotId());
        application.setInventoryMovementId(consumption.movementId());
        long applicationId = applications.saveAndFlush(application).getId();
        String expenseDescription = "Fertilización · " + consumption.productName();
        String lotDescription = " · lote " + consumption.lotCode();
        if (expenseDescription.length() + lotDescription.length() <= 300) {
            expenseDescription += lotDescription;
        }
        long entryId = finance.recordApplicationExpense(farmId, plan.blockId(), request.operationId(), appliedOn,
                FinanceDtos.Category.FERTILIZERS, consumption.costCop(), expenseDescription, "FERTILIZATION_APPLICATION", applicationId);
        applications.linkFinancialEntry(applicationId, entryId);
        farmTasks.startPendingTask(taskId);
        return presentApplication(applications.findApplication(applicationId).orElseThrow(), canReadFinance(farmId));
    }

    private boolean sameApplication(ApplicationView row, Long taskId, Application request, CoveragePolygon coverageGeometry) {
        if (!Objects.equals(taskId, row.taskId()) || !Objects.equals(request.inventoryLotId(), row.inventoryLotId()))
            return false;
        var saved = applicationDetails(row.details());
        // A retry carries the quantity first registered, which the oldest correction keeps.
        var recorded = corrections.findByApplicationIdInOrderByIdDesc(List.of(row.id()));
        var originalQuantity = recorded.isEmpty() ? saved.quantity() : recorded.get(recorded.size() - 1).getPreviousQuantity();
        return saved.occurredAt().equals(request.occurredAt())
                && originalQuantity.compareTo(request.quantity()) == 0
                && saved.coverage().compareTo(request.coverage()) == 0
                && saved.method().equals(request.method()) && Objects.equals(saved.notes(), request.notes())
                && Objects.equals(saved.coverageGeometry(), coverageGeometry);
    }

    private ApplicationDetails applicationDetails(String details) {
        try {
            return json.readValue(details, ApplicationDetails.class);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    /**
     * Replaces the applied quantity. The original stock movement stays as it was and the difference is a new movement
     * of the same lot, linked to the correction. The expense is recalculated with the unit cost first charged.
     */
    @Transactional
    public Map<String, Object> correctApplication(long id, ApplicationCorrectionRequest request) {
        var application = applications.findApplication(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Aplicación no encontrada"));
        var row = planRow(application.planId(), true, true);
        long farmId = access.blockFarm(row.blockId());
        long userId = access.userId();
        String reason = request.reason().strip();
        var previous = corrections.findByApplicationIdAndOperationId(id, request.operationId());
        if (previous.isPresent()) {
            var saved = previous.get();
            if (saved.getCorrectedBy() != userId || saved.getQuantity().compareTo(request.quantity()) != 0 || !saved.getReason().equals(reason)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Este identificador ya corresponde a otra corrección.");
            }
            return presentApplication(applications.findApplication(id).orElseThrow(), canReadFinance(farmId));
        }

        // Read again under the plan lock, which also serializes new applications of the plan.
        var current = corrections.findRecordedApplication(id).orElseThrow();
        if (!current.version().equals(request.version())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La aplicación cambió. Actualiza la página antes de corregirla.");
        }
        if (current.unitCostCop() == null || current.financialEntryId() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La aplicación no tiene una salida de inventario que se pueda ajustar.");
        }
        var difference = request.quantity().subtract(current.quantity());
        if (difference.signum() == 0) throw bad("Indica una cantidad distinta a la registrada");
        boolean recurring = !"NONE".equals(row.recurrence());
        var applied = recurring ? applications.sumTaskQuantity(row.id(), application.taskId()) : applications.sumPlanQuantity(row.id());
        var canceled = occurrences.findCanceledQuantity(row.id(), application.taskId());
        if (difference.signum() > 0 && applied.add(difference).add(canceled).compareTo(row.totalQuantity()) > 0) {
            throw bad("La cantidad acumulada supera el plan aprobado; requiere un nuevo plan");
        }

        var adjustment = inventory.createMovement(new InventoryDtos.CreateMovement(farmId, current.inventoryLotId(), request.operationId(),
                difference.signum() > 0 ? InventoryDtos.Direction.OUT : InventoryDtos.Direction.IN, difference.abs(),
                "Corrección de fertilización · aplicación #" + id + " · salida #" + current.inventoryMovementId(), null));
        var cost = current.unitCostCop().multiply(request.quantity()).setScale(2, RoundingMode.HALF_UP);
        finance.correctApplicationExpense(farmId, current.financialEntryId(), "FERTILIZATION_APPLICATION", id, cost);
        var correction = new FertilizationApplicationCorrection();
        correction.setApplicationId(id);
        correction.setOperationId(request.operationId());
        correction.setPreviousQuantity(current.quantity());
        correction.setQuantity(request.quantity());
        correction.setPreviousCostCop(current.costCop());
        correction.setCostCop(cost);
        correction.setInventoryMovementId(adjustment.id());
        correction.setReason(reason);
        correction.setCorrectedBy(userId);
        corrections.saveAndFlush(correction);
        corrections.updateApplication(id, request.quantity(), encode(applicationDetails(current.details()).withQuantity(request.quantity())));
        var plan = json.convertValue(decode(row.details()), Plan.class);
        corrections.appendEventNote(current.eventId(), " · Corrección: " + request.quantity().toPlainString() + " " + quantityUnit(plan.doseUnit()));
        return presentApplication(applications.findApplication(id).orElseThrow(), canReadFinance(farmId));
    }

    @Transactional
    public void followup(long id, Followup request) {
        var row = planRow(id, true, true);
        if (!"APPROVED".equals(row.status())) throw bad("Solo se revisan planes aprobados");
        if (request.analysisId() != null) {
            var sample = analysisRow(request.analysisId());
            if (!sample.blockId().equals(row.blockId()))
                throw bad("El análisis de seguimiento debe pertenecer al mismo bloque");
            Plan plan = json.convertValue(decode(row.details()), Plan.class);
            Analysis analysis = json.convertValue(decode(sample.details()), Analysis.class);
            if (analysis.sampledOn().isBefore(plan.scheduledOn()))
                throw bad("La muestra de seguimiento debe ser posterior a la fecha programada");
        }
        followups.insertFollowup(id, request.analysisId(), request.observations(), access.userId());
    }

    @Transactional
    public void report(long id, byte[] data, String type) {
        analysisRow(id);
        if (data.length == 0 || data.length > 10 * 1024 * 1024 || !"application/pdf".equals(type) || data.length < 5 || !new String(data, 0, 5, java.nio.charset.StandardCharsets.US_ASCII).equals("%PDF-"))
            throw bad("Adjunta un PDF de laboratorio de hasta 10 MB");
        var sample = analysisRow(id);
        if (!sample.createdBy().equals(access.userId()))
            access.require(access.blockFarm(sample.blockId()), true);
        if (sample.reportType() != null)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El informe ya está adjunto; registra una nueva muestra para corregirlo");
        if (analyses.attachReport(id, data, type) != 1)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El informe ya fue adjuntado");
    }

    public byte[] report(long id) {
        var row = analysisRow(id);
        if (row.reportType() == null)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sin informe adjunto");
        return analyses.findReport(id);
    }

    /** The latest soil sample of each block that has one. The caller must have checked access to the blocks. */
    public Map<Long, Map<String, Object>> latestSoils(Collection<Long> blockIds) {
        var latestByBlock = new LinkedHashMap<Long, AnalysisView>();
        for (var row : analyses.findBlockAnalyses(blockIds)) {
            if (!latestByBlock.containsKey(row.blockId()) && "SOIL".equals(decode(row.details()).get("sampleType")))
                latestByBlock.put(row.blockId(), row);
        }
        var samplesByFarm = latestByBlock.values().stream()
                .collect(Collectors.groupingBy(AnalysisView::farmId));
        var result = new HashMap<Long, Map<String, Object>>();
        samplesByFarm.forEach((farmId, rows) -> {
            var samples = presentAnalyses(rows, farmId);
            for (int index = 0; index < rows.size(); index++) result.put(rows.get(index).blockId(), samples.get(index));
        });
        return result;
    }
}
