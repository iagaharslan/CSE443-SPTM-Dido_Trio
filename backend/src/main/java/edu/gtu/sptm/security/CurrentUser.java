package edu.gtu.sptm.security;

import edu.gtu.sptm.common.error.ApiException;
import edu.gtu.sptm.common.error.ErrorCode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * The id of the signed-in User, taken from the access token. Services pass this id
 * to every repository query, so a User can only reach his or her own data (NFR-27).
 * Ids sent in request bodies are never trusted for ownership.
 */
@Component
public class CurrentUser {

    public UUID id() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwt) {
            return UUID.fromString(jwt.getToken().getSubject());
        }
        throw new ApiException(ErrorCode.UNAUTHENTICATED, "Not signed in");
    }
}
