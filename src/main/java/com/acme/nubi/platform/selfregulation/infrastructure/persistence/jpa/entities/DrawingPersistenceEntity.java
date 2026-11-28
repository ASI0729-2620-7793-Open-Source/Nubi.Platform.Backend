package com.acme.nubi.platform.selfregulation.infrastructure.persistence.jpa.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "drawings", indexes = @Index(name = "ix_drawings_profile_id", columnList = "profile_id"))
@Getter
@Setter
@NoArgsConstructor
public class DrawingPersistenceEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Referencia lógica a Perfil y Personalización, sin clave foránea. */
    @Column(name = "profile_id", nullable = false)
    private Long profileId;

    /** Imagen como data URL (JPEG o PNG). */
    @Lob
    @Column(name = "image_data", nullable = false, length = 700000)
    private String imageData;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
