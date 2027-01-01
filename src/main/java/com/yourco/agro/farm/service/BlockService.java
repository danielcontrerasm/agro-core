package com.yourco.agro.farm.service;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.catalog.CropCatalogService;
import com.yourco.agro.farm.dto.BlockDtos;
import com.yourco.agro.farm.entity.Block;
import com.yourco.agro.farm.repo.BlockRepository;
import com.yourco.agro.farm.repo.FieldRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BlockService {
  private final BlockRepository blockRepo;
  private final FieldRepository fieldRepo;
  private final FarmAccess access;
  private final CropCatalogService catalog;

  public BlockService(BlockRepository blockRepo, FieldRepository fieldRepo, FarmAccess access, CropCatalogService catalog) {
    this.blockRepo = blockRepo;
    this.fieldRepo = fieldRepo;
    this.access = access;
    this.catalog = catalog;
  }

  @Transactional
  public Block create(BlockDtos.CreateBlockRequest req) {
    Block b = new Block();
    var field = fieldRepo.lockById(req.fieldId).orElseThrow();
    String code = req.code.trim();
    if (blockRepo.existsInField(field.getId(), code)) {
      throw LocationRejectedException.conflict("Ya existe un bloque con ese código en el campo.");
    }
    b.setField(field);
    b.setCode(code);
    var selection = catalog.resolve(access.fieldFarm(req.fieldId), req.cropId, req.varietyId);
    if (selection != null) {
      b.setCropId(selection.cropId());
      b.setVarietyId(selection.varietyId());
      b.setCrop(selection.crop());
      b.setVariety(selection.variety());
    } else {
      if (req.crop != null) b.setCrop(req.crop);
      b.setVariety(req.variety);
    }
    b.setGeom(LocationGeometry.toPolygon(req.polygon));
    requirePlace(b);
    b.setAreaHa(req.areaHa);
    return blockRepo.save(b);
  }

  private void requirePlace(Block block) {
    if (!LocationGeometry.isInside(block.getGeom(), block.getField().getGeom())) {
      throw LocationRejectedException.invalid("El bloque debe quedar dentro del contorno de su campo.");
    }
    for (var neighbor : blockRepo.findByField_Id(block.getField().getId())) {
      if (LocationGeometry.overlaps(block.getGeom(), neighbor.getGeom())) {
        throw LocationRejectedException.conflict("El bloque se superpone con el bloque " + neighbor.getCode() + ".");
      }
    }
  }

  @Transactional
  public void delete(long blockId) {
    access.require(access.blockFarm(blockId), true);
    if (blockRepo.hasHistory(blockId)) {
      throw FarmLocationHistoryException.of(blockRepo.hasAccountedTreatment(blockId));
    }
    blockRepo.deleteById(blockId);
  }
}
