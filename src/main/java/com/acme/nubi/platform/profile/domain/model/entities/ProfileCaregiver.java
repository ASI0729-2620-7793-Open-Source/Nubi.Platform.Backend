package com.acme.nubi.platform.profile.domain.model.entities;

import com.acme.nubi.platform.profile.domain.errors.DomainRuleViolation;
import com.acme.nubi.platform.profile.domain.model.enums.CaregiverRole;
import com.acme.nubi.platform.profile.domain.model.enums.InvitationStatus;
import java.time.Instant;
import java.util.Base64;
import java.security.SecureRandom;

/**
 * Entidad. Cuidador asociado a un perfil (US-06).
 * Nace PENDING con solo el correo y accountId vacío; al aceptar pasa a ACTIVE.
 * El id es null mientras la entidad no se persiste (lo asigna la base de datos).
 */
public class ProfileCaregiver {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final Long id;
    private final Long accountId;
    private final String invitedEmail;
    private final CaregiverRole role;
    private final InvitationStatus status;
    private final Instant invitedAt;
    private final Instant acceptedAt;
    /** Hash SHA-256 del token de invitación de un solo uso. Nunca se guarda el token en claro. */
    private final String tokenHash;
    /** Fecha de vencimiento del token. Tras ella la invitación pasa a EXPIRED. */
    private final Instant expiresAt;
    /** Fecha en que se usó el token (una sola vez). */
    private final Instant usedAt;

    public ProfileCaregiver(
            Long id,
            Long accountId,
            String invitedEmail,
            CaregiverRole role,
            InvitationStatus status,
            Instant invitedAt,
            Instant acceptedAt,
            String tokenHash,
            Instant expiresAt,
            Instant usedAt) {
        this.id = id;
        this.accountId = accountId;
        this.invitedEmail = invitedEmail;
        this.role = role;
        this.status = status;
        this.invitedAt = invitedAt;
        this.acceptedAt = acceptedAt;
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
        this.usedAt = usedAt;
    }

    /** Invitación recién creada por el cuidador principal. Recibe el token plano generado por el servicio de aplicación. */
    public static ProfileCaregiver invited(String email, CaregiverRole role, String plainToken, Instant now) {
        if (email == null || email.isBlank()) {
            throw new DomainRuleViolation(
                    "caregiver.email.required", "El correo del cuidador es obligatorio.", "email");
        }
        if (plainToken == null || plainToken.isBlank()) {
            throw new DomainRuleViolation(
                    "caregiver.token.required", "El token de invitación es obligatorio.", "token");
        }
        String tokenHash = hashToken(plainToken);
        Instant expiresAt = now.plusSeconds(7 * 24 * 60 * 60); // 7 días
        return new ProfileCaregiver(
                null, null, email.trim(), role, InvitationStatus.PENDING, now, null,
                tokenHash, expiresAt, null);
    }

    /** Cuidador principal que crea el perfil: nace ACTIVE con su cuenta. */
    public static ProfileCaregiver primary(Long accountId, String email, Instant now) {
        return new ProfileCaregiver(
                null, accountId, email, CaregiverRole.PRIMARY, InvitationStatus.ACTIVE, now, now,
                null, null, null);
    }

    /** Genera un token seguro aleatorio de 32 bytes (256 bits). */
    private static String generateToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** Calcula el hash SHA-256 del token para almacenarlo de forma segura. */
    private static String hashToken(String token) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(token.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hash);
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no disponible", ex);
        }
    }

    /** Devuelve el token plano solo para el correo de invitación (nunca se guarda ni se registra). */
    // Este método solo se llama desde el servicio de aplicación justo después de crear la invitación.
    // El token plano no se expone en el dominio más allá de este punto.
    public String tokenHash() {
        return tokenHash;
    }

    public Long id() {
        return id;
    }

    public Long accountId() {
        return accountId;
    }

    public String invitedEmail() {
        return invitedEmail;
    }

    public CaregiverRole role() {
        return role;
    }

    public InvitationStatus status() {
        return status;
    }

    public Instant invitedAt() {
        return invitedAt;
    }

    public Instant acceptedAt() {
        return acceptedAt;
    }

    public String getTokenHash() {
        return tokenHash;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getUsedAt() {
        return usedAt;
    }

    public boolean isPrincipal() {
        return role == CaregiverRole.PRIMARY;
    }

    public boolean isActive() {
        return status == InvitationStatus.ACTIVE;
    }

    /** Indica si el token todavía no expiró ni fue usado. */
    public boolean isTokenValid(Instant now) {
        return status == InvitationStatus.PENDING
                && tokenHash != null
                && expiresAt != null
                && now.isBefore(expiresAt)
                && usedAt == null;
    }

    /** Reasigna el id generado por la persistencia tras guardar. */
    public ProfileCaregiver withId(Long persistedId) {
        if (this.id != null) {
            return this;
        }
        return new ProfileCaregiver(
                persistedId, accountId, invitedEmail, role, status, invitedAt, acceptedAt,
                tokenHash, expiresAt, usedAt);
    }

    /** Comando "Aceptar invitación": PENDING -> ACTIVE con la cuenta que acepta. Valida el token si se proporciona. */
    public ProfileCaregiver accept(Long acceptingAccountId, String token, Instant now) {
        if (token != null && !token.isBlank()) {
            if (!isTokenValid(now)) {
                throw DomainRuleViolation.conflict(
                        "caregiver.invitation.notPending",
                        "La invitación ya no está pendiente o el token expiró.",
                        "status");
            }
            if (!matchesToken(token)) {
                throw DomainRuleViolation.conflict(
                        "caregiver.invitation.invalidToken",
                        "El token de invitación no es válido.",
                        "token");
            }
        } else if (status != InvitationStatus.PENDING) {
            throw DomainRuleViolation.conflict(
                    "caregiver.invitation.notPending",
                    "La invitación ya no está pendiente.",
                    "status");
        }
        if (acceptingAccountId == null) {
            throw new DomainRuleViolation(
                    "caregiver.account.required", "Falta la cuenta que acepta la invitación.",
                    "accountId");
        }
        return new ProfileCaregiver(
                id,
                acceptingAccountId,
                invitedEmail,
                role,
                InvitationStatus.ACTIVE,
                invitedAt,
                now,
                tokenHash,
                expiresAt,
                now);
    }

    /** Comando "Revocar acceso": el principal nunca se revoca (regla 1). */
    public ProfileCaregiver revoke() {
        if (isPrincipal()) {
            throw DomainRuleViolation.conflict(
                    "caregiver.principal.notRevocable",
                    "El cuidador principal no puede ser revocado.",
                    null);
        }
        if (status != InvitationStatus.ACTIVE && status != InvitationStatus.PENDING) {
            throw DomainRuleViolation.conflict(
                    "caregiver.notActive",
                    "Solo se puede revocar un cuidador activo o pendiente.",
                    "status");
        }
        return new ProfileCaregiver(
                id, accountId, invitedEmail, role, InvitationStatus.REVOKED, invitedAt, acceptedAt,
                tokenHash, expiresAt, usedAt);
    }

    /** Marca la invitación como vencida. */
    public ProfileCaregiver expire() {
        if (status == InvitationStatus.ACTIVE || status == InvitationStatus.REVOKED) {
            return this;
        }
        return new ProfileCaregiver(
                id, accountId, invitedEmail, role, InvitationStatus.EXPIRED, invitedAt, acceptedAt,
                tokenHash, expiresAt, usedAt);
    }

    /** Comando "Reenviar invitación": recibe un nuevo token generado por el servicio de aplicación. */
    public ProfileCaregiver resend(String plainToken, Instant now) {
        if (status != InvitationStatus.PENDING && status != InvitationStatus.EXPIRED) {
            throw DomainRuleViolation.conflict(
                    "caregiver.invitation.notResendable",
                    "Solo se pueden reenviar invitaciones pendientes o vencidas.",
                    "status");
        }
        if (plainToken == null || plainToken.isBlank()) {
            throw new DomainRuleViolation(
                    "caregiver.token.required", "El token de invitación es obligatorio.", "token");
        }
        String tokenHash = hashToken(plainToken);
        Instant expiresAt = now.plusSeconds(7 * 24 * 60 * 60); // 7 días
        return new ProfileCaregiver(
                id, accountId, invitedEmail, role, InvitationStatus.PENDING, now, null,
                tokenHash, expiresAt, null);
    }

    private boolean matchesToken(String token) {
        if (token == null || tokenHash == null) {
            return false;
        }
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(token.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            String providedHash = Base64.getEncoder().encodeToString(hash);
            return java.util.Arrays.equals(providedHash.getBytes(), tokenHash.getBytes());
        } catch (java.security.NoSuchAlgorithmException ex) {
            return false;
        }
    }
}
