package com.acme.nubi.platform.profile.infrastructure.web;

import com.acme.nubi.platform.profile.application.dto.ProfileRequests.AcceptInvitationRequest;
import com.acme.nubi.platform.profile.application.dto.ProfileRequests.ResendInvitationRequest;
import com.acme.nubi.platform.profile.application.dto.ProfileResponses.InvitationResponse;
import com.acme.nubi.platform.profile.application.services.ProfileApplicationService;
import com.acme.nubi.platform.profile.domain.model.enums.InvitationStatus;
import com.acme.nubi.platform.shared.application.result.Result;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Gestión de invitaciones de afiliados (US-06).
 *
 * <p>Endpoints para invitar, aceptar (por token), reenviar, revocar y listar
 * invitaciones por estado. El token de invitación viaja en el correo de Brevo
 * y nunca se expone en el cuerpo de respuesta de la API.
 */
@RestController
@RequestMapping("/api/v1/invitations")
@RequiredArgsConstructor
public class InvitationController {

    private final ProfileApplicationService service;

    public static final String ACCOUNT_HEADER = ProfileController.ACCOUNT_HEADER;

    /** Invitar a un afiliado a un perfil (crea token y envía correo por Brevo). */
    @PostMapping("/{profileId}")
    public ResponseEntity<?> invite(
            @RequestHeader(ACCOUNT_HEADER) Long accountId,
            @PathVariable Long profileId,
            @Valid @RequestBody com.acme.nubi.platform.profile.application.dto.ProfileRequests.InviteCaregiverRequest request) {
        return ResultHttpResponse.created(service.inviteCaregiver(accountId, profileId, request));
    }

    /** Aceptar invitación mediante token de un solo uso (registro de afiliado). */
    @PostMapping("/accept")
    public ResponseEntity<?> acceptByToken(
            @RequestHeader(ACCOUNT_HEADER) Long accountId,
            @Valid @RequestBody AcceptInvitationRequest request) {
        return ResultHttpResponse.ok(service.acceptByToken(accountId, request.token()));
    }

    /** Listar invitaciones pendientes para la cuenta autenticada (por correo). */
    @GetMapping("/pending")
    public ResponseEntity<?> listPending(@RequestHeader(ACCOUNT_HEADER) Long accountId) {
        return ResponseEntity.ok(service.listPendingInvitations(accountId));
    }

    /** Listar invitaciones de un perfil por estado (PENDING, ACTIVE, REVOKED, EXPIRED). */
    @GetMapping("/{profileId}/by-status/{status}")
    public ResponseEntity<?> listByStatus(
            @RequestHeader(ACCOUNT_HEADER) Long accountId,
            @PathVariable Long profileId,
            @PathVariable InvitationStatus status) {
        List<InvitationResponse> invitations =
                service.listInvitationsByStatus(accountId, profileId, status);
        return ResponseEntity.ok(invitations);
    }

    /** Reenviar el correo de invitación con un nuevo token. */
    @PostMapping("/{profileId}/{caregiverId}/resend")
    public ResponseEntity<?> resend(
            @RequestHeader(ACCOUNT_HEADER) Long accountId,
            @PathVariable Long profileId,
            @PathVariable Long caregiverId) {
        return ResultHttpResponse.ok(
                service.resendInvitation(accountId, profileId, caregiverId));
    }

    /** Revocar una invitación o acceso de cuidador (PENDING, ACTIVE -> REVOKED). */
    @DeleteMapping("/{profileId}/{caregiverId}")
    public ResponseEntity<?> revoke(
            @RequestHeader(ACCOUNT_HEADER) Long accountId,
            @PathVariable Long profileId,
            @PathVariable Long caregiverId) {
        return ResultHttpResponse.ok(
                service.revokeCaregiver(accountId, profileId, caregiverId));
    }
}
