package com.yourco.agro.farm.service;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.farm.dto.LocationGeometryDtos.Change;
import com.yourco.agro.farm.dto.LocationGeometryDtos.Shape;
import com.yourco.agro.farm.dto.LocationGeometryDtos.UpdateLine;
import com.yourco.agro.farm.dto.LocationGeometryDtos.UpdatePolygon;
import com.yourco.agro.farm.entity.Block;
import com.yourco.agro.farm.entity.LocationGeometryChange;
import com.yourco.agro.farm.entity.LocationGeometryChange.LocationType;
import com.yourco.agro.farm.repo.BlockRepository;
import com.yourco.agro.farm.repo.FieldRepository;
import com.yourco.agro.farm.repo.LocationGeometryChangeRepository;
import com.yourco.agro.farm.repo.RowRepository;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.Polygon;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.function.LongFunction;

/**
 * Changes the outline of a field, block or row. Stored areas, lengths and records stay as they are.
 * Places saved before these rules can be outside their parent or overlap, so a change is only rejected
 * when it makes that worse. Locks go from parent to child.
 */
@Service
public class LocationReshapeService {
  private final FieldRepository fields;
  private final BlockRepository blocks;
  private final RowRepository rows;
  private final LocationGeometryChangeRepository changes;
  private final FarmAccess access;

  public LocationReshapeService(FieldRepository fields, BlockRepository blocks, RowRepository rows,
                                LocationGeometryChangeRepository changes, FarmAccess access) {
    this.fields = fields;
    this.blocks = blocks;
    this.rows = rows;
    this.changes = changes;
    this.access = access;
  }

  @Transactional
  public Shape reshapeField(long fieldId, UpdatePolygon request) {
    long farmId = access.fieldFarm(fieldId);
    access.require(farmId, true);
    var outline = LocationGeometry.toPolygon(request.polygon());
    var field = fields.lockById(fieldId).orElseThrow();
    var previous = field.getGeom();
    // Repeating a saved change returns it without another entry in the history.
    if (!outline.equalsExact(previous)) {
      requireCurrent(field.getGeometryRevision(), request.revision());
      for (var block : blocks.findByField_Id(fieldId)) {
        if (LocationGeometry.leavesOutMore(outline, previous, block.getGeom())) {
          throw LocationRejectedException.conflict("El nuevo contorno deja fuera el bloque " + block.getCode() + ".");
        }
      }
      field.setGeom(outline);
      field.setGeometryRevision(field.getGeometryRevision() + 1);
      record(farmId, LocationType.FIELD, fieldId, field.getName(), previous, outline, request.reason());
    }
    return new Shape(fieldId, field.getGeom(), field.getGeometryRevision());
  }

  @Transactional
  public Shape reshapeBlock(long blockId, UpdatePolygon request) {
    long farmId = access.blockFarm(blockId);
    access.require(farmId, true);
    var outline = LocationGeometry.toPolygon(request.polygon());
    var field = fields.lockById(blocks.findFieldId(blockId).orElseThrow()).orElseThrow();
    var block = blocks.lockById(blockId).orElseThrow();
    var previous = block.getGeom();
    if (!outline.equalsExact(previous)) {
      requireCurrent(block.getGeometryRevision(), request.revision());
      if (LocationGeometry.isFurtherOutside(outline, previous, field.getGeom())) {
        throw LocationRejectedException.invalid("El bloque debe quedar dentro del contorno de su campo.");
      }
      requireNeighbors(block, outline);
      requireContents(block, outline);
      block.setGeom(outline);
      block.setGeometryRevision(block.getGeometryRevision() + 1);
      record(farmId, LocationType.BLOCK, blockId, block.getCode(), previous, outline, request.reason());
    }
    return new Shape(blockId, block.getGeom(), block.getGeometryRevision());
  }

  @Transactional
  public Shape reshapeRow(long rowId, UpdateLine request) {
    long farmId = access.rowFarm(rowId);
    access.require(farmId, true);
    var line = LocationGeometry.toLine(request.line());
    var block = blocks.lockById(rows.findBlockId(rowId).orElseThrow()).orElseThrow();
    var row = rows.lockById(rowId).orElseThrow();
    var previous = row.getGeom();
    if (!line.equalsExact(previous)) {
      requireCurrent(row.getGeometryRevision(), request.revision());
      if (LocationGeometry.isFurtherOutside(line, previous, block.getGeom())) {
        throw LocationRejectedException.invalid("El surco debe quedar dentro del contorno de su bloque.");
      }
      row.setGeom(line);
      row.setGeometryRevision(row.getGeometryRevision() + 1);
      record(farmId, LocationType.ROW, rowId, row.getRowCode(), previous, line, request.reason());
    }
    return new Shape(rowId, row.getGeom(), row.getGeometryRevision());
  }

  public List<Change> listFieldChanges(long fieldId) {
    return listChanges(LocationType.FIELD, fieldId, access::fieldFarm);
  }

  public List<Change> listBlockChanges(long blockId) {
    return listChanges(LocationType.BLOCK, blockId, access::blockFarm);
  }

  public List<Change> listRowChanges(long rowId) {
    return listChanges(LocationType.ROW, rowId, access::rowFarm);
  }

  // The changes keep their farm, so they can still be read after the place is deleted.
  private List<Change> listChanges(LocationType type, long locationId, LongFunction<Long> findFarm) {
    access.require(changes.findFarmId(type, locationId).orElseGet(() -> findFarm.apply(locationId)), false);
    return changes.findChanges(type, locationId);
  }

  private void requireNeighbors(Block block, Polygon outline) {
    for (var neighbor : blocks.findByField_Id(block.getField().getId())) {
      if (!neighbor.getId().equals(block.getId())
          && LocationGeometry.overlapsMore(outline, block.getGeom(), neighbor.getGeom())) {
        throw LocationRejectedException.conflict("El bloque se superpone con el bloque " + neighbor.getCode() + ".");
      }
    }
  }

  // Recorded fertilization zones stay inside the block where the work was done.
  private void requireContents(Block block, Polygon outline) {
    for (var row : rows.findByBlock_Id(block.getId())) {
      if (LocationGeometry.leavesOutMore(outline, block.getGeom(), row.getGeom())) {
        throw LocationRejectedException.conflict("El nuevo contorno deja fuera el surco " + row.getRowCode() + ".");
      }
    }
    for (var zone : blocks.findFertilizationZones(block.getId())) {
      if (LocationGeometry.leavesOutMore(outline, block.getGeom(), zone)) {
        throw LocationRejectedException.conflict("El nuevo contorno deja fuera una zona de fertilización registrada en el mapa.");
      }
    }
  }

  private void requireCurrent(long savedRevision, long requestedRevision) {
    if (savedRevision != requestedRevision) {
      throw LocationRejectedException.conflict("La ubicación cambió. Actualiza la página antes de guardarla de nuevo.");
    }
  }

  private void record(long farmId, LocationType type, long locationId, String name, Geometry previous, Geometry current, String reason) {
    changes.save(new LocationGeometryChange(farmId, type, locationId, name, previous, current, reason.trim(), access.userId()));
  }
}
