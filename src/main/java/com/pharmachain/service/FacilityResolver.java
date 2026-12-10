package com.pharmachain.service;

import com.pharmachain.entity.FacilityMaster;
import com.pharmachain.exception.ResourceNotFoundException;
import com.pharmachain.repository.FacilityMasterRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Batch.facility_id and Warehouse.facility_id are NOT NULL since db/05_multi_facility.sql.
 * Create requests may name a facility; when they don't, the configured default facility
 * (the primary plant, FAC001) is used so older clients keep working.
 */
@Component
public class FacilityResolver {

    private final FacilityMasterRepository facilityRepository;
    private final String defaultFacilityId;

    public FacilityResolver(FacilityMasterRepository facilityRepository,
                            @Value("${app.default-facility-id:FAC001}") String defaultFacilityId) {
        this.facilityRepository = facilityRepository;
        this.defaultFacilityId = defaultFacilityId;
    }

    public FacilityMaster resolve(String requestedFacilityId) {
        String id = (requestedFacilityId == null || requestedFacilityId.isBlank())
                ? defaultFacilityId
                : requestedFacilityId.trim();
        return facilityRepository.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.forId("Facility", id));
    }
}
