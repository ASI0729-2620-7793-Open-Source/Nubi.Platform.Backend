package com.acme.nubi.platform.profile.application.services;

import com.acme.nubi.platform.profile.application.dto.ProfileRequests.AcceptInvitationRequest;
import com.acme.nubi.platform.profile.application.dto.ProfileRequests.ResendInvitationRequest;
import com.acme.nubi.platform.profile.application.dto.ProfileResponses.InvitationResponse;
import com.acme.nubi.platform.iam.interfaces.acl.IamContextFacade;
import com.acme.nubi.platform.profile.application.dto.ProfileRequests.CreateProfileRequest;
import com.acme.nubi.platform.profile.application.dto.ProfileRequests.InviteCaregiverRequest;
import com.acme.nubi.platform.profile.application.dto.ProfileRequests.LinkTrustedContactRequest;
import com.acme.nubi.platform.profile.application.dto.ProfileRequests.ReorderTrustedContactsRequest;
import com.acme.nubi.platform.profile.application.dto.ProfileRequests.UpdateDiagnosisRequest;
import com.acme.nubi.platform.profile.application.dto.ProfileRequests.UpdatePhotoRequest;
import com.acme.nubi.platform.profile.application.dto.ProfileRequests.UpdateProfileRequest;
import com.acme.nubi.platform.profile.application.dto.ProfileRequests.UpdateSensoryProfileRequest;
import com.acme.nubi.platform.profile.application.dto.ProfileResponses.CaregiverResponse;
import com.acme.nubi.platform.profile.application.dto.ProfileResponses.DiagnosisResponse;
import com.acme.nubi.platform.profile.application.dto.ProfileResponses.ProfileResponse;
import com.acme.nubi.platform.profile.application.dto.ProfileResponses.SensoryProfileResponse;
import com.acme.nubi.platform.profile.application.dto.ProfileResponses.TrustedContactResponse;
import com.acme.nubi.platform.profile.application.errors.BusinessError;
import com.acme.nubi.platform.profile.application.errors.DomainGuard;
import com.acme.nubi.platform.profile.domain.errors.DomainRuleViolation;
import com.acme.nubi.platform.profile.domain.model.aggregates.NeurodivergentProfile;
import com.acme.nubi.platform.profile.domain.model.aggregates.Subscription;
import com.acme.nubi.platform.profile.domain.model.entities.ProfileCaregiver;
import com.acme.nubi.platform.profile.domain.model.entities.TrustedContact;
import com.acme.nubi.platform.profile.domain.model.enums.CaregiverRole;
import com.acme.nubi.platform.profile.domain.model.enums.ConditionType;
import com.acme.nubi.platform.profile.domain.model.enums.InvitationStatus;
import com.acme.nubi.platform.profile.domain.model.valueobjects.DeclaredDiagnosis;
import com.acme.nubi.platform.profile.domain.model.valueobjects.PlanLimits;
import com.acme.nubi.platform.profile.domain.model.valueobjects.SensoryProfile;
import com.acme.nubi.platform.profile.domain.repository.ProfileRepository;
import com.acme.nubi.platform.profile.domain.repository.SubscriptionRepository;
import com.acme.nubi.platform.shared.application.result.Result;
import com.acme.nubi.platform.shared.domain.model.aggregates.AbstractDomainAggregateRoot;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Casos de uso del perfil (US-01 a US-06).
 *
 * <p>Cada mÃ©todo devuelve {@code Result<T, BusinessError>} en lugar de lanzar
 * excepciones: el controlador traduce el error al cÃ³digo HTTP correspondiente.
 */
@Service
@RequiredArgsConstructor
public class ProfileApplicationService {

    private static final SecureRandom TOKEN_RANDOM = new SecureRandom();

    private final ProfileRepository profileRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final IamContextFacade iam;
    private final CaregiverInvitationNotifier invitationNotifier;

    // -------------------------------------------------------------------
    // US-01 â€” Crear y consultar
    // -------------------------------------------------------------------

    @Transactional
    public Result<ProfileResponse, BusinessError> create(
            Long accountId, CreateProfileRequest request) {
        // Regla de negocio: una cuenta acompaÃ±a a un Ãºnico niÃ±o con autismo.
        int ownedProfiles = profileRepository.findByAccountId(accountId).size();
        if (ownedProfiles >= PlanLimits.SINGLE_CHILD) {
            return Result.failure(BusinessError.conflict(
                    "profile.single.child",
                    "Tu cuenta ya acompaÃ±a a un niÃ±o. Nubi permite un solo perfil por cuenta."));
        }
        subscriptionFor(accountId);

        ProfileCaregiver primary =
                ProfileCaregiver.primary(accountId, request.primaryCaregiverEmail(), Instant.now());
        Result<NeurodivergentProfile, BusinessError> created = DomainGuard.guard(() ->
                NeurodivergentProfile.create(
                        request.firstName(),
                        request.lastName(),
                        request.nickname(),
                        request.age(),
                        request.gender(),
                        request.communicativeNeed(),
                        primary,
                        Instant.now())
                        // Todo perfil nace con el diagnÃ³stico de autismo declarado.
                        .declareDiagnosis(DeclaredDiagnosis.autism()));
        return persist(created);
    }

    /** Perfiles donde la cuenta es cuidador principal (US-01). */
    @Transactional(readOnly = true)
    public List<ProfileResponse> listOwned(Long accountId) {
        return profileRepository.findByAccountId(accountId).stream()
                .map(ProfileResponse::from)
                .toList();
    }

    /** Perfiles donde la cuenta participa, incluidos los que cuida por invitaciÃ³n. */
    @Transactional(readOnly = true)
    public List<ProfileResponse> listAccessible(Long accountId) {
        return profileRepository.findByCaregiverAccountId(accountId).stream()
                .map(ProfileResponse::from)
                .toList();
    }

    /** Invitaciones que la cuenta todavÃ­a no aceptÃ³, buscadas por su correo (US-06). */
    @Transactional(readOnly = true)
    public List<InvitationResponse> listPendingInvitations(Long accountId) {
        String email = iam.fetchEmail(accountId).orElse(null);
        if (email == null) {
            return List.of();
        }
        Instant now = Instant.now();
        return profileRepository.findByPendingInvitationEmail(email).stream()
                .flatMap(profile -> profile.caregivers().stream()
                        .filter(caregiver -> caregiver.status() == InvitationStatus.PENDING
                                && email.equalsIgnoreCase(caregiver.invitedEmail()))
                        .map(caregiver -> new InvitationResponse(
                                profile.id(), caregiver.id(), profile.displayName(),
                                caregiver.role().name(), caregiver.status().name(),
                                caregiver.invitedAt(), caregiver.getExpiresAt())))
                .toList();
    }

    /** Invitaciones de un perfil filtradas por estado (para el listado de administraciÃ³n). */
    @Transactional(readOnly = true)
    public List<InvitationResponse> listInvitationsByStatus(
            Long accountId, Long profileId, InvitationStatus status) {
        Result<NeurodivergentProfile, BusinessError> loaded = loadFor(accountId, profileId);
        if (loaded.isFailure()) {
            return List.of();
        }
        NeurodivergentProfile profile = loaded.success().orElseThrow();
        return profile.caregivers().stream()
                .filter(caregiver -> caregiver.status() == status)
                .map(caregiver -> new InvitationResponse(
                        profile.id(), caregiver.id(), profile.displayName(),
                        caregiver.role().name(), caregiver.status().name(),
                        caregiver.invitedAt(), caregiver.getExpiresAt()))
                .toList();
    }

    /** Acepta una invitaciÃ³n usando su token de un solo uso (registro de afiliado). */
    @Transactional
    public Result<CaregiverResponse, BusinessError> acceptByToken(
            Long accountId, String token) {
        if (token == null || token.isBlank()) {
            return Result.failure(BusinessError.validation(
                    "token", "invitation.token.blank", "Falta el token de invitaciÃ³n."));
        }
        Instant now = Instant.now();
        List<NeurodivergentProfile> profiles =
                profileRepository.findByCaregiverTokenHash(hashToken(token));
        if (profiles.isEmpty()) {
            return Result.failure(BusinessError.notFound(
                    "invitation.notFound", "La invitaciÃ³n no existe o ya fue utilizada."));
        }
        // DeberÃ­a haber exactamente un perfil con ese token (token de un solo uso)
        NeurodivergentProfile profile = profiles.get(0);
        ProfileCaregiver caregiver = profile.caregivers().stream()
                .filter(c -> c.getTokenHash() != null
                        && c.getTokenHash().equals(hashToken(token)))
                .findFirst()
                .orElseThrow(() -> DomainRuleViolation.notFound(
                        "invitation.notFound", "La invitaciÃ³n no existe."));

        if (!caregiver.isTokenValid(now)) {
            return Result.failure(BusinessError.conflict(
                    "invitation.expired", "La invitaciÃ³n ha expirado o ya fue utilizada."));
        }

        // Validar que el correo de la cuenta que acepta coincida con el invitado
        String email = iam.fetchEmail(accountId).orElse(null);
        if (email == null || !email.equalsIgnoreCase(caregiver.invitedEmail())) {
            return Result.failure(BusinessError.conflict(
                    "invitation.email.mismatch",
                    "La invitaciÃ³n corresponde a otro correo: " + caregiver.invitedEmail()));
        }

        Result<NeurodivergentProfile, BusinessError> accepted = DomainGuard.guard(() ->
                profile.acceptCaregiver(caregiver.id(), token, accountId, now));
        if (accepted.isFailure()) {
            return Result.failure(accepted.failure().orElseThrow());
        }

        Result<ProfileResponse, BusinessError> persisted = persist(accepted);
        if (persisted.isFailure()) {
            return Result.failure(persisted.failure().orElseThrow());
        }

        ProfileResponse response = persisted.success().orElseThrow();
        return response.caregivers().stream()
                .filter(c -> c.id().equals(caregiver.id()))
                .findFirst()
                .<Result<CaregiverResponse, BusinessError>>map(Result::success)
                .orElseGet(() -> Result.failure(BusinessError.notFound(
                        "caregiver.notFound", "El cuidador no pertenece a este perfil.")));
    }

    /** ReenvÃ­a el correo de invitaciÃ³n con un nuevo token. */
    @Transactional
    public Result<CaregiverResponse, BusinessError> resendInvitation(
            Long accountId, Long profileId, Long caregiverId) {
        Result<NeurodivergentProfile, BusinessError> loaded = loadFor(accountId, profileId);
        if (loaded.isFailure()) {
            return Result.failure(loaded.failure().orElseThrow());
        }
        NeurodivergentProfile profile = loaded.success().orElseThrow();

        ProfileCaregiver caregiver = profile.findCaregiver(caregiverId);
        if (caregiver.isPrincipal()) {
            return Result.failure(BusinessError.conflict(
                    "caregiver.principal.notRevocable",
                    "El cuidador principal no puede ser reenviado.",
                    "role"));
        }

        String plainToken = generateToken();
        Instant now = Instant.now();
        Result<NeurodivergentProfile, BusinessError> resent = DomainGuard.guard(() ->
                profile.resendCaregiver(caregiverId, plainToken, now));
        if (resent.isFailure()) {
            return Result.failure(resent.failure().orElseThrow());
        }

        Result<ProfileResponse, BusinessError> persisted = persist(resent);
        if (persisted.isFailure()) {
            return Result.failure(persisted.failure().orElseThrow());
        }

        ProfileResponse response = persisted.success().orElseThrow();
        CaregiverResponse created = response.caregivers().stream()
                .filter(c -> c.id().equals(caregiverId))
                .findFirst()
                .orElseThrow(() -> DomainRuleViolation.notFound(
                        "caregiver.notFound", "El cuidador no pertenece a este perfil."));

        // Reenviar correo (best effort)
        invitationNotifier.notify(profile, created, roleLabel(caregiver.role()), plainToken);

        return Result.success(created);
    }

    @Transactional(readOnly = true)
    public Result<ProfileResponse, BusinessError> get(Long accountId, Long profileId) {
        return DomainGuard.map(loadFor(accountId, profileId), ProfileResponse::from);
    }

    // -------------------------------------------------------------------
    // US-02 â€” Editar ficha general
    // -------------------------------------------------------------------

    @Transactional
    public Result<ProfileResponse, BusinessError> update(
            Long accountId, Long profileId, UpdateProfileRequest request) {
        Result<NeurodivergentProfile, BusinessError> loaded = loadFor(accountId, profileId);
        if (loaded.isFailure()) {
            return Result.failure(loaded.failure().orElseThrow());
        }
        NeurodivergentProfile profile = loaded.success().orElseThrow();
        return persist(DomainGuard.guard(() ->
                profile.updateGeneral(
                        request.firstName(),
                        request.lastName(),
                        request.nickname(),
                        request.age(),
                        request.gender(),
                        request.communicativeNeed())));
    }

    // -------------------------------------------------------------------
    // US-03 â€” Sensibilidades sensoriales
    // -------------------------------------------------------------------

    @Transactional(readOnly = true)
    public Result<SensoryProfileResponse, BusinessError> getSensitivities(
            Long accountId, Long profileId) {
        return DomainGuard.map(loadFor(accountId, profileId), profile -> {
            SensoryProfile sensory = profile.sensoryProfile();
            return SensoryProfileResponse.from(
                    sensory == null ? SensoryProfile.withDefaultValues() : sensory);
        });
    }

    @Transactional
    public Result<SensoryProfileResponse, BusinessError> updateSensitivities(
            Long accountId, Long profileId, UpdateSensoryProfileRequest request) {
        Result<NeurodivergentProfile, BusinessError> loaded = loadFor(accountId, profileId);
        if (loaded.isFailure()) {
            return Result.failure(loaded.failure().orElseThrow());
        }
        NeurodivergentProfile profile = loaded.success().orElseThrow();
        SensoryProfile sensory = new SensoryProfile(
                request.auditory(),
                request.visual(),
                request.tactile(),
                request.lowStimulationEnabled(),
                request.prioritizeVisuals(),
                request.confirmAudio());
        Result<NeurodivergentProfile, BusinessError> updated =
                DomainGuard.guard(() -> profile.registerSensitivities(sensory));
        Result<ProfileResponse, BusinessError> saved = persist(updated);
        return DomainGuard.map(saved, ProfileResponse::sensoryProfile);
    }

    // -------------------------------------------------------------------
    // US-04 â€” DiagnÃ³stico declarado
    // -------------------------------------------------------------------

    @Transactional(readOnly = true)
    public Result<DiagnosisResponse, BusinessError> getDiagnosis(
            Long accountId, Long profileId) {
        return DomainGuard.flatMap(
                loadFor(accountId, profileId),
                profile -> profile.diagnosis() == null
                        ? Result.failure(BusinessError.notFound(
                                "diagnosis.notFound", "El perfil no tiene diagnÃ³stico declarado."))
                        : Result.success(DiagnosisResponse.from(profile.diagnosis())));
    }

    @Transactional
    public Result<DiagnosisResponse, BusinessError> updateDiagnosis(
            Long accountId, Long profileId, UpdateDiagnosisRequest request) {
        Result<NeurodivergentProfile, BusinessError> loaded = loadFor(accountId, profileId);
        if (loaded.isFailure()) {
            return Result.failure(loaded.failure().orElseThrow());
        }
        NeurodivergentProfile profile = loaded.success().orElseThrow();
        Result<DeclaredDiagnosis, BusinessError> diagnosis = DomainGuard.guard(() ->
                new DeclaredDiagnosis(
                        request.condition() == null ? ConditionType.ASD : request.condition(),
                        request.customDescription(),
                        request.diagnosedBy(),
                        request.diagnosisDate(),
                        request.professionalNotes()));
        if (diagnosis.isFailure()) {
            return Result.failure(diagnosis.failure().orElseThrow());
        }
        Result<ProfileResponse, BusinessError> saved =
                persist(DomainGuard.guard(() -> profile.declareDiagnosis(diagnosis.success().orElseThrow())));
        return DomainGuard.map(saved, ProfileResponse::diagnosis);
    }

    // -------------------------------------------------------------------
    // US-05 â€” Foto de perfil
    // -------------------------------------------------------------------

    @Transactional
    public Result<ProfileResponse, BusinessError> updatePhoto(
            Long accountId, Long profileId, UpdatePhotoRequest request) {
        Result<NeurodivergentProfile, BusinessError> loaded = loadFor(accountId, profileId);
        if (loaded.isFailure()) {
            return Result.failure(loaded.failure().orElseThrow());
        }
        NeurodivergentProfile profile = loaded.success().orElseThrow();
        return persist(DomainGuard.guard(() -> profile.changePhoto(request.photoUrl())));
    }

    // -------------------------------------------------------------------
    // US-06 â€” Cuidadores asociados
    // -------------------------------------------------------------------

    @Transactional(readOnly = true)
    public Result<List<CaregiverResponse>, BusinessError> listCaregivers(
            Long accountId, Long profileId) {
        return DomainGuard.map(
                loadFor(accountId, profileId),
                profile -> profile.caregivers().stream()
                        .map(CaregiverResponse::from)
                        .toList());
    }

    @Transactional
    public Result<CaregiverResponse, BusinessError> inviteCaregiver(
            Long accountId, Long profileId, InviteCaregiverRequest request) {
        Result<NeurodivergentProfile, BusinessError> loaded = loadFor(accountId, profileId);
        if (loaded.isFailure()) {
            return Result.failure(loaded.failure().orElseThrow());
        }
        NeurodivergentProfile profile = loaded.success().orElseThrow();

        // Generar token seguro de un solo uso para la invitaciÃ³n
        String plainToken = generateToken();
        Result<NeurodivergentProfile, BusinessError> invited = DomainGuard.guard(() ->
                profile.inviteCaregiver(request.email(), request.role(), plainToken));
        if (invited.isFailure()) {
            return Result.failure(invited.failure().orElseThrow());
        }

        // El lÃ­mite se evalÃºa sobre el estado previo, despuÃ©s de validar el correo.
        Subscription subscription = subscriptionFor(accountId);
        if (!subscription.allowsAnotherCaregiver(profile.caregiversInUse())) {
            return Result.failure(BusinessError.conflict(
                    "subscription.caregiver.limit",
                    "El plan "
                            + subscription.plan()
                            + " permite hasta "
                            + subscription.limits().maxCaregiversPerProfile()
                            + " cuidadores por perfil."));
        }

        Result<CaregiverResponse, BusinessError> created = DomainGuard.flatMap(
                persist(invited), response -> caregiverByEmail(response, request.email()));

        // El correo es best effort: la invitaciÃ³n ya quedÃ³ guardada, asÃ­ que un
        // fallo de Brevo solo se registra y no revierte la operaciÃ³n.
        created.success().ifPresent(caregiver -> {
            invitationNotifier.notify(profile, caregiver, roleLabel(request.role()), plainToken);
        });

        return created;
    }

    /** Nombre legible del rol para los asuntos y cuerpos de correo. */
    private static String roleLabel(CaregiverRole role) {
        return switch (role) {
            case PRIMARY -> "cuidador principal";
            case CAREGIVER -> "cuidador";
            case THERAPIST -> "terapeuta";
        };
    }

    /** El cuidador invitado acepta con su propia cuenta: no necesita acceso previo. */
    @Transactional
    public Result<CaregiverResponse, BusinessError> acceptCaregiver(
            Long accountId, Long profileId, Long caregiverId) {
        Instant now = Instant.now();
        Result<NeurodivergentProfile, BusinessError> loaded = loadIfExists(profileId);
        if (loaded.isFailure()) {
            return Result.failure(loaded.failure().orElseThrow());
        }
        NeurodivergentProfile profile = loaded.success().orElseThrow();
        // Solo la cuenta del correo invitado puede aceptar la invitaciÃ³n.
        String email = iam.fetchEmail(accountId).orElse(null);
        boolean someoneElse = email != null && ProfileResponse.from(profile).caregivers().stream()
                .anyMatch(caregiver -> caregiverId.equals(caregiver.id())
                        && !email.equalsIgnoreCase(caregiver.invitedEmail()));
        if (someoneElse) {
            return Result.failure(BusinessError.conflict(
                    "caregiver.invitation.otherAccount",
                    "La invitaciÃ³n corresponde a otro correo."));
        }
        Result<NeurodivergentProfile, BusinessError> accepted = DomainGuard.guard(() ->
                profile.acceptCaregiver(caregiverId, null, accountId, now));
        return DomainGuard.flatMap(
                persist(accepted), response -> caregiverById(response, caregiverId));
    }

    @Transactional
    public Result<CaregiverResponse, BusinessError> revokeCaregiver(
            Long accountId, Long profileId, Long caregiverId) {
        Result<NeurodivergentProfile, BusinessError> loaded = loadFor(accountId, profileId);
        if (loaded.isFailure()) {
            return Result.failure(loaded.failure().orElseThrow());
        }
        NeurodivergentProfile profile = loaded.success().orElseThrow();
        Result<NeurodivergentProfile, BusinessError> revoked = DomainGuard.guard(() ->
                profile.revokeCaregiver(caregiverId));
        return DomainGuard.flatMap(
                persist(revoked), response -> caregiverById(response, caregiverId));
    }

    // -------------------------------------------------------------------
    // Contactos de confianza
    // -------------------------------------------------------------------

    @Transactional(readOnly = true)
    public Result<List<TrustedContactResponse>, BusinessError> listTrustedContacts(
            Long accountId, Long profileId) {
        return DomainGuard.map(
                loadFor(accountId, profileId),
                profile -> profile.trustedContacts().stream()
                        .map(TrustedContactResponse::from)
                        .toList());
    }

    @Transactional
    public Result<TrustedContactResponse, BusinessError> linkTrustedContact(
            Long accountId, Long profileId, LinkTrustedContactRequest request) {
        Result<NeurodivergentProfile, BusinessError> loaded = loadFor(accountId, profileId);
        if (loaded.isFailure()) {
            return Result.failure(loaded.failure().orElseThrow());
        }
        NeurodivergentProfile profile = loaded.success().orElseThrow();
        Result<TrustedContact, BusinessError> contact = DomainGuard.guard(() ->
                new TrustedContact(
                        null,
                        request.fullName(),
                        request.phone(),
                        request.email(),
                        request.relationship(),
                        request.priorityOrder()));
        if (contact.isFailure()) {
            return Result.failure(contact.failure().orElseThrow());
        }
        Result<NeurodivergentProfile, BusinessError> linked = DomainGuard.guard(() ->
                profile.linkTrustedContact(contact.success().orElseThrow()));
        return DomainGuard.flatMap(
                persist(linked), response -> contactByPriority(response, request.priorityOrder()));
    }

    @Transactional
    public Result<List<TrustedContactResponse>, BusinessError> reorderTrustedContacts(
            Long accountId, Long profileId, ReorderTrustedContactsRequest request) {
        Result<NeurodivergentProfile, BusinessError> loaded = loadFor(accountId, profileId);
        if (loaded.isFailure()) {
            return Result.failure(loaded.failure().orElseThrow());
        }
        NeurodivergentProfile profile = loaded.success().orElseThrow();
        Result<NeurodivergentProfile, BusinessError> reordered = DomainGuard.guard(() ->
                profile.reorderTrustedContacts(request.order()));
        return DomainGuard.map(persist(reordered), ProfileResponse::trustedContacts);
    }

    @Transactional
    public Result<List<TrustedContactResponse>, BusinessError> removeTrustedContact(
            Long accountId, Long profileId, Long contactId) {
        Result<NeurodivergentProfile, BusinessError> loaded = loadFor(accountId, profileId);
        if (loaded.isFailure()) {
            return Result.failure(loaded.failure().orElseThrow());
        }
        NeurodivergentProfile profile = loaded.success().orElseThrow();
        Result<NeurodivergentProfile, BusinessError> removed = DomainGuard.guard(() ->
                profile.removeTrustedContact(contactId));
        return DomainGuard.map(persist(removed), ProfileResponse::trustedContacts);
    }

    /** Archivar (DELETE lÃ³gico): el perfil deja de estar activo (US-01). */
    @Transactional
    public Result<ProfileResponse, BusinessError> archive(Long accountId, Long profileId) {
        Result<NeurodivergentProfile, BusinessError> loaded = loadFor(accountId, profileId);
        if (loaded.isFailure()) {
            return Result.failure(loaded.failure().orElseThrow());
        }
        NeurodivergentProfile profile = loaded.success().orElseThrow();
        return persist(DomainGuard.guard(profile::archive));
    }

    // -------------------------------------------------------------------
    // Internos
    // -------------------------------------------------------------------

    /** Carga el perfil y exige que la cuenta sea cuidador activo. */
    private Result<NeurodivergentProfile, BusinessError> loadFor(
            Long accountId, Long profileId) {
        Result<NeurodivergentProfile, BusinessError> found = loadIfExists(profileId);
        if (found.isFailure()) {
            return found;
        }
        NeurodivergentProfile profile = found.success().orElseThrow();
        if (!profile.isActiveCaregiver(accountId)) {
            // No se revela la existencia del perfil a cuentas ajenas.
            return Result.failure(BusinessError.notFound(
                    "profile.notAccessible",
                    "El perfil no existe o no estÃ¡ disponible para esta cuenta."));
        }
        return found;
    }

    private Result<NeurodivergentProfile, BusinessError> loadIfExists(Long profileId) {
        return profileRepository.findById(profileId)
                .<Result<NeurodivergentProfile, BusinessError>>map(Result::success)
                .orElseGet(() -> Result.failure(BusinessError.notFound(
                        "profile.notFound", "El perfil no existe.")));
    }

    /** Guarda el agregado y publica los eventos de dominio que haya emitido. */
    private Result<ProfileResponse, BusinessError> persist(
            Result<NeurodivergentProfile, BusinessError> source) {
        if (source.isFailure()) {
            return Result.failure(source.failure().orElseThrow());
        }
        NeurodivergentProfile profile = source.success().orElseThrow();
        return DomainGuard.guard(() -> {
            NeurodivergentProfile saved = profileRepository.save(profile);
            publishEvents(profile);
            return ProfileResponse.from(saved);
        });
    }

    private void publishEvents(AbstractDomainAggregateRoot aggregate) {
        aggregate.pullDomainEvents().forEach(eventPublisher::publishEvent);
    }

    /** SuscripciÃ³n vigente de la cuenta; si no existe, nace FREEMIUM. */
    private Subscription subscriptionFor(Long accountId) {
        return subscriptionRepository.findByAccountId(accountId)
                .orElseGet(() -> subscriptionRepository.save(
                        Subscription.freemium(accountId, Instant.now())));
    }

    private static Result<CaregiverResponse, BusinessError> caregiverById(
            ProfileResponse response, Long caregiverId) {
        return response.caregivers().stream()
                .filter(caregiver -> caregiverId.equals(caregiver.id()))
                .findFirst()
                .<Result<CaregiverResponse, BusinessError>>map(Result::success)
                .orElseGet(() -> Result.failure(BusinessError.notFound(
                        "caregiver.notFound", "El cuidador no pertenece a este perfil.")));
    }

    private static Result<CaregiverResponse, BusinessError> caregiverByEmail(
            ProfileResponse response, String email) {
        return response.caregivers().stream()
                .filter(caregiver -> caregiver.invitedEmail() != null
                        && caregiver.invitedEmail().equalsIgnoreCase(email))
                .reduce((first, second) -> second)
                .<Result<CaregiverResponse, BusinessError>>map(Result::success)
                .orElseGet(() -> Result.failure(BusinessError.notFound(
                        "caregiver.notFound", "No se pudo registrar el cuidador.")));
    }

    private static Result<TrustedContactResponse, BusinessError> contactByPriority(
            ProfileResponse response, int priorityOrder) {
        return response.trustedContacts().stream()
                .filter(contact -> contact.priorityOrder() == priorityOrder)
                .findFirst()
                .<Result<TrustedContactResponse, BusinessError>>map(Result::success)
                .orElseGet(() -> Result.failure(BusinessError.notFound(
                        "contact.notFound", "No se pudo registrar el contacto.")));
    }

    private static String generateToken() {
        byte[] bytes = new byte[32];
        TOKEN_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hashToken(String token) {
        try {
            java.security.MessageDigest digest =
                    java.security.MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(token.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hash);
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no disponible", ex);
        }
    }
}
