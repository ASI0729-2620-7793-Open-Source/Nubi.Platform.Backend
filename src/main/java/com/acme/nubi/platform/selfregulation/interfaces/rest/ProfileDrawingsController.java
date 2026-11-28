package com.acme.nubi.platform.selfregulation.interfaces.rest;

import com.acme.nubi.platform.selfregulation.application.internal.DrawingService;
import com.acme.nubi.platform.selfregulation.infrastructure.persistence.jpa.entities.DrawingPersistenceEntity;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/profiles/{profileId}/drawings")
@Tag(name = "Drawings", description = "Gallery of calm drawings (Self-Regulation)")
public class ProfileDrawingsController {

    private final DrawingService service;

    public ProfileDrawingsController(DrawingService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Get the drawings of a profile, newest first")
    public List<DrawingResource> list(@PathVariable Long profileId) {
        return service.list(profileId).stream().map(DrawingResource::from).toList();
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Save a drawing in the gallery")
    public ResponseEntity<DrawingResource> save(@PathVariable Long profileId,
                                                @RequestBody SaveDrawingResource resource) {
        var saved = service.save(profileId, resource.imageData());
        return ResponseEntity.status(HttpStatus.CREATED).body(DrawingResource.from(saved));
    }

    @DeleteMapping("/{drawingId}")
    @Operation(summary = "Delete a drawing")
    public ResponseEntity<Void> delete(@PathVariable Long profileId, @PathVariable Long drawingId) {
        service.delete(profileId, drawingId);
        return ResponseEntity.noContent().build();
    }

    public record SaveDrawingResource(String imageData) {
    }

    public record DrawingResource(Long id, Long profileId, String imageData, Instant createdAt) {

        static DrawingResource from(DrawingPersistenceEntity drawing) {
            return new DrawingResource(drawing.getId(), drawing.getProfileId(), drawing.getImageData(),
                    drawing.getCreatedAt());
        }
    }
}
