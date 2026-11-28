package com.acme.nubi.platform.selfregulation.interfaces.rest;

import com.acme.nubi.platform.selfregulation.domain.model.valueobjects.CalmEffectiveness;
import com.acme.nubi.platform.selfregulation.domain.repositories.CalmSessionRepository;
import com.acme.nubi.platform.selfregulation.interfaces.rest.resources.CalmSessionResource;
import com.acme.nubi.platform.selfregulation.interfaces.rest.transform.CalmSessionResourceFromEntityAssembler;
import com.acme.nubi.platform.shared.domain.exceptions.DomainRuleViolationException;
import com.acme.nubi.platform.shared.domain.exceptions.ResourceNotFoundException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/calm-sessions")
@Tag(name = "Calm Sessions")
public class CalmSessionEffectivenessController {

    private final CalmSessionRepository sessions;

    public CalmSessionEffectivenessController(CalmSessionRepository sessions) {
        this.sessions = sessions;
    }

    @PutMapping(value = "/{calmSessionId}/effectiveness", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Record how much a finished calm session helped")
    @Transactional
    public CalmSessionResource rate(@PathVariable Long calmSessionId, @RequestBody RateResource resource) {
        if (resource.effectiveness() == null) {
            throw new IllegalArgumentException("The effectiveness is required.");
        }
        var session = sessions.findById(calmSessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Calm session", calmSessionId));
        if (session.isOpen()) {
            throw new DomainRuleViolationException("Only a finished session can be rated.");
        }
        session.rate(resource.effectiveness());
        return CalmSessionResourceFromEntityAssembler.toResourceFromEntity(sessions.save(session));
    }

    public record RateResource(CalmEffectiveness effectiveness) {
    }
}
