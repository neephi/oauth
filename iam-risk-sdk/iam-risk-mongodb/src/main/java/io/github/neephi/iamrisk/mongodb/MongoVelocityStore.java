package io.github.neephi.iamrisk.mongodb;

import com.mongodb.MongoWriteException;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Aggregates;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Indexes;
import com.mongodb.client.model.ReturnDocument;
import com.mongodb.client.model.Updates;
import io.github.neephi.iamrisk.core.RiskVelocityEvent;
import io.github.neephi.iamrisk.core.RiskVelocityResult;
import io.github.neephi.iamrisk.core.RiskVelocityStore;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Objects;
import org.bson.Document;
import org.bson.conversions.Bson;

/** MongoDB implementation of the IAM risk velocity-store contract. */
public final class MongoVelocityStore implements RiskVelocityStore {

    private static final String EVENTS_COLLECTION = "iam_risk_velocity_events";
    private static final String MEMBERS_COLLECTION = "iam_risk_velocity_members";

    private final MongoCollection<Document> events;
    private final MongoCollection<Document> members;

    public MongoVelocityStore(MongoClient client, String databaseName) {
        Objects.requireNonNull(client, "client");
        requireText(databaseName, "databaseName");
        MongoDatabase database = client.getDatabase(databaseName);
        events = database.getCollection(EVENTS_COLLECTION);
        members = database.getCollection(MEMBERS_COLLECTION);
        events.createIndex(Indexes.ascending("expires_at"));
        members.createIndex(Indexes.ascending("tenant_key", "subject_key", "metric", "last_seen", "expires_at"));
    }

    @Override
    public RiskVelocityResult recordEvent(RiskVelocityEvent event, long windowMillis, long retentionMillis) {
        Objects.requireNonNull(event, "event");
        requirePositive(windowMillis, "windowMillis");
        requirePositive(retentionMillis, "retentionMillis");
        long expiresAt = addSaturated(event.occurredAtEpochMillis(), retentionMillis);
        String eventDocumentId = digest(event.tenantKey(), event.eventId());
        Document currentEvent = events.find(Filters.eq("_id", eventDocumentId)).first();
        boolean duplicate = currentEvent != null
                && currentEvent.getLong("expires_at") > event.occurredAtEpochMillis();

        if (currentEvent != null && !duplicate) {
            events.deleteOne(Filters.eq("_id", eventDocumentId));
        }
        if (!duplicate) {
            try {
                events.insertOne(new Document("_id", eventDocumentId)
                        .append("tenant_key", event.tenantKey())
                        .append("event_id", event.eventId())
                        .append("expires_at", expiresAt));
            } catch (MongoWriteException exception) {
                if (exception.getError().getCode() != 11000) {
                    throw exception;
                }
                duplicate = true;
            }
        }

        if (!duplicate) {
            members.updateMany(groupFilter(event), Updates.max("expires_at", expiresAt));
        }
        members.findOneAndUpdate(
                memberFilter(event),
                Updates.combine(
                        Updates.setOnInsert("tenant_key", event.tenantKey()),
                        Updates.setOnInsert("subject_key", event.subjectKey()),
                        Updates.setOnInsert("metric", event.metric()),
                        Updates.setOnInsert("member_key", event.memberKey()),
                        Updates.max("last_seen", event.occurredAtEpochMillis()),
                        Updates.max("expires_at", expiresAt)),
                new com.mongodb.client.model.FindOneAndUpdateOptions().upsert(true)
                        .returnDocument(ReturnDocument.AFTER));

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

        Bson filter = Filters.and(
                Filters.eq("tenant_key", tenantKey),
                Filters.eq("subject_key", subjectKey),
                Filters.eq("metric", metric),
                Filters.gte("last_seen", Math.max(0, nowEpochMillis - windowMillis)),
                Filters.gt("expires_at", nowEpochMillis));
        Document result = members.aggregate(List.of(
                Aggregates.match(filter),
                Aggregates.group("$member_key"),
                Aggregates.count("count"))).first();
        return result == null ? 0 : ((Number) result.get("count")).longValue();
    }

    /** Delete expired event markers and member documents; schedule this from application maintenance. */
    public long purgeExpired(long nowEpochMillis) {
        if (nowEpochMillis < 0) {
            throw new IllegalArgumentException("nowEpochMillis must not be negative");
        }
        long deletedEvents = events.deleteMany(Filters.lte("expires_at", nowEpochMillis)).getDeletedCount();
        long deletedMembers = members.deleteMany(Filters.lte("expires_at", nowEpochMillis)).getDeletedCount();
        return deletedEvents + deletedMembers;
    }

    private static Bson groupFilter(RiskVelocityEvent event) {
        return Filters.and(
                Filters.eq("tenant_key", event.tenantKey()),
                Filters.eq("subject_key", event.subjectKey()),
                Filters.eq("metric", event.metric()));
    }

    private static Bson memberFilter(RiskVelocityEvent event) {
        return Filters.eq("_id", digest(
                event.tenantKey(), event.subjectKey(), event.metric(), event.memberKey()));
    }

    private static String digest(String... values) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (String value : values) {
                digest.update(value.getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0);
            }
            return java.util.HexFormat.of().formatHex(digest.digest());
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
}