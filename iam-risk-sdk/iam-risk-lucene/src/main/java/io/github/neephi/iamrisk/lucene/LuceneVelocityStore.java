package io.github.neephi.iamrisk.lucene;

import io.github.neephi.iamrisk.core.RiskVelocityEvent;
import io.github.neephi.iamrisk.core.RiskVelocityResult;
import io.github.neephi.iamrisk.core.RiskVelocityStore;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import org.apache.lucene.analysis.core.KeywordAnalyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.LongPoint;
import org.apache.lucene.document.StoredField;
import org.apache.lucene.document.StringField;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.index.Term;
import org.apache.lucene.search.BooleanClause;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.TermQuery;
import org.apache.lucene.store.Directory;
import org.apache.lucene.store.FSDirectory;

/** Single-process embedded Lucene velocity store; do not share an index between application instances. */
public final class LuceneVelocityStore implements RiskVelocityStore, AutoCloseable {

    private static final String EVENT = "event";
    private static final String MEMBER = "member";

    private final Directory directory;
    private final IndexWriter writer;

    public LuceneVelocityStore(Path indexDirectory) {
        Objects.requireNonNull(indexDirectory, "indexDirectory");
        try {
            directory = FSDirectory.open(indexDirectory);
            writer = new IndexWriter(directory, new IndexWriterConfig(new KeywordAnalyzer()));
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to open Lucene IAM velocity index", exception);
        }
    }

    @Override
    public synchronized RiskVelocityResult recordEvent(RiskVelocityEvent event, long windowMillis, long retentionMillis) {
        Objects.requireNonNull(event, "event");
        requirePositive(windowMillis, "windowMillis");
        requirePositive(retentionMillis, "retentionMillis");
        long expiresAt = addSaturated(event.occurredAtEpochMillis(), retentionMillis);
        String eventId = digest(event.tenantKey(), event.eventId());
        String memberId = digest(event.tenantKey(), event.subjectKey(), event.metric(), event.memberKey());
        try {
            purgeExpiredDocuments(event.occurredAtEpochMillis());
            boolean duplicate = eventExists(eventId, event.occurredAtEpochMillis());
            if (!duplicate) {
                writer.updateDocument(new Term("event_id", eventId), eventDocument(eventId, expiresAt));
            }
            MemberState existingMember = memberState(memberId);
            long lastSeen = existingMember == null
                    ? event.occurredAtEpochMillis()
                    : Math.max(existingMember.lastSeen(), event.occurredAtEpochMillis());
            long memberExpiry = existingMember == null ? expiresAt : Math.max(existingMember.expiresAt(), expiresAt);
            writer.updateDocument(new Term("member_id", memberId), memberDocument(event, memberId, lastSeen,
                    memberExpiry));
            writer.commit();
            return new RiskVelocityResult(duplicate, countWindow(
                    event.tenantKey(), event.subjectKey(), event.metric(), event.occurredAtEpochMillis(), windowMillis));
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to record Lucene IAM velocity event", exception);
        }
    }

    @Override
    public synchronized long countWindow(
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
        if (nowEpochMillis == Long.MAX_VALUE) {
            return 0;
        }
        long expiresAfter = nowEpochMillis + 1;

        BooleanQuery query = new BooleanQuery.Builder()
                .add(new TermQuery(new Term("document_type", MEMBER)), BooleanClause.Occur.MUST)
                .add(new TermQuery(new Term("tenant_key", digest(tenantKey))), BooleanClause.Occur.MUST)
                .add(new TermQuery(new Term("subject_key", digest(subjectKey))), BooleanClause.Occur.MUST)
                .add(new TermQuery(new Term("metric", digest(metric))), BooleanClause.Occur.MUST)
                .add(LongPoint.newRangeQuery("last_seen", Math.max(0, nowEpochMillis - windowMillis), Long.MAX_VALUE),
                        BooleanClause.Occur.MUST)
                .add(LongPoint.newRangeQuery("expires_at", expiresAfter, Long.MAX_VALUE), BooleanClause.Occur.MUST)
                .build();
        try (DirectoryReader reader = DirectoryReader.open(writer)) {
            return new IndexSearcher(reader).count(query);
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to count Lucene IAM velocity window", exception);
        }
    }

    /** Delete expired index documents; the embedded index is also pruned during event writes. */
    public synchronized long purgeExpired(long nowEpochMillis) {
        if (nowEpochMillis < 0) {
            throw new IllegalArgumentException("nowEpochMillis must not be negative");
        }
        try (DirectoryReader before = DirectoryReader.open(writer)) {
            long documentsBefore = before.numDocs();
            purgeExpiredDocuments(nowEpochMillis);
            writer.commit();
            try (DirectoryReader after = DirectoryReader.open(writer)) {
                return documentsBefore - after.numDocs();
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to purge expired Lucene IAM velocity data", exception);
        }
    }

    @Override
    public synchronized void close() {
        try {
            writer.close();
            directory.close();
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to close Lucene IAM velocity index", exception);
        }
    }

    private boolean eventExists(String eventId, long nowEpochMillis) throws IOException {
        Query query = new BooleanQuery.Builder()
                .add(new TermQuery(new Term("document_type", EVENT)), BooleanClause.Occur.MUST)
                .add(new TermQuery(new Term("event_id", eventId)), BooleanClause.Occur.MUST)
                .build();
        try (DirectoryReader reader = DirectoryReader.open(writer)) {
            IndexSearcher searcher = new IndexSearcher(reader);
            var hits = searcher.search(query, 1);
            if (hits.scoreDocs.length == 0) {
                return false;
            }
            Document document = searcher.storedFields().document(hits.scoreDocs[0].doc);
            long expiry = document.getField("expires_at").numericValue().longValue();
            if (expiry > nowEpochMillis) {
                return true;
            }
            writer.deleteDocuments(new Term("event_id", eventId));
            return false;
        }
    }

    private MemberState memberState(String memberId) throws IOException {
        Query query = new BooleanQuery.Builder()
                .add(new TermQuery(new Term("document_type", MEMBER)), BooleanClause.Occur.MUST)
                .add(new TermQuery(new Term("member_id", memberId)), BooleanClause.Occur.MUST)
                .build();
        try (DirectoryReader reader = DirectoryReader.open(writer)) {
            IndexSearcher searcher = new IndexSearcher(reader);
            var hits = searcher.search(query, 1);
            if (hits.scoreDocs.length == 0) {
                return null;
            }
            Document document = searcher.storedFields().document(hits.scoreDocs[0].doc);
            return new MemberState(
                    document.getField("last_seen").numericValue().longValue(),
                    document.getField("expires_at").numericValue().longValue());
        }
    }

    private void purgeExpiredDocuments(long nowEpochMillis) throws IOException {
        if (nowEpochMillis == 0) {
            return;
        }
        Query expired = LongPoint.newRangeQuery("expires_at", 0, nowEpochMillis);
        writer.deleteDocuments(expired);
    }

    private static Document eventDocument(String eventId, long expiresAt) {
        Document document = new Document();
        document.add(new StringField("document_type", EVENT, Field.Store.NO));
        document.add(new StringField("event_id", eventId, Field.Store.NO));
        document.add(new LongPoint("expires_at", expiresAt));
        document.add(new StoredField("expires_at", expiresAt));
        return document;
    }

    private static Document memberDocument(
            RiskVelocityEvent event, String memberId, long lastSeen, long expiresAt) {
        Document document = new Document();
        document.add(new StringField("document_type", MEMBER, Field.Store.NO));
        document.add(new StringField("member_id", memberId, Field.Store.NO));
        document.add(new StringField("tenant_key", digest(event.tenantKey()), Field.Store.NO));
        document.add(new StringField("subject_key", digest(event.subjectKey()), Field.Store.NO));
        document.add(new StringField("metric", digest(event.metric()), Field.Store.NO));
        document.add(new LongPoint("last_seen", lastSeen));
        document.add(new StoredField("last_seen", lastSeen));
        document.add(new LongPoint("expires_at", expiresAt));
        document.add(new StoredField("expires_at", expiresAt));
        return document;
    }

    private record MemberState(long lastSeen, long expiresAt) {}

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
}