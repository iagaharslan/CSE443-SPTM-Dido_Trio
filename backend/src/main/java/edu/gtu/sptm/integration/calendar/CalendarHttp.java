package edu.gtu.sptm.integration.calendar;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import edu.gtu.sptm.integration.calendar.CalendarProviderAdapter.OAuthTokens;
import edu.gtu.sptm.integration.calendar.CalendarProviderException.Kind;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;

/** HTTP and OAuth 2.0 token calls shared by the provider adapters; maps every failure to one exception type. */
class CalendarHttp {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(20);

    private final RestClient client;
    private final Clock clock;

    CalendarHttp(Clock clock) {
        // HttpClient.PATCH is supported; HTTP/1.1 keeps local test servers simple.
        HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(CONNECT_TIMEOUT).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(READ_TIMEOUT);
        this.client = RestClient.builder().requestFactory(factory).build();
        this.clock = clock;
    }

    /** @param body null for requests without content */
    JsonNode call(HttpMethod method, URI uri, String accessToken, Map<String, String> headers, Object body) {
        RestClient.RequestBodySpec request = client.method(method).uri(uri)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
        headers.forEach(request::header);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).body(body);
        }
        return exchange(request, false);
    }

    OAuthTokens token(String tokenUrl, Map<String, String> form) {
        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        form.forEach(body::add);
        JsonNode json = exchange(client.post().uri(URI.create(tokenUrl))
                .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(body), true);
        String accessToken = json.path("access_token").asText("");
        if (accessToken.isEmpty()) {
            throw new CalendarProviderException(Kind.UNAVAILABLE, "Token response without access_token");
        }
        return new OAuthTokens(accessToken, json.path("refresh_token").asText(null),
                clock.instant().plusSeconds(json.path("expires_in").asLong(3600)));
    }

    private static JsonNode exchange(RestClient.RequestHeadersSpec<?> request, boolean tokenCall) {
        try {
            JsonNode body = request.retrieve()
                    .onStatus(HttpStatusCode::isError, (req, res) -> {
                        int status = res.getStatusCode().value();
                        throw new CalendarProviderException(kindOf(status, tokenCall), "Provider answered " + status);
                    })
                    .body(JsonNode.class);
            return body == null ? JsonNodeFactory.instance.objectNode() : body;
        } catch (RestClientException e) {
            if (e.getCause() instanceof CalendarProviderException known) {
                throw known;
            }
            throw new CalendarProviderException(Kind.UNAVAILABLE, "Provider not reachable", e);
        }
    }

    private static Kind kindOf(int status, boolean tokenCall) {
        if (status == 429 || status >= 500) {
            return Kind.UNAVAILABLE;
        }
        if (tokenCall) {
            return status == 400 ? Kind.INVALID_GRANT : Kind.REJECTED;
        }
        return switch (status) {
            case 401 -> Kind.AUTH_REVOKED;
            case 403 -> Kind.UNAVAILABLE;   // Google reports rate limits as 403
            case 404 -> Kind.NOT_FOUND;
            case 409, 412 -> Kind.CONFLICT;
            case 410 -> Kind.NOT_FOUND;     // deleted event, or an expired sync cursor
            default -> Kind.REJECTED;
        };
    }
}
