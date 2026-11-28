package com.acme.nubi.platform.selfregulation.infrastructure.persistence.jpa.repositories;

import com.acme.nubi.platform.selfregulation.infrastructure.persistence.jpa.entities.DrawingPersistenceEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DrawingPersistenceRepository extends JpaRepository<DrawingPersistenceEntity, Long> {

    List<DrawingPersistenceEntity> findAllByProfileIdOrderByCreatedAtDescIdDesc(Long profileId);

    long countByProfileId(Long profileId);
}
