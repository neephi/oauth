package io.github.neephi.iamrisk.search;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.neephi.iamrisk.core.RiskVelocityEvent;
import io.github.neephi.iamrisk.core.RiskVelocityResult;
import io.github.neephi.iamrisk.core.RiskVelocityStore;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Shared Elasticsearch-compatible REST implementation used by the ES and OpenSearch modules. */
public class SearchVelocityStore implements RiskVelocityStore {

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);
    private static final String INDEX_MAPPING = """
            {"mappings":{"properties":{
              "tenant_key":{"type":"keyword"},"subject_key":{"type":"keyword"},
              "metric":{"type":"keyword"},"event_id":{"type":"keyword"},
              "member_key":{"type":"keyword"},"last_seen":{"type":"long"},
              "expires_at":{"type":"long"}
            }}}
            """;

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final URI endpoint;
    private final String eventsIndex;
    private final String membersIndex;
    private final String authorization;

    public SearchVelocityStore(URI endpoint, String indexName) {
        this(endpoint, indexName, null, null);
    }

    public SearchVelocityStore(URI endpoint, String indexName, String username, String password) {
        this.endpoint = validateEndpoint(endpoint);
        requireIndexName(indexName);
        if ((username == null) != (password == null)) {
            throw new IllegalArgumentException("Both search username and password must be configured together");
        }
        eventsIndex = indexName;
        membersIndex = indexName + "-members";
        authorization = username == null ? null : basicAuth(username, password);
        httpClient = HttpClient.newBuilder().connectTimeout(REQUEST_TIMEOUT).build();
        objectMapper = new ObjectMapper();
        createIndex(eventsIndex);
        createIndex(membersIndex);
    }

    @Override
    public RiskVelocityResult recordEvent(RiskVelocityEvent event, long windowMillis, long retentionMillis) {
        Objects.requireNonNull(event, "event");
        requirePositive(windowMillis, "windowMillis");
        requirePositive(retentionMillis, "retentionMillis");
        long expiresAt = addSaturated(event.occurredAtEpochMillis(), retentionMillis);
        String eventId = digest(event.tenantKey(), event.eventId());
        boolean duplicate = !createEvent(event, eventId, expiresAt);
        upsertMember(event, expiresAt);

        return new RiskVelocityResult(duplicate, countWindow(
                event.tenantKey(), event.subjectKey(), event.metric(), event.occurredAtEpochMillis(), windowMillis));
    }

    @Override
    public long countWindow(
            String tenantKey,
            String subjectKey,
            String metric,
            long nowEpochMillis,
            long windowMillis) {
        requireText(tenantKey, "tenantKey");
        requireText(subjectKey, "subjectKey");
        requireText(metric, "metric");
        if (nowEpochMillis < 0) {
            throw new IllegalArgumentException("nowEpochMillis must not be negative");
        }
        requirePositive(windowMillis, "windowMillis");

        Map<String, Object> query = Map.of("query", Map.of("bool", Map.of("filter", new Object[]{
                Map.of("term", Map.of("tenant_key", tenantKey)),
                Map.of("term", Map.of("subject_key", subjectKey)),
                Map.of("term", Map.of("metric", metric)),
                Map.of("range", Map.of("last_seen", Map.of("gte", Math.max(0, nowEpochMillis - windowMillis)))),
                Map.of("range", Map.of("expires_at", Map.of("gt", nowEpochMillis)))
        })), "size", 0, "track_total_hits", true);
        JsonNode response = send("POST", membersIndex + "/_search", query, 200);
        JsonNode total = response.path("hits").path("total");
        return total.isObject() ? total.path("value").asLong() : total.asLong();
    }

    /** Remove expired event markers and member documents; call periodically from application maintenance. */
    public long purgeExpired(long nowEpochMillis) {
        if (nowEpochMillis < 0) {
            throw new IllegalArgumentException("nowEpochMillis must not be negative");
        }
        Map<String, Object> body = Map.of("query", Map.of("range", Map.of(
                "expires_at", Map.of("lte", nowEpochMillis))));
        long deletedEvents = send("POST", eventsIndex + "/_delete_by_query?conflicts=proceed", body, 200)
                .path("deleted").asLong();
        long deletedMembers = send("POST", membersIndex + "/_delete_by_query?conflicts=proceed", body, 200)
                .path("deleted").asLong();
        return deletedEvents + deletedMembers;
    }

    private boolean createEvent(RiskVelocityEvent event, String eventId, long expiresAt) {
        Map<String, Object> document = new LinkedHashMap<>();
        document.put("tenant_key", event.tenantKey());
        document.put("event_id", event.eventId());
        document.put("expires_at", expiresAt);
        HttpResponse<String> response = sendRaw("PUT", eventsIndex + "/_doc/" + eventId + "?op_type=create", document);
        if (response.statusCode() == 201 || response.statusCode() == 200) {
            return true;
        }
        if (response.statusCode() != 409) {
            throw responseFailure("Unable to create search velocity event", response);
        }

        JsonNode existing = send("GET", eventsIndex + "/_doc/" + eventId, null, 200).path("_source");
        if (existing.path("expires_at").asLong() > event.occurredAtEpochMillis()) {
            return false;
        }
        send("DELETE", eventsIndex + "/_doc/" + eventId, null, 200, 202);
        response = sendRaw("PUT", eventsIndex + "/_doc/" + eventId + "?op_type=create", document);
        if (response.statusCode() == 201 || response.statusCode() == 200) {
            return true;
        }
        if (response.statusCode() == 409) {
            return false;
        }
        throw responseFailure("Unable to replace expired search velocity event", response);
    }

    private void upsertMember(RiskVelocityEvent event, long expiresAt) {
        String memberId = digest(event.tenantKey(), event.subjectKey(), event.metric(), event.memberKey());
        Map<String, Object> upsert = new LinkedHashMap<>();
        upsert.put("tenant_key", event.tenantKey());
        upsert.put("subject_key", event.subjectKey());
        upsert.put("metric", event.metric());
        upsert.put("member_key", event.memberKey());
        upsert.put("last_seen", event.occurredAtEpochMillis());
        upsert.put("expires_at", expiresAt);

        Map<String, Object> script = Map.of(
                "lang", "painless",
                "source", "if (ctx._source.last_seen < params.last_seen) { ctx._source.last_seen = params.last_seen; } "
                        + "if (ctx._source.expires_at < params.expires_at) { ctx._source.expires_at = params.expires_at; }",
                "params", Map.of("last_seen", event.occurredAtEpochMillis(), "expires_at", expiresAt));
        send("POST", membersIndex + "/_update/" + memberId + "?refresh=wait_for",
                Map.of("scripted_upsert", true, "script", script, "upsert", upsert), 200, 201);
    }

    private void createIndex(String indexName) {
        HttpResponse<String> response = sendRaw("PUT", indexName, parseMapping(INDEX_MAPPING));
        if (response.statusCode() == 200 || response.statusCode() == 201) {
            return;
        }
        if (response.statusCode() == 400 && response.body().contains("resource_already_exists_exception")) {
            return;
        }
        throw responseFailure("Unable to create search velocity index", response);
    }

    private JsonNode send(String method, String path, Object body, int... acceptedStatuses) {
        HttpResponse<String> response = sendRaw(method, path, body);
        for (int acceptedStatus : acceptedStatuses) {
            if (response.statusCode() == acceptedStatus) {
                return response.body().isBlank() ? objectMapper.createObjectNode() : parseJson(response.body());
            }
        }
        throw responseFailure("Search velocity request failed", response);
    }

    private HttpResponse<String> sendRaw(String method, String path, Object body) {
        try {
            HttpRequest.Builder request = HttpRequest.newBuilder(endpoint.resolve(path))
                    .timeout(REQUEST_TIMEOUT)
                    .header("Accept", "application/json");
            if (authorization != null) {
                request.header("Authorization", authorization);
            }
            if (body == null) {
                request.method(method, HttpRequest.BodyPublishers.noBody());
            } else {
                request.header("Content-Type", "application/json")
                        .method(method, HttpRequest.BodyPublishers.ofString(toJson(body)));
            }
            return httpClient.send(request.build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to reach search velocity backend", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while contacting search velocity backend", exception);
        }
    }

    private JsonNode parseJson(String value) {
        try {
            return objectMapper.readTree(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Search velocity backend returned invalid JSON", exception);
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to serialize search velocity request", exception);
        }
    }

    private static RuntimeException responseFailure(String message, HttpResponse<String> response) {
        return new IllegalStateException(message + " (HTTP " + response.statusCode() + ")");
    }

    private static URI validateEndpoint(URI endpoint) {
        Objects.requireNonNull(endpoint, "endpoint");
        if (!("http".equalsIgnoreCase(endpoint.getScheme()) || "https".equalsIgnoreCase(endpoint.getScheme()))
                || endpoint.getHost() == null) {
            throw new IllegalArgumentException("endpoint must be an absolute HTTP or HTTPS URI");
        }
        String value = endpoint.toString();
        return URI.create(value.endsWith("/") ? value : value + "/");
    }

    private static void requireIndexName(String indexName) {
        requireText(indexName, "indexName");
        if (!indexName.matches("[a-z0-9][a-z0-9._-]{0,180}")) {
            throw new IllegalArgumentException("indexName must use lowercase search-index characters");
        }
    }

    private static String basicAuth(String username, String password) {
        requireText(username, "username");
        return "Basic " + java.util.Base64.getEncoder().encodeToString(
                (username + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    private static String digest(String... values) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (String value : values) {
                digest.update(value.getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private static long addSaturated(long timestamp, long duration) {
        try {
            return Math.addExact(timestamp, duration);
        } catch (ArithmeticException exception) {
            return Long.MAX_VALUE;
        }
    }

    private static void requirePositive(long value, String name) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive");
        }
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        if (value.length() > 128) {
            throw new IllegalArgumentException(name + " must not exceed 128 characters");
        }
    }

    private static Object parseMapping(String json) {
        try {
            return new ObjectMapper().readTree(json);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Invalid internal search mapping", exception);
        }
    }

}