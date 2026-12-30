package com.yourco.agro.inspections;

import com.yourco.agro.auth.FarmAccess;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class InspectionPhotoDatasetService {
  static final int MAX_PAGE_SIZE = 500;
  // Keeps the offset well inside an int: 10 000 pages of 500 photos is far above one farm's collection.
  static final int MAX_PAGE = 10_000;

  private final InspectionPhotoDatasetRepository photos;
  private final FarmAccess access;

  public InspectionPhotoDatasetService(InspectionPhotoDatasetRepository photos, FarmAccess access) {
    this.photos = photos;
    this.access = access;
  }

  @Transactional(readOnly = true)
  public InspectionPhotoDatasetDtos.LabeledPhotoPage labeledPhotos(long farmId, int page, int size) {
    if (page < 0 || page > MAX_PAGE) {
      throw badRequest("page debe estar entre 0 y " + MAX_PAGE);
    }
    if (size < 1 || size > MAX_PAGE_SIZE) {
      throw badRequest("size debe estar entre 1 y " + MAX_PAGE_SIZE);
    }
    // The collection exposes every reviewed photo of the farm, so it is limited to agronomic roles.
    access.requireAgronomic(farmId);
    var rows = photos.findLabeledPhotos(farmId, PageRequest.of(page, size));
    var pagePhotos = rows.map(InspectionPhotoDatasetRepository.LabeledPhotoView::toLabeledPhoto).getContent();
    return new InspectionPhotoDatasetDtos.LabeledPhotoPage(pagePhotos, page, size, rows.hasNext());
  }

  private static ResponseStatusException badRequest(String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }
}
