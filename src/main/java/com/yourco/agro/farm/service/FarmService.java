package com.yourco.agro.farm.service;

import com.yourco.agro.auth.FarmAccess;
import com.yourco.agro.auth.FarmMembership;
import com.yourco.agro.auth.FarmMembershipRepository;
import com.yourco.agro.catalog.CropCatalog;
import com.yourco.agro.catalog.CropCatalogRepository;
import com.yourco.agro.catalog.CropVariety;
import com.yourco.agro.catalog.CropVarietyRepository;
import com.yourco.agro.farm.dto.FarmDtos;
import com.yourco.agro.farm.entity.Farm;
import com.yourco.agro.farm.repo.FarmRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FarmService {
  private final FarmRepository repo;
  private final FarmAccess access;
  private final FarmMembershipRepository memberships;
  private final CropCatalogRepository crops;
  private final CropVarietyRepository varieties;

  public FarmService(FarmRepository repo, FarmAccess access, FarmMembershipRepository memberships,
                     CropCatalogRepository crops, CropVarietyRepository varieties) {
    this.repo = repo;
    this.access = access;
    this.memberships = memberships;
    this.crops = crops;
    this.varieties = varieties;
  }

  @Transactional
  public Farm create(FarmDtos.CreateFarmRequest req) {
    Farm f = new Farm();
    f.setName(req.name);
    f.setCountry(req.country);
    f.setRegion(req.region);
    Farm saved = repo.saveAndFlush(f);
    var membership = new FarmMembership();
    membership.setFarmId(saved.getId());
    membership.setUserId(access.userId());
    membership.setRole("ADMIN");
    memberships.save(membership);
    createDefaultCrop(saved.getId());
    return saved;
  }

  // Every new farm starts with the banana crop and its Cavendish variety.
  private void createDefaultCrop(Long farmId) {
    var crop = new CropCatalog();
    crop.setFarmId(farmId);
    crop.setCode("banana");
    crop.setName("Banano");
    crop.setCreatedBy(access.userId());
    crops.save(crop);
    var variety = new CropVariety();
    variety.setCropId(crop.getId());
    variety.setCode("cavendish");
    variety.setName("Cavendish");
    variety.setCreatedBy(access.userId());
    varieties.save(variety);
  }
}
