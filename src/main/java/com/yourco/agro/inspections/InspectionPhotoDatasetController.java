package com.yourco.agro.inspections;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/labeled-inspection-photos")
public class InspectionPhotoDatasetController {
  private final InspectionPhotoDatasetService dataset;

  public InspectionPhotoDatasetController(InspectionPhotoDatasetService dataset) {
    this.dataset = dataset;
  }

  @GetMapping
  public InspectionPhotoDatasetDtos.LabeledPhotoPage labeledPhotos(@RequestParam long farmId,
    @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "200") int size) {
    return dataset.labeledPhotos(farmId, cursor, size);
  }
}
