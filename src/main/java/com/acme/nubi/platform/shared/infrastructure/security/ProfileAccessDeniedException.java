package com.acme.nubi.platform.shared.infrastructure.security;

/** La cuenta del token no acompaña al perfil al que pertenece el recurso. */
public class ProfileAccessDeniedException extends RuntimeException {

    public ProfileAccessDeniedException() {
        super("This account does not have access to the profile.");
    }
}
