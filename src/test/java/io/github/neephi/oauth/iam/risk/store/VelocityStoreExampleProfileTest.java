package io.github.neephi.oauth.iam.risk.store;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
        "iam.risk.velocity-store=sqlite",
        "iam.risk.store.sqlite.url=jdbc:sqlite:./build/velocity-store-example-test.db"
})
@ActiveProfiles("storage-demo")
@AutoConfigureMockMvc
class VelocityStoreExampleProfileTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void sampleEndpointDemonstratesDeduplicationAndWindowCountingForSelectedStore() throws Exception {
        mockMvc.perform(post("/demo/velocity-store/verify"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.backend").value("sqlite"))
                .andExpect(jsonPath("$.firstDuplicate").value(false))
                .andExpect(jsonPath("$.retryDuplicate").value(true))
                .andExpect(jsonPath("$.windowCount").value(1));
    }

    @Test
    void storageDemoRejectsRoutesOtherThanItsLocalVerificationEndpoints() throws Exception {
        mockMvc.perform(get("/demo/velocity-store/verify")).andExpect(status().isForbidden());
    }
}