package com.fintech.ledger;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureObservability
class LedgerControllerTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    private String openAccount(String owner) throws Exception {
        String body = mvc.perform(post("/api/v1/accounts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerName\":\"" + owner + "\",\"currency\":\"CAD\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode node = json.readTree(body);
        return node.get("accountNumber").asText();
    }

    @Test
    void fullFlowThroughTheApi() throws Exception {
        String alice = openAccount("Alice");
        String bob = openAccount("Bob");

        mvc.perform(post("/api/v1/accounts/" + alice + "/deposits").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reference\":\"dep-1\",\"amount\":500.00}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("DEPOSIT"));

        mvc.perform(post("/api/v1/transfers").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reference\":\"tr-1\",\"fromAccount\":\"" + alice + "\",\"toAccount\":\""
                                + bob + "\",\"amount\":120.00,\"description\":\"dinner\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.entries.length()").value(2));

        mvc.perform(get("/api/v1/accounts/" + bob))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(120.00));

        mvc.perform(get("/api/v1/accounts/" + alice + "/entries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].balanceAfter").value(380.00));
    }

    @Test
    void errorsComeBackAsCleanJson() throws Exception {
        String alice = openAccount("Alice");

        mvc.perform(get("/api/v1/accounts/NOPE"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Account NOPE not found"));

        mvc.perform(post("/api/v1/accounts/" + alice + "/withdrawals").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reference\":\"wd-1\",\"amount\":5}"))
                .andExpect(status().isUnprocessableEntity());

        mvc.perform(post("/api/v1/accounts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerName\":\"\",\"currency\":\"CA\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void healthAndMetricsAreExposed() throws Exception {
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
        mvc.perform(get("/actuator/prometheus")).andExpect(status().isOk());
    }
}
