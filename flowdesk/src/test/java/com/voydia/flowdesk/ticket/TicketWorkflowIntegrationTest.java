package com.voydia.flowdesk.ticket;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TicketWorkflowIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired ObjectMapper objectMapper;
    @Autowired SlaService slaService;
    @MockitoBean StringRedisTemplate redis;
    private final Set<String> revokedKeys = ConcurrentHashMap.newKeySet();
    private final ValueOperations<String, String> redisValues = mock(ValueOperations.class);

    private long deptA;
    private long deptB;
    private long categoryId;
    private long employeeId;
    private long otherEmployeeId;
    private long agentId;

    @BeforeEach
    void setUp() {
        revokedKeys.clear();
        reset(redis, redisValues);
        when(redis.hasKey(anyString())).thenAnswer(call -> revokedKeys.contains(call.getArgument(0)));
        when(redis.opsForValue()).thenReturn(redisValues);
        doAnswer(call -> { revokedKeys.add(call.getArgument(0)); return null; })
                .when(redisValues).set(anyString(), eq("1"), (Duration) any());
        jdbc.update("DELETE FROM sla_events");
        jdbc.update("DELETE FROM ticket_histories");
        jdbc.update("DELETE FROM tickets");
        jdbc.update("DELETE FROM users");
        jdbc.update("DELETE FROM ticket_categories");
        jdbc.update("DELETE FROM departments");
        jdbc.update("INSERT INTO departments(name) VALUES ('IT A'), ('IT B')");
        deptA = jdbc.queryForObject("SELECT id FROM departments WHERE name='IT A'", Long.class);
        deptB = jdbc.queryForObject("SELECT id FROM departments WHERE name='IT B'", Long.class);
        jdbc.update("INSERT INTO ticket_categories(name, active) VALUES ('Hardware', TRUE)");
        categoryId = jdbc.queryForObject("SELECT id FROM ticket_categories WHERE name='Hardware'", Long.class);
        addUser("employee", "EMPLOYEE", deptA, "employee@example.test");
        addUser("other", "EMPLOYEE", deptB, "other@example.test");
        addUser("agent", "AGENT", deptA, "agent@example.test");
        addUser("agentB", "AGENT", deptB, "agentB@example.test");
        addUser("supervisor", "SUPERVISOR", deptA, "supervisor@example.test");
        addUser("admin", "ADMIN", deptA, "admin@example.test");
        employeeId = userId("employee");
        otherEmployeeId = userId("other");
        agentId = userId("agent");
    }

    @Test
    void loginValidationAndUnauthenticatedAccessUseApiResponses() throws Exception {
        mvc.perform(get("/api/tickets")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(post("/api/auth/login").contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(post("/api/auth/login").contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of("username", "employee", "password", "TestPassword123!"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    void employeeCannotReadAnotherDepartmentsTicket() throws Exception {
        String ticket = createTicket("employee");
        long id = objectMapper.readTree(ticket).get("id").asLong();
        mvc.perform(get("/api/tickets/{id}", id).header("Authorization", bearer("other")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void agentListsOnlyAssignedAndSameDepartmentUnclaimedTickets() throws Exception {
        long ownDepartmentTicket = objectMapper.readTree(createTicket("employee")).get("id").asLong();
        long otherDepartmentTicket = objectMapper.readTree(createTicket("other")).get("id").asLong();
        mvc.perform(get("/api/tickets?status=NEW").header("Authorization", bearer("agent")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.records[0].id").value(ownDepartmentTicket));
        mvc.perform(get("/api/tickets/{id}", otherDepartmentTicket).header("Authorization", bearer("agent")))
                .andExpect(status().isForbidden());
    }

    @Test
    void supervisorScopeAndAdminGlobalScopeAreEnforcedForLists() throws Exception {
        long ticketA = objectMapper.readTree(createTicket("employee")).get("id").asLong();
        long ticketB = objectMapper.readTree(createTicket("other")).get("id").asLong();
        mvc.perform(get("/api/tickets?status=NEW").header("Authorization", bearer("supervisor")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.records[0].id").value(ticketA));
        mvc.perform(get("/api/tickets?priority=HIGH").header("Authorization", bearer("admin")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2));
        mvc.perform(get("/api/tickets/{id}/history", ticketB).header("Authorization", bearer("supervisor")))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCannotUseEmployeeOrAgentOnlyActions() throws Exception {
        long id = objectMapper.readTree(createTicket("employee")).get("id").asLong();
        action("admin", id, "cancel", 0, Map.of()).andExpect(status().isOk());
        long nextId = objectMapper.readTree(createTicket("employee")).get("id").asLong();
        action("admin", nextId, "accept", 0, Map.of()).andExpect(status().isForbidden());
        action("admin", nextId, "supplement", 0, Map.of("note", "not allowed"))
                .andExpect(status().isForbidden());
        action("admin", nextId, "cancel", 0, Map.of()).andExpect(status().isOk());
        action("admin", nextId, "cancel", 1, Map.of()).andExpect(status().isBadRequest());
    }

    @Test
    void agentCanClaimUnassignedSameDepartmentTicketWithVersionCheck() throws Exception {
        long id = objectMapper.readTree(createTicket("employee")).get("id").asLong();
        action("agent", id, "accept", 0, Map.of()).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.assigneeId").value(agentId));
    }

    @Test
    void logoutRevokesTokenAndStoresOnlyJtiWithBoundedTtl() throws Exception {
        String token = bearer("employee").substring("Bearer ".length());
        var expiresAt = java.time.Instant.now().plus(Duration.ofHours(8));
        mvc.perform(post("/api/auth/logout").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Duration> ttlCaptor = ArgumentCaptor.forClass(Duration.class);
        verify(redisValues).set(keyCaptor.capture(), eq("1"), ttlCaptor.capture());
        assertTrue(keyCaptor.getValue().startsWith("flowdesk:auth:blacklist:"));
        assertFalse(keyCaptor.getValue().contains(token));
        assertTrue(ttlCaptor.getValue().compareTo(Duration.ZERO) > 0);
        assertTrue(ttlCaptor.getValue().compareTo(Duration.ofHours(8)) <= 0);
        mvc.perform(get("/api/tickets").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));
    }

    @Test
    void redisFailureRejectsAuthenticatedRequest() throws Exception {
        String token = bearer("employee");
        when(redis.hasKey(anyString())).thenThrow(new org.springframework.data.redis.RedisSystemException("Redis unavailable", new IllegalStateException("connection refused")));
        mvc.perform(get("/api/tickets").header("Authorization", token))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_UNAVAILABLE"));
    }

    @Test
    void fullLifecycleWritesHistoryForEachCommittedAction() throws Exception {
        long id = objectMapper.readTree(createTicket("employee")).get("id").asLong();
        action("supervisor", id, "assign", 0, Map.of("assigneeId", agentId)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ASSIGNED"));
        action("agent", id, "accept", 1, Map.of()).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACCEPTED"));
        action("agent", id, "start", 2, Map.of()).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_PROGRESS"));
        action("agent", id, "request-information", 3, Map.of("note", "Need device serial")).andExpect(status().isOk());
        action("employee", id, "supplement", 4, Map.of("note", "Serial 123")).andExpect(status().isOk());
        action("agent", id, "resolve", 5, Map.of("note", "Reinstalled driver")).andExpect(status().isOk());
        action("employee", id, "close", 6, Map.of()).andExpect(status().isOk());
        action("employee", id, "reopen", 7, Map.of("note", "Issue returned")).andExpect(status().isOk());
        mvc.perform(get("/api/tickets/{id}/history", id).header("Authorization", bearer("employee")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(9));
    }

    @Test
    void optimisticVersionAllowsOnlyOneConcurrentUpdate() throws Exception {
        long id = objectMapper.readTree(createTicket("employee")).get("id").asLong();
        action("supervisor", id, "assign", 0, Map.of("assigneeId", agentId)).andExpect(status().isOk());
        action("agent", id, "accept", 1, Map.of()).andExpect(status().isOk());
        var pool = Executors.newFixedThreadPool(2);
        var ready = new CountDownLatch(2);
        var release = new CountDownLatch(1);
        try {
            var first = pool.submit(() -> concurrentStart(id, ready, release));
            var second = pool.submit(() -> concurrentStart(id, ready, release));
            ready.await(); release.countDown();
            int one = first.get(); int two = second.get();
            assertTrue((one == 200 && two == 409) || (one == 409 && two == 200), one + "," + two);
            assertEquals(3, jdbc.queryForObject("SELECT version FROM tickets WHERE id=?", Integer.class, id));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void historyFailureRollsBackTheTicketUpdate() throws Exception {
        long id = objectMapper.readTree(createTicket("employee")).get("id").asLong();
        jdbc.execute("ALTER TABLE ticket_histories ADD CONSTRAINT reject_test_note CHECK (note IS NULL OR note <> 'FAIL')");
        try {
            action("supervisor", id, "assign", 0, Map.of("assigneeId", agentId, "note", "FAIL"))
                    .andExpect(status().is5xxServerError());
        } catch (Exception expectedFromDatabaseConstraint) {
            // MockMvc may surface database exceptions directly rather than resolving them to an HTTP response.
        }
        assertEquals("NEW", jdbc.queryForObject("SELECT status FROM tickets WHERE id=?", String.class, id));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM ticket_histories WHERE ticket_id=?", Integer.class, id));
    }

    @Test
    void repeatedSlaScansCreateOneEvent() {
        jdbc.update("INSERT INTO tickets(ticket_no,title,description,category_id,requester_id,department_id,priority,status,sla_due_at,sla_escalated,version) VALUES (?,?,?,?,?,?,?,?,?,FALSE,0)",
                "FD-SLA-TEST", "SLA", "Expired", categoryId, employeeId, deptA, "HIGH", "IN_PROGRESS", LocalDateTime.now().minusMinutes(2));
        slaService.scanOverdueTickets();
        slaService.scanOverdueTickets();
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM sla_events WHERE event_key='INITIAL_OVERDUE'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT sla_escalated FROM tickets WHERE ticket_no='FD-SLA-TEST'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM ticket_histories WHERE action='SLA_ESCALATED'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM ticket_histories WHERE action='SLA_ESCALATED' AND actor_id IS NULL", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT version FROM tickets WHERE ticket_no='FD-SLA-TEST'", Integer.class));
    }

    private org.springframework.test.web.servlet.ResultActions action(String user, long id, String action, long version, Map<String, Object> extra) throws Exception {
        Map<String, Object> body = new HashMap<>(extra);
        body.put("version", version);
        return mvc.perform(post("/api/tickets/{id}/{action}", id, action).header("Authorization", bearer(user))
                .contentType("application/json").content(objectMapper.writeValueAsString(body)));
    }

    private String createTicket(String user) throws Exception {
        return mvc.perform(post("/api/tickets").header("Authorization", bearer(user)).contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of("title", "Laptop cannot connect", "description", "Office Wi-Fi fails", "categoryId", categoryId, "priority", "HIGH"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private String bearer(String username) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("username", username, "password", "TestPassword123!"));
        String response = mvc.perform(post("/api/auth/login").contentType("application/json").content(body))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + objectMapper.readTree(response).get("accessToken").asText();
    }

    private int concurrentStart(long id, CountDownLatch ready, CountDownLatch release) throws Exception {
        String token = bearer("agent");
        ready.countDown(); release.await();
        return mvc.perform(post("/api/tickets/{id}/start", id).header("Authorization", token)
                        .contentType("application/json").content(objectMapper.writeValueAsString(Map.of("version", 2))))
                .andReturn().getResponse().getStatus();
    }

    private void addUser(String username, String role, long departmentId, String email) {
        jdbc.update("INSERT INTO users(username,password_hash,display_name,email,role,department_id,enabled) VALUES (?,?,?,?,?,?,TRUE)",
                username, encoder.encode("TestPassword123!"), username, email, role, departmentId);
    }

    private long userId(String username) {
        return jdbc.queryForObject("SELECT id FROM users WHERE username=?", Long.class, username);
    }
}
