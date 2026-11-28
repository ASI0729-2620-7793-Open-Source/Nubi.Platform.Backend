package com.acme.nubi.platform.selfregulation.application.internal;

import com.acme.nubi.platform.profile.interfaces.acl.ProfilesContextFacade;
import com.acme.nubi.platform.selfregulation.infrastructure.persistence.jpa.entities.DrawingPersistenceEntity;
import com.acme.nubi.platform.selfregulation.infrastructure.persistence.jpa.repositories.DrawingPersistenceRepository;
import com.acme.nubi.platform.shared.domain.exceptions.DomainRuleViolationException;
import com.acme.nubi.platform.shared.domain.exceptions.ResourceNotFoundException;
import java.time.Clock;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Galería de dibujos del niño: guarda lo que dibuja en el lienzo tranquilo. */
@Service
@Transactional
public class DrawingService {

    static final int MAX_DRAWINGS = 24;
    private static final int MAX_LENGTH = 600_000;

    private final DrawingPersistenceRepository drawings;
    private final ProfilesContextFacade profiles;
    private final Clock clock;

    public DrawingService(DrawingPersistenceRepository drawings, ProfilesContextFacade profiles, Clock clock) {
        this.drawings = drawings;
        this.profiles = profiles;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<DrawingPersistenceEntity> list(Long profileId) {
        requireProfile(profileId);
        return drawings.findAllByProfileIdOrderByCreatedAtDescIdDesc(profileId);
    }

    public DrawingPersistenceEntity save(Long profileId, String imageData) {
        requireProfile(profileId);
        if (imageData == null || !imageData.matches("^data:image/(png|jpeg);base64,[A-Za-z0-9+/=]+$")
                || imageData.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("The drawing must be a PNG or JPEG data URL of up to 600000 characters.");
        }
        if (drawings.countByProfileId(profileId) >= MAX_DRAWINGS) {
            throw new DomainRuleViolationException("The gallery is full. Delete a drawing to save another one.");
        }
        var drawing = new DrawingPersistenceEntity();
        drawing.setProfileId(profileId);
        drawing.setImageData(imageData);
        drawing.setCreatedAt(clock.instant());
        return drawings.save(drawing);
    }

    public void delete(Long profileId, Long drawingId) {
        var drawing = drawings.findById(drawingId)
                .filter(found -> found.getProfileId().equals(profileId))
                .orElseThrow(() -> new ResourceNotFoundException("Drawing", drawingId));
        drawings.delete(drawing);
    }

    private void requireProfile(Long profileId) {
        if (!profiles.existsActiveProfile(profileId)) {
            throw new ResourceNotFoundException("Profile", profileId);
        }
    }
}
