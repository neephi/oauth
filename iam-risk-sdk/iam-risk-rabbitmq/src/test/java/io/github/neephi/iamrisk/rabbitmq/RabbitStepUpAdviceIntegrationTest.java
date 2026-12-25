package io.github.neephi.iamrisk.rabbitmq;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.neephi.iamrisk.spring.StepUpGuard;
import io.github.neephi.iamrisk.spring.StepUpRequiredException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.aopalliance.intercept.MethodInterceptor;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

@Testcontainers(disabledWithoutDocker = true)
class RabbitStepUpAdviceIntegrationTest {

    @Container
    private static final RabbitMQContainer RABBIT = new RabbitMQContainer(
            DockerImageName.parse("rabbitmq:3.13-management-alpine"))
            .withAdminUser("iam-sdk-test")
            .withAdminPassword("iam-sdk-test-password");

    private static CachingConnectionFactory connectionFactory;
    private static RabbitTemplate rabbitTemplate;

    @BeforeAll
    static void setUp() {
        connectionFactory = new CachingConnectionFactory(RABBIT.getHost(), RABBIT.getAmqpPort());
        connectionFactory.setUsername(RABBIT.getAdminUsername());
        connectionFactory.setPassword(RABBIT.getAdminPassword());
        rabbitTemplate = new RabbitTemplate(connectionFactory);
    }

    @AfterAll
    static void tearDown() {
        if (connectionFactory != null) {
            connectionFactory.destroy();
        }
    }

    @Test
    void permitsARealRabbitDeliveryWhenResolvedAuthenticationHasMfa() {
        Message message = publishAndReceive("sensitive-payment-command");
        AtomicInteger processed = new AtomicInteger();
        Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(
                "subject", "n/a", List.of(new SimpleGrantedAuthority("AMR_MFA")));
        ProtectedMessageHandler handler = proxiedHandler(advice(authentication, true), processed);

        handler.handle(message);

        assertEquals(1, processed.get());
    }

    @Test
    void rejectsARealRabbitDeliveryBeforeTheProtectedHandlerRunsWithoutMfa() {
        Message message = publishAndReceive("sensitive-payment-command");
        AtomicInteger processed = new AtomicInteger();
        Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(
                "subject", "n/a", List.of());
        ProtectedMessageHandler handler = proxiedHandler(advice(authentication, false), processed);

        assertThrows(StepUpRequiredException.class, () -> handler.handle(message));

        assertEquals(0, processed.get());
    }

    private static Message publishAndReceive(String body) {
        String queue = "step-up-" + UUID.randomUUID();
        rabbitTemplate.execute(channel -> {
            channel.queueDeclare(queue, false, false, true, Map.of());
            channel.basicPublish("", queue, null, body.getBytes(StandardCharsets.UTF_8));
            return null;
        });
        Message message = rabbitTemplate.receive(queue, 10_000L);
        assertNotNull(message, "Expected a message delivered by RabbitMQ");
        return message;
    }

    private static RabbitStepUpAdvice advice(Authentication authentication, boolean evidenceSatisfied) {
        return new RabbitStepUpAdvice(
                new StepUpGuard(ignored -> evidenceSatisfied),
                (message, channel) -> authentication,
                ignored -> true);
    }

    private static ProtectedMessageHandler proxiedHandler(
            MethodInterceptor advice,
            AtomicInteger processed) {
        ProxyFactory proxyFactory = new ProxyFactory();
        proxyFactory.setInterfaces(ProtectedMessageHandler.class);
        proxyFactory.setTarget((ProtectedMessageHandler) ignored -> processed.incrementAndGet());
        proxyFactory.addAdvice(advice);
        return (ProtectedMessageHandler) proxyFactory.getProxy();
    }

    @FunctionalInterface
    private interface ProtectedMessageHandler {
        void handle(Message message);
    }
}