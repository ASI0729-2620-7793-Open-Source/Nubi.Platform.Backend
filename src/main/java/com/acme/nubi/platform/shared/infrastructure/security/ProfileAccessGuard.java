package com.acme.nubi.platform.shared.infrastructure.security;

import com.acme.nubi.platform.profile.interfaces.acl.ProfilesContextFacade;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Comprueba que la cuenta del token acompañe al perfil de cada recurso. Solo actúa cuando el
 * filtro de acceso identificó una cuenta en la petición.
 */
@Service
public class ProfileAccessGuard {

    private final ProfilesContextFacade profiles;
    private final EntityManager entityManager;

    public ProfileAccessGuard(ProfilesContextFacade profiles, EntityManager entityManager) {
        this.profiles = profiles;
        this.entityManager = entityManager;
    }

    public void requireAccess(Long profileId) {
        Long account = currentAccount();
        if (account != null && profileId != null && !profiles.canAccess(profileId, account).orElse(true)) {
            throw new ProfileAccessDeniedException();
        }
    }

    /** Verifica el perfil dueño de un recurso identificado solo por su id. */
    @Transactional(readOnly = true)
    public void requireAccessToResource(String entity, Long id) {
        if (currentAccount() == null) {
            return;
        }
        entityManager
                .createQuery("select e.profileId from " + entity + " e where e.id = :id", Long.class)
                .setParameter("id", id)
                .getResultList()
                .forEach(this::requireAccess);
    }

    private static Long currentAccount() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return null;
        }
        HttpServletRequest request = attributes.getRequest();
        return (Long) request.getAttribute(AccessTokenFilter.ACCOUNT_ATTRIBUTE);
    }
}
