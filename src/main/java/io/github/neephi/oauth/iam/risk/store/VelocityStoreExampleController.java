package io.github.neephi.oauth.iam.risk.store;

import io.github.neephi.iamrisk.core.RiskVelocityEvent;
import io.github.neephi.iamrisk.core.RiskVelocityResult;
import io.github.neephi.iamrisk.core.RiskVelocityStore;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("storage-demo")
public class VelocityStoreExampleController {

    private static final long WINDOW_MILLIS = 60_000;
    private static final long RETENTION_MILLIS = 300_000;

    private final RiskVelocityStore velocityStore;
    private final String backend;

    public VelocityStoreExampleController(
            RiskVelocityStore velocityStore,
            @Value("${iam.risk.velocity-store}") String backend) {
        this.velocityStore = velocityStore;
        this.backend = backend;
    }

    @PostMapping("/demo/velocity-store/verify")
    public StoreVerification verifySelectedStore() {
        long now = System.currentTimeMillis();
        String uniqueId = UUID.randomUUID().toString();
        RiskVelocityEvent event = new RiskVelocityEvent(
                "demo-tenant-key",
                "demo-subject-key",
                "demo-store-check",
                uniqueId,
                "demo-member-" + uniqueId,
                now);

        RiskVelocityResult first = velocityStore.recordEvent(event, WINDOW_MILLIS, RETENTION_MILLIS);
        RiskVelocityResult retry = velocityStore.recordEvent(event, WINDOW_MILLIS, RETENTION_MILLIS);
        long count = velocityStore.countWindow(
                event.tenantKey(), event.subjectKey(), event.metric(), now, WINDOW_MILLIS);
        return new StoreVerification(backend, first.duplicate(), retry.duplicate(), count);
    }

    public record StoreVerification(String backend, boolean firstDuplicate, boolean retryDuplicate, long windowCount) {
    }
}