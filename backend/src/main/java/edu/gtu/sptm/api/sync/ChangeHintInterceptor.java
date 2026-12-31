package edu.gtu.sptm.api.sync;

import edu.gtu.sptm.integration.notification.DeviceEventHub;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Map;
import java.util.UUID;

/**
 * After every successful write of a User, tells the User's connected devices to pull changes (NFR-10).
 * The transaction has already been committed at this point. The hint carries no data.
 */
@Component("changeHintInterceptor")
public class ChangeHintInterceptor implements HandlerInterceptor {

    private final DeviceEventHub devices;

    public ChangeHintInterceptor(DeviceEventHub devices) {
        this.devices = devices;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        boolean read = HttpMethod.GET.matches(request.getMethod()) || HttpMethod.OPTIONS.matches(request.getMethod())
                || HttpMethod.HEAD.matches(request.getMethod());
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!read && response.getStatus() < 300 && auth instanceof JwtAuthenticationToken jwt) {
            devices.publish(UUID.fromString(jwt.getToken().getSubject()), "change", Map.of());
        }
    }
}
