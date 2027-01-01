package com.yourco.agro.farm.service;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.farm.dto.RowDtos;
import com.yourco.agro.farm.entity.RowLine;
import com.yourco.agro.farm.repo.BlockRepository;
import com.yourco.agro.farm.repo.RowRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RowService {
  private final RowRepository rowRepo;
  private final BlockRepository blockRepo;
  private final FarmAccess access;

  public RowService(RowRepository rowRepo, BlockRepository blockRepo, FarmAccess access) {
    this.rowRepo = rowRepo;
    this.blockRepo = blockRepo;
    this.access = access;
  }

  @Transactional
  public RowLine create(RowDtos.CreateRowRequest req) {
    RowLine r = new RowLine();
    var block = blockRepo.lockById(req.blockId).orElseThrow();
    String rowCode = req.rowCode.trim();
    if (rowRepo.existsInBlock(block.getId(), rowCode)) {
      throw LocationRejectedException.conflict("Ya existe un surco con ese código en el bloque.");
    }
    r.setBlock(block);
    r.setRowCode(rowCode);
    r.setGeom(LocationGeometry.toLine(req.line));
    r.setLengthM(req.lengthM);
    r.setPlantSpacingM(req.plantSpacingM);
    r.setPlantsEstimated(req.plantsEstimated);
    return rowRepo.save(r);
  }

  @Transactional
  public void delete(long rowId) {
    access.require(access.rowFarm(rowId), true);
    if (rowRepo.hasHistory(rowId)) {
      throw FarmLocationHistoryException.of(false);
    }
    rowRepo.deleteById(rowId);
  }
}
