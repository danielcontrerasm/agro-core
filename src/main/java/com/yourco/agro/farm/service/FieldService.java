package com.yourco.agro.farm.service;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.farm.dto.FieldDtos;
import com.yourco.agro.farm.entity.Field;
import com.yourco.agro.farm.repo.BlockRepository;
import com.yourco.agro.farm.repo.FarmRepository;
import com.yourco.agro.farm.repo.FieldRepository;
import com.yourco.agro.geo.GeoMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FieldService {
  private final FieldRepository fieldRepo;
  private final FarmRepository farmRepo;
  private final BlockRepository blockRepo;
  private final FarmAccess access;
  private final GeoMapper geo = new GeoMapper();

  public FieldService(FieldRepository fieldRepo, FarmRepository farmRepo, BlockRepository blockRepo, FarmAccess access) {
    this.fieldRepo = fieldRepo;
    this.farmRepo = farmRepo;
    this.blockRepo = blockRepo;
    this.access = access;
  }

  public Field create(FieldDtos.CreateFieldRequest req) {
    Field f = new Field();
    f.setFarm(farmRepo.findById(req.farmId).orElseThrow());
    f.setName(req.name);
    f.setGeom(geo.toPolygon(req.polygon));
    f.setAreaHa(req.areaHa);
    return fieldRepo.save(f);
  }

  @Transactional
  public void delete(long fieldId) {
    access.require(access.fieldFarm(fieldId), true);
    if (fieldRepo.hasOwnHistory(fieldId) || blockRepo.hasFieldBlockHistory(fieldId)) {
      throw FarmLocationHistoryException.of(blockRepo.hasFieldAccountedTreatment(fieldId));
    }
    fieldRepo.deleteById(fieldId);
  }
}
