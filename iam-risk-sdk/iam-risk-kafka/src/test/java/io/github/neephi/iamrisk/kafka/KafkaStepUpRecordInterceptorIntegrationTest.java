package io.github.neephi.iamrisk.kafka;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.neephi.iamrisk.spring.StepUpGuard;
import io.github.neephi.iamrisk.spring.StepUpRequiredException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

@Testcontainers(disabledWithoutDocker = true)
class KafkaStepUpRecordInterceptorIntegrationTest {

    @Container
    private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka-native:3.8.0");

    @Test
    void appliesStepUpToRecordsReadFromKafkaBeforeTheListenerCanProcessThem() throws Exception {
        String topic = "step-up-" + UUID.randomUUID();
        String groupId = "step-up-tests-" + UUID.randomUUID();
        createTopic(topic);

        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(consumerProperties(groupId))) {
            consumer.subscribe(List.of(topic));
            waitForAssignment(consumer);
            publish(topic, "sensitive-payment-command");
            ConsumerRecord<String, String> record = pollOne(consumer, topic);

            KafkaStepUpRecordInterceptor<String, String> allowed = interceptor(authenticationWithMfa(), true);
            assertSame(record, allowed.intercept(record, consumer));

            Authentication passwordOnlyAuthentication = UsernamePasswordAuthenticationToken.authenticated(
                    "subject", "n/a", List.of());
            KafkaStepUpRecordInterceptor<String, String> denied = interceptor(passwordOnlyAuthentication, false);
            assertThrows(StepUpRequiredException.class, () -> denied.intercept(record, consumer));
        }
    }

    private static void createTopic(String topic) throws Exception {
        try (AdminClient admin = AdminClient.create(Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers()))) {
            admin.createTopics(List.of(new NewTopic(topic, 1, (short) 1)))
                    .all()
                    .get(10, TimeUnit.SECONDS);
        }
    }

    private static Map<String, Object> consumerProperties(String groupId) {
        return Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, groupId,
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false,
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
    }

    private static void waitForAssignment(Consumer<String, String> consumer) {
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (consumer.assignment().isEmpty() && System.nanoTime() < deadline) {
            consumer.poll(Duration.ofMillis(100));
        }
        assertFalse(consumer.assignment().isEmpty(), "Kafka consumer did not receive a partition assignment");
    }

    private static void publish(String topic, String value) throws Exception {
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.ACKS_CONFIG, "all"))) {
            producer.send(new ProducerRecord<>(topic, "payment-1", value)).get(10, TimeUnit.SECONDS);
        }
    }

    private static ConsumerRecord<String, String> pollOne(Consumer<String, String> consumer, String topic) {
        List<ConsumerRecord<String, String>> records = new ArrayList<>();
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (records.isEmpty() && System.nanoTime() < deadline) {
            consumer.poll(Duration.ofMillis(100)).records(topic).forEach(records::add);
        }
        assertEquals(1, records.size(), "Expected one record from the Kafka broker");
        assertEquals("sensitive-payment-command", records.getFirst().value());
        return records.getFirst();
    }

    private static KafkaStepUpRecordInterceptor<String, String> interceptor(
            Authentication authentication,
            boolean evidenceSatisfied) {
        return new KafkaStepUpRecordInterceptor<>(
                new StepUpGuard(ignored -> evidenceSatisfied),
                ignored -> authentication,
                ignored -> true);
    }

    private static Authentication authenticationWithMfa() {
        return UsernamePasswordAuthenticationToken.authenticated(
                "subject", "n/a", List.of(new SimpleGrantedAuthority("AMR_MFA")));
    }
}