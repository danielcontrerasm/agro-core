package com.yourco.agro.inspections;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.farm.FarmBusinessDate;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class InspectionPhotoDatasetService {
  static final int MAX_PAGE_SIZE = 500;

  private final InspectionPhotoDatasetRepository photos;
  private final FarmAccess access;

  public InspectionPhotoDatasetService(InspectionPhotoDatasetRepository photos, FarmAccess access) {
    this.photos = photos;
    this.access = access;
  }

  @Transactional(readOnly = true)
  public InspectionPhotoDatasetDtos.LabeledPhotoPage labeledPhotos(long farmId, String cursor, int size) {
    if (size < 1 || size > MAX_PAGE_SIZE) {
      throw badRequest("size debe estar entre 1 y " + MAX_PAGE_SIZE);
    }
    var position = cursor == null ? null : Cursor.decode(cursor);
    // The collection exposes every reviewed photo of the farm, so it is limited to agronomic roles.
    access.requireAgronomic(farmId);
    var page = PageRequest.of(0, size);
    var rows = position == null
      ? photos.findLabeledPhotos(farmId, page)
      : photos.findLabeledPhotosAfter(farmId, position.reviewedAt(), position.photoId(), page);
    var cyclesByBlock = cyclesByBlock(rows.getContent());
    var labeled = rows.getContent().stream()
      .map(row -> toLabeledPhoto(row, cyclesByBlock.getOrDefault(row.blockId(), List.of())))
      .toList();
    var last = rows.getContent().isEmpty() ? null : rows.getContent().get(rows.getContent().size() - 1);
    var nextCursor = rows.hasNext() ? new Cursor(last.reviewedAt(), last.photoId()).encode() : null;
    return new InspectionPhotoDatasetDtos.LabeledPhotoPage(labeled, nextCursor);
  }

  private Map<Long, List<InspectionPhotoDatasetRepository.CycleView>> cyclesByBlock(
    List<InspectionPhotoDatasetRepository.LabeledPhotoView> rows) {
    var blockIds = rows.stream().map(InspectionPhotoDatasetRepository.LabeledPhotoView::blockId)
      .collect(Collectors.toSet());
    if (blockIds.isEmpty()) {
      return Map.of();
    }
    return photos.findPlantedCycles(blockIds).stream()
      .collect(Collectors.groupingBy(InspectionPhotoDatasetRepository.CycleView::blockId));
  }

  private static InspectionPhotoDatasetDtos.LabeledPhoto toLabeledPhoto(
    InspectionPhotoDatasetRepository.LabeledPhotoView row, List<InspectionPhotoDatasetRepository.CycleView> cycles) {
    var cycle = cycleAtVisit(row.rowId(), FarmBusinessDate.from(row.inspectedAt()), cycles);
    var crop = cycle == null ? row.blockCrop() : cycle.crop();
    var variety = cycle == null ? row.blockVariety() : cycle.variety();
    var cropSource = cycle == null ? InspectionPhotoDatasetDtos.CropSource.BLOCK : InspectionPhotoDatasetDtos.CropSource.CYCLE;
    return new InspectionPhotoDatasetDtos.LabeledPhoto(row.photoId(), "/api/v1/photos/" + row.photoId() + "/content",
      row.contentType(), row.sizeBytes(), row.uploadedAt(), row.inspectionId(), row.parentInspectionId(),
      row.farmId(), row.fieldId(), row.blockId(), row.rowId(), crop, variety, cropSource, row.problemCode(),
      row.problemName(), row.problemCategory(), InspectionDtos.AssessmentStatus.valueOf(row.assessmentStatus()),
      row.inspectedAt(), row.reviewedAt(), row.inspectedPlants(), row.affectedPlants(), row.severityPercent(),
      row.severityMethod());
  }

  /**
   * Picks the cycle growing on the visit's row, else on the whole block. A visit without a row only takes row
   * cycles when they all grow the same crop and variety. Null means no cycle applies and the block's crop is used.
   * Among overlapping cycles of the same scope, the latest planting wins.
   */
  static InspectionPhotoDatasetRepository.CycleView cycleAtVisit(
    Long rowId, LocalDate visitDay, List<InspectionPhotoDatasetRepository.CycleView> cycles) {
    var growing = cycles.stream().filter(cycle -> cycle.isGrowingOn(visitDay)).toList();
    var latest = Comparator.comparing(InspectionPhotoDatasetRepository.CycleView::plantedOn);
    if (rowId != null) {
      var rowCycle = growing.stream().filter(cycle -> rowId.equals(cycle.rowId())).max(latest);
      if (rowCycle.isPresent()) {
        return rowCycle.get();
      }
    }
    var blockCycle = growing.stream().filter(cycle -> cycle.rowId() == null).max(latest);
    if (blockCycle.isPresent() || rowId != null) {
      return blockCycle.orElse(null);
    }
    var rowCycles = growing.stream().filter(cycle -> cycle.rowId() != null).toList();
    var sameCrop = rowCycles.stream()
      .map(cycle -> List.of(cycle.crop(), Objects.toString(cycle.variety(), ""))).distinct().count() == 1;
    return sameCrop ? rowCycles.stream().max(latest).orElseThrow() : null;
  }

  record Cursor(Instant reviewedAt, String photoId) {
    String encode() {
      var text = reviewedAt + "|" + photoId;
      return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    static Cursor decode(String cursor) {
      try {
        var text = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
        var separator = text.indexOf('|');
        if (separator < 0 || separator == text.length() - 1) {
          throw badRequest("cursor no es válido");
        }
        return new Cursor(Instant.parse(text.substring(0, separator)), text.substring(separator + 1));
      } catch (IllegalArgumentException | DateTimeParseException error) {
        throw badRequest("cursor no es válido");
      }
    }
  }

  private static ResponseStatusException badRequest(String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }
}
