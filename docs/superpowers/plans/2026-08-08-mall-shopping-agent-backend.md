# Mall Shopping Agent Backend Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the `mall-agent` Java module with Spring AI orchestration, safe commerce tools, JDBC persistence, pending-action state management, and an SSE API contract.

**Architecture:** `mall-agent` is a library module hosted by `mall-portal`. Its application and domain packages depend only on ports; `mall-portal` supplies production adapters later. Spring AI 1.1.8 connects to Qwen through the OpenAI-compatible endpoint, while a custom orchestrator owns the execution budget and emits auditable SSE events.

**Tech Stack:** Java 17, Spring Boot 3.5.14, Spring AI 1.1.8, Spring JDBC, Flyway, H2, JUnit 5, AssertJ, Mockito, Reactor Test.

## Global Constraints

- Keep Spring Boot at `3.5.14` and Java at `17`.
- Import Spring AI BOM `1.1.8`; do not use Spring AI 2.x.
- Read the model key only from `DASHSCOPE_API_KEY`; never commit a real key.
- Default model is `qwen-plus`.
- The LLM never receives a caller-controlled `memberId`.
- Read tools may execute automatically; cart mutation is represented only as a pending action.
- A turn may perform at most five tool calls and may run for at most 45 seconds.
- Persist structured/auditable state, never model chain-of-thought.
- The root POM sets `skipTests=true`; every Maven test command must pass `-DskipTests=false` explicitly.
- Every task follows red-green-refactor and ends in a commit.

---

### Task 1: Create the Maven module and typed configuration

**Files:**
- Modify: `pom.xml`
- Create: `mall-agent/pom.xml`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/config/AgentProperties.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/config/AgentCoreConfiguration.java`
- Create: `mall-agent/src/test/java/com/macro/mall/agent/config/AgentPropertiesTest.java`

**Interfaces:**
- Produces: `AgentProperties` with `model`, `maxToolCalls`, `turnTimeout`, `toolTimeout`, `pendingActionTtl`, `conversationRetentionDays`, and `mockEnabled`.
- Consumes: Spring Boot configuration binding and the root dependency-management section.

- [ ] **Step 1: Write the failing configuration test**

```java
class AgentPropertiesTest {
    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ConfigurationPropertiesAutoConfiguration.class))
            .withUserConfiguration(AgentCoreConfiguration.class)
            .withPropertyValues(
                    "mall.agent.model=qwen-plus",
                    "mall.agent.max-tool-calls=5",
                    "mall.agent.turn-timeout=45s",
                    "mall.agent.tool-timeout=3s",
                    "mall.agent.pending-action-ttl=10m",
                    "mall.agent.conversation-retention-days=90");

    @Test
    void bindsEnterpriseDefaults() {
        contextRunner.run(context -> {
            AgentProperties properties = context.getBean(AgentProperties.class);
            assertThat(properties.model()).isEqualTo("qwen-plus");
            assertThat(properties.maxToolCalls()).isEqualTo(5);
            assertThat(properties.turnTimeout()).isEqualTo(Duration.ofSeconds(45));
            assertThat(properties.pendingActionTtl()).isEqualTo(Duration.ofMinutes(10));
        });
    }
}
```

- [ ] **Step 2: Run the test and verify that the module is missing**

Run: `mvn -DskipTests=false -pl mall-agent -am -Dsurefire.failIfNoSpecifiedTests=false -Dtest=AgentPropertiesTest test`

Expected: FAIL because `mall-agent` and `AgentProperties` do not exist.

- [ ] **Step 3: Add the module and dependency management**

Add `<module>mall-agent</module>` to the root module list, add `<spring-ai.version>1.1.8</spring-ai.version>`, and import:

```xml
<dependency>
    <groupId>org.springframework.ai</groupId>
    <artifactId>spring-ai-bom</artifactId>
    <version>${spring-ai.version}</version>
    <type>pom</type>
    <scope>import</scope>
</dependency>
```

Create `mall-agent/pom.xml` with these direct dependencies:

```xml
<dependencies>
    <dependency>
        <groupId>com.macro.mall</groupId>
        <artifactId>mall-common</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.ai</groupId>
        <artifactId>spring-ai-starter-model-openai</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-webflux</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-jdbc</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-validation</artifactId>
    </dependency>
    <dependency>
        <groupId>org.flywaydb</groupId>
        <artifactId>flyway-core</artifactId>
    </dependency>
    <dependency>
        <groupId>org.flywaydb</groupId>
        <artifactId>flyway-mysql</artifactId>
        <scope>runtime</scope>
    </dependency>
    <dependency>
        <groupId>com.h2database</groupId>
        <artifactId>h2</artifactId>
        <scope>test</scope>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-test</artifactId>
        <scope>test</scope>
    </dependency>
    <dependency>
        <groupId>io.projectreactor</groupId>
        <artifactId>reactor-test</artifactId>
        <scope>test</scope>
    </dependency>
</dependencies>
```

- [ ] **Step 4: Implement immutable typed properties**

```java
@ConfigurationProperties("mall.agent")
@Validated
public record AgentProperties(
        @NotBlank String model,
        @Min(1) @Max(5) int maxToolCalls,
        @NotNull Duration turnTimeout,
        @NotNull Duration toolTimeout,
        @NotNull Duration pendingActionTtl,
        @Min(1) int conversationRetentionDays,
        boolean mockEnabled) {
}

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AgentProperties.class)
public class AgentCoreConfiguration {
}
```

- [ ] **Step 5: Run the focused test and module compile**

Run: `mvn -DskipTests=false -pl mall-agent -am -Dsurefire.failIfNoSpecifiedTests=false -Dtest=AgentPropertiesTest test`

Expected: PASS with one test and no unresolved dependency.

- [ ] **Step 6: Commit**

```bash
git add pom.xml mall-agent
git commit -m "feat(agent): create Spring AI module"
```

---

### Task 2: Define the domain model and commerce ports

**Files:**
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/model/Conversation.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/model/ConversationStatus.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/model/AgentMessage.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/model/MessageRole.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/model/ProductModels.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/model/CommerceModels.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/model/PendingActionStatus.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/model/PendingAction.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/model/AgentEvent.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/model/AgentEventType.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/model/PayloadHasher.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/port/ProductCatalogPort.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/port/PromotionPort.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/port/MemberPreferencePort.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/port/CartPort.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/port/CurrentMemberPort.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/port/PreferenceCachePort.java`
- Test: `mall-agent/src/test/java/com/macro/mall/agent/domain/model/PendingActionTest.java`
- Test: `mall-agent/src/test/java/com/macro/mall/agent/domain/model/ProductSearchCriteriaTest.java`

**Interfaces:**
- Produces: framework-free records and ports used by all later backend and portal tasks.
- Consumes: only JDK types and Jakarta Validation annotations.

- [ ] **Step 0: Define conversation, message, and event contracts**

Keep each public type in its own file. These records are the stable boundary between persistence, orchestration, and SSE mapping:

```java
public record Conversation(Long id, long memberId, String title, ConversationStatus status,
                           String modelMode, Instant lastActiveAt, Instant createdAt,
                           Instant updatedAt, long version) {
    public static Conversation start(long memberId, String title, Instant now) {
        return new Conversation(null, memberId, title, ConversationStatus.ACTIVE,
                "SPRING_AI", now, now, now, 0L);
    }
}

public enum ConversationStatus { ACTIVE, ARCHIVED }

public record AgentMessage(Long id, long conversationId, MessageRole role, String content,
                           String structuredContent, String promptVersion, String modelName,
                           Integer inputTokens, Integer outputTokens, Long firstTokenMs,
                           Long totalLatencyMs, String errorCode, Instant createdAt) {
    public static AgentMessage user(long conversationId, String content, Instant now) {
        return new AgentMessage(null, conversationId, MessageRole.USER, content, null,
                null, null, null, null, null, null, null, now);
    }
    public static AgentMessage assistantPending(long conversationId, String promptVersion,
                                                String modelName, Instant now) {
        return new AgentMessage(null, conversationId, MessageRole.ASSISTANT, "", null,
                promptVersion, modelName, null, null, null, null, null, now);
    }
}

public enum MessageRole { USER, ASSISTANT, TOOL }

public record AgentEvent(long conversationId, long messageId, long sequence,
                         AgentEventType type, String traceId, Map<String, Object> data,
                         String errorCode, Instant occurredAt) {}

public enum AgentEventType {
    MESSAGE_STARTED, TEXT_DELTA, TOOL_STARTED, TOOL_COMPLETED, TOOL_FAILED,
    ARTIFACT_UPDATED, ACTION_REQUIRED, MESSAGE_COMPLETED, MESSAGE_FAILED
}
```

Each enum is a public type in the separate file listed above. Task 5 adds the application-layer `AgentEvents` factory, so the domain model never depends on an application command.

- [ ] **Step 1: Write failing domain invariant tests**

```java
class PendingActionTest {
    @Test
    void confirmedActionCannotBeConfirmedTwice() {
        PendingAction pending = PendingAction.create(
                7L, 42L, new CartActionPayload(100L, 101L, 1),
                Instant.parse("2026-08-08T10:00:00Z"), Duration.ofMinutes(10), "idem-1");

        PendingAction confirmed = pending.confirm(42L, Instant.parse("2026-08-08T10:01:00Z"));

        assertThatThrownBy(() -> confirmed.confirm(42L, Instant.parse("2026-08-08T10:02:00Z")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Action is not pending");
    }

    @Test
    void anotherMemberCannotConfirmAction() {
        PendingAction pending = PendingAction.create(
                7L, 42L, new CartActionPayload(100L, 101L, 1),
                Instant.parse("2026-08-08T10:00:00Z"), Duration.ofMinutes(10), "idem-1");

        assertThatThrownBy(() -> pending.confirm(99L, Instant.parse("2026-08-08T10:01:00Z")))
                .isInstanceOf(SecurityException.class);
    }
}
```

```java
class ProductSearchCriteriaTest {
    @Test
    void rejectsInvertedPriceRange() {
        assertThatThrownBy(() -> new ProductSearchCriteria(
                "轻薄本", null, null, new BigDecimal("7000"), new BigDecimal("5000"),
                ProductSort.RELEVANCE, 0, 10))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("minPrice must not exceed maxPrice");
    }
}
```

- [ ] **Step 2: Run the tests to verify failure**

Run: `mvn -DskipTests=false -pl mall-agent -Dtest=PendingActionTest,ProductSearchCriteriaTest test`

Expected: FAIL because the domain types do not exist.

- [ ] **Step 3: Implement the product value types**

`ProductModels.java` contains nested public records/enums to keep the initial model cohesive:

```java
public final class ProductModels {
    public enum ProductSort { RELEVANCE, NEWEST, SALES, PRICE_ASC, PRICE_DESC }

    public record ProductSearchCriteria(
            String keyword, Long brandId, Long categoryId,
            BigDecimal minPrice, BigDecimal maxPrice,
            ProductSort sort, int page, int size) {
        public ProductSearchCriteria {
            if (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
                throw new IllegalArgumentException("minPrice must not exceed maxPrice");
            }
            if (page < 0 || size < 1 || size > 20) {
                throw new IllegalArgumentException("page/size outside allowed range");
            }
        }
    }

    public record ProductSummary(Long productId, String name, String subtitle,
                                 BigDecimal price, String imageUrl, boolean inStock) {}

    public record ProductDetails(Long productId, String name, String description,
                                 List<SkuDetails> skus, Map<String, String> attributes,
                                 Instant observedAt) {}

    public record SkuDetails(Long skuId, String skuCode, String specification,
                             BigDecimal price, int stock) {}

    private ProductModels() {}
}
```

Define the shared commerce types in `CommerceModels.java`:

```java
public final class CommerceModels {
    public record CartCandidate(long productId, long skuId, int quantity) {
        public CartCandidate {
            if (productId < 1 || skuId < 1 || quantity < 1 || quantity > 5) {
                throw new IllegalArgumentException("Invalid cart candidate");
            }
        }
    }
    public record CartActionPayload(long productId, long skuId, int quantity) {
        public CartActionPayload {
            if (productId < 1 || skuId < 1 || quantity < 1 || quantity > 5) {
                throw new IllegalArgumentException("Invalid cart action");
            }
        }
    }
    public record PromotionQuote(BigDecimal originalAmount, BigDecimal payableAmount,
                                 List<String> appliedPromotions, Instant observedAt) {}
    public record CartMutationResult(Long cartItemId, int quantity, boolean replayed) {}
    public record MemberPreferences(Set<Long> brandIds, Set<Long> categoryIds,
                                    BigDecimal typicalBudget, Map<String, String> attributes) {
        public static MemberPreferences empty() {
            return new MemberPreferences(Set.of(), Set.of(), null, Map.of());
        }
    }
    private CommerceModels() {}
}

```

Create `PendingActionStatus.java` separately:

```java
public enum PendingActionStatus {
    PENDING, CONFIRMED, EXECUTED, CANCELLED, EXPIRED, FAILED
}
```

`PayloadHasher.sha256(Object)` serializes records with a canonical, key-sorted Jackson mapper and returns a lowercase 64-character SHA-256 hex string. Its test asserts that equal payloads hash equally and a quantity change changes the hash.

- [ ] **Step 4: Implement the pending-action state machine**

```java
public record PendingAction(
        Long id, long conversationId, long memberId, CartActionPayload payload,
        String payloadHash, String idempotencyKey, PendingActionStatus status,
        Instant expiresAt, Instant executedAt, long version) {

    public static PendingAction create(long conversationId, long memberId,
                                       CartActionPayload payload, Instant now,
                                       Duration ttl, String idempotencyKey) {
        return new PendingAction(null, conversationId, memberId, payload,
                PayloadHasher.sha256(payload), idempotencyKey,
                PendingActionStatus.PENDING, now.plus(ttl), null, 0L);
    }

    public PendingAction confirm(long requesterId, Instant now) {
        if (requesterId != memberId) throw new SecurityException("Action owner mismatch");
        if (status != PendingActionStatus.PENDING) throw new IllegalStateException("Action is not pending");
        if (!now.isBefore(expiresAt)) throw new IllegalStateException("Action expired");
        return new PendingAction(id, conversationId, memberId, payload, payloadHash,
                idempotencyKey, PendingActionStatus.CONFIRMED, expiresAt, null, version + 1);
    }
}
```

- [ ] **Step 5: Define narrow commerce ports**

```java
public interface ProductCatalogPort {
    List<ProductSummary> search(ProductSearchCriteria criteria);
    List<ProductDetails> details(List<Long> productIds);
}

public interface PromotionPort {
    PromotionQuote quote(long memberId, List<CartCandidate> candidates);
}

public interface MemberPreferencePort {
    MemberPreferences findAuthorizedPreferences(long memberId);
    void replaceAuthorizedPreferences(long memberId, MemberPreferences preferences);
    void clear(long memberId);
}

public interface CartPort {
    CartMutationResult add(long memberId, CartActionPayload payload, String idempotencyKey);
}

public interface CurrentMemberPort {
    long requireMemberId();
}

public interface PreferenceCachePort {
    Optional<MemberPreferences> get(long memberId);
    void put(long memberId, MemberPreferences preferences, Duration ttl);
    void evict(long memberId);
}
```

- [ ] **Step 6: Run domain tests**

Run: `mvn -DskipTests=false -pl mall-agent -Dtest=PendingActionTest,ProductSearchCriteriaTest test`

Expected: PASS.

- [ ] **Step 7: Commit**

```bash
git add mall-agent/src/main/java/com/macro/mall/agent/domain mall-agent/src/test/java/com/macro/mall/agent/domain
git commit -m "feat(agent): define commerce domain ports"
```

---

### Task 3: Add Flyway schema and JDBC repositories

**Files:**
- Create: `mall-agent/src/main/resources/db/migration/V1__create_agent_tables.sql`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/port/ConversationRepository.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/port/AgentMessageRepository.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/port/AgentToolCallRepository.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/port/PendingActionRepository.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/domain/port/AgentEventRepository.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/infrastructure/persistence/JdbcConversationRepository.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/infrastructure/persistence/JdbcAgentMessageRepository.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/infrastructure/persistence/JdbcAgentToolCallRepository.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/infrastructure/persistence/JdbcPendingActionRepository.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/infrastructure/persistence/JdbcAgentEventRepository.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/infrastructure/persistence/JdbcJsonCodec.java`
- Test: `mall-agent/src/test/java/com/macro/mall/agent/infrastructure/persistence/JdbcAgentRepositoryTest.java`
- Test support: `mall-agent/src/test/java/com/macro/mall/agent/infrastructure/persistence/AgentPersistenceTestApplication.java`
- Test resource: `mall-agent/src/test/resources/application-test.yml`

**Interfaces:**
- Produces: repositories with owner-scoped queries and optimistic pending-action updates.
- Consumes: domain models from Task 2 and Spring `JdbcClient`.

- [ ] **Step 1: Write the failing repository integration test**

```java
@SpringBootTest(classes = AgentPersistenceTestApplication.class)
@ActiveProfiles("test")
class JdbcAgentRepositoryTest {
    @Autowired ConversationRepository conversations;
    @Autowired PendingActionRepository actions;

    @Test
    void conversationLookupIsScopedToMember() {
        Conversation saved = conversations.save(Conversation.start(42L, "开发本推荐", Instant.now()));

        assertThat(conversations.findOwned(saved.id(), 42L)).isPresent();
        assertThat(conversations.findOwned(saved.id(), 99L)).isEmpty();
    }

    @Test
    void idempotencyKeyIsUniquePerMember() {
        PendingAction action = PendingAction.create(1L, 42L,
                new CartActionPayload(10L, 11L, 1), Instant.now(), Duration.ofMinutes(10), "idem-1");
        actions.save(action);

        assertThatThrownBy(() -> actions.save(action)).isInstanceOf(DataIntegrityViolationException.class);
    }
}
```

- [ ] **Step 2: Run the repository test to verify failure**

Run: `mvn -DskipTests=false -pl mall-agent -Dtest=JdbcAgentRepositoryTest test`

Expected: FAIL because the migration and repository beans do not exist.

- [ ] **Step 3: Create the portable MySQL/H2 migration**

Use `BIGINT AUTO_INCREMENT`, `VARCHAR`, `LONGTEXT`, `TIMESTAMP(6)`, indexes on owner/time fields, a unique key on `(member_id, idempotency_key)`, and a version column. The required table skeleton is:

```sql
CREATE TABLE ai_conversation (
  id BIGINT NOT NULL AUTO_INCREMENT,
  member_id BIGINT NOT NULL,
  title VARCHAR(120) NOT NULL,
  status VARCHAR(24) NOT NULL,
  model_mode VARCHAR(24) NOT NULL,
  last_active_at TIMESTAMP(6) NOT NULL,
  created_at TIMESTAMP(6) NOT NULL,
  updated_at TIMESTAMP(6) NOT NULL,
  version BIGINT NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  INDEX idx_ai_conversation_member_active (member_id, last_active_at)
);

CREATE TABLE ai_pending_action (
  id BIGINT NOT NULL AUTO_INCREMENT,
  conversation_id BIGINT NOT NULL,
  member_id BIGINT NOT NULL,
  action_type VARCHAR(40) NOT NULL,
  payload_json LONGTEXT NOT NULL,
  payload_hash VARCHAR(64) NOT NULL,
  idempotency_key VARCHAR(80) NOT NULL,
  status VARCHAR(24) NOT NULL,
  expires_at TIMESTAMP(6) NOT NULL,
  executed_at TIMESTAMP(6) NULL,
  version BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMP(6) NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ai_action_member_idempotency (member_id, idempotency_key),
  INDEX idx_ai_action_owner_status (member_id, status, expires_at)
);
```

Create the remaining tables explicitly:

```sql
CREATE TABLE ai_message (
  id BIGINT NOT NULL AUTO_INCREMENT,
  conversation_id BIGINT NOT NULL,
  role VARCHAR(24) NOT NULL,
  content_text LONGTEXT NOT NULL,
  structured_content LONGTEXT NULL,
  prompt_version VARCHAR(80) NULL,
  model VARCHAR(80) NULL,
  input_tokens INT NULL,
  output_tokens INT NULL,
  first_token_ms BIGINT NULL,
  total_latency_ms BIGINT NULL,
  error_code VARCHAR(64) NULL,
  created_at TIMESTAMP(6) NOT NULL,
  PRIMARY KEY (id),
  INDEX idx_ai_message_conversation_created (conversation_id, created_at)
);

CREATE TABLE ai_tool_call (
  id BIGINT NOT NULL AUTO_INCREMENT,
  message_id BIGINT NOT NULL,
  tool_name VARCHAR(80) NOT NULL,
  arguments_json LONGTEXT NOT NULL,
  result_summary_json LONGTEXT NULL,
  status VARCHAR(24) NOT NULL,
  duration_ms BIGINT NULL,
  error_code VARCHAR(64) NULL,
  created_at TIMESTAMP(6) NOT NULL,
  PRIMARY KEY (id),
  INDEX idx_ai_tool_message (message_id, created_at)
);

CREATE TABLE ai_agent_event (
  id BIGINT NOT NULL AUTO_INCREMENT,
  conversation_id BIGINT NOT NULL,
  message_id BIGINT NOT NULL,
  sequence_no BIGINT NOT NULL,
  event_type VARCHAR(64) NOT NULL,
  payload_json LONGTEXT NOT NULL,
  created_at TIMESTAMP(6) NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ai_event_message_sequence (message_id, sequence_no),
  INDEX idx_ai_event_replay (conversation_id, message_id, sequence_no)
);

CREATE TABLE ai_user_memory (
  id BIGINT NOT NULL AUTO_INCREMENT,
  member_id BIGINT NOT NULL,
  preference_key VARCHAR(80) NOT NULL,
  value_json LONGTEXT NOT NULL,
  source_message_id BIGINT NULL,
  consent_version VARCHAR(40) NOT NULL,
  expires_at TIMESTAMP(6) NULL,
  deleted_at TIMESTAMP(6) NULL,
  created_at TIMESTAMP(6) NOT NULL,
  PRIMARY KEY (id),
  INDEX idx_ai_memory_member_active (member_id, deleted_at)
);

CREATE TABLE ai_feedback (
  id BIGINT NOT NULL AUTO_INCREMENT,
  message_id BIGINT NOT NULL,
  member_id BIGINT NOT NULL,
  rating SMALLINT NOT NULL,
  issue_tag VARCHAR(64) NULL,
  comment_text VARCHAR(500) NULL,
  evaluation_id VARCHAR(80) NULL,
  created_at TIMESTAMP(6) NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ai_feedback_message_member (message_id, member_id)
);
```

- [ ] **Step 4: Implement owner-scoped JDBC repositories**

Create the focused test application so Flyway, JDBC, repository components, and configuration properties load without starting `mall-portal`:

```java
@SpringBootConfiguration
@EnableAutoConfiguration
@Import(AgentCoreConfiguration.class)
@ComponentScan(basePackages = "com.macro.mall.agent.infrastructure.persistence")
class AgentPersistenceTestApplication {
}
```

Use this exact test profile:

```yaml
spring:
  datasource:
    url: jdbc:h2:mem:agent;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1
    username: sa
    password:
  flyway:
    locations: classpath:db/migration
  ai:
    model:
      chat: none
mall:
  agent:
    model: qwen-plus
    max-tool-calls: 5
    turn-timeout: 45s
    tool-timeout: 3s
    pending-action-ttl: 10m
    conversation-retention-days: 90
    mock-enabled: true
```

```java
@Repository
final class JdbcConversationRepository implements ConversationRepository {
    private final JdbcClient jdbc;

    JdbcConversationRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    @Override
    public Optional<Conversation> findOwned(long id, long memberId) {
        return jdbc.sql("""
                SELECT id, member_id, title, status, model_mode, last_active_at,
                       created_at, updated_at, version
                FROM ai_conversation WHERE id = :id AND member_id = :memberId
                """)
                .param("id", id)
                .param("memberId", memberId)
                .query(ConversationRowMapper.INSTANCE)
                .optional();
    }
}
```

Pending-action confirmation uses:

```sql
UPDATE ai_pending_action
SET status = :nextStatus, version = version + 1
WHERE id = :id AND member_id = :memberId AND status = :expectedStatus
  AND version = :version AND expires_at > :now
```

`JdbcAgentEventRepository.append(event)` inserts every emitted event before it is sent. `replayOwned(conversationId, messageId, memberId, afterSequence)` joins `ai_conversation` to enforce ownership and returns events ordered by `sequence_no`.

The message/tool audit ports are intentionally append-oriented:

```java
public interface AgentMessageRepository {
    AgentMessage append(AgentMessage message);
    void completeAssistant(long messageId, String content, String structuredContent,
                           int inputTokens, int outputTokens, long firstTokenMs, long totalLatencyMs);
    void failAssistant(long messageId, String content, String errorCode, long totalLatencyMs);
    List<AgentMessage> findConversationHistory(long conversationId, int limit);
}

public interface AgentToolCallRepository {
    long start(long messageId, String toolName, String redactedArgumentsJson, Instant now);
    void succeed(long toolCallId, String redactedResultSummaryJson, long durationMs);
    void fail(long toolCallId, String errorCode, long durationMs);
}
```

`JdbcAgentToolCallRepository` never stores unrestricted tool results: product summaries keep IDs/names/prices, preference results keep only counts, and cart payloads keep product/SKU/quantity plus the payload hash. Repository tests assert an email-like value and a bearer-token-like value are redacted before insertion.

- [ ] **Step 5: Run integration and migration tests**

Run: `mvn -DskipTests=false -pl mall-agent -Dtest=JdbcAgentRepositoryTest test`

Expected: PASS; Flyway reports migration version `1`.

- [ ] **Step 6: Commit**

```bash
git add mall-agent/src/main/resources/db/migration mall-agent/src/main/java/com/macro/mall/agent/infrastructure/persistence mall-agent/src/test
git commit -m "feat(agent): persist conversations and actions"
```

---

### Task 4: Implement pending-action confirmation and idempotency

**Files:**
- Create: `mall-agent/src/main/java/com/macro/mall/agent/application/PendingActionService.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/application/AgentClock.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/application/AgentApplicationException.java`
- Test: `mall-agent/src/test/java/com/macro/mall/agent/application/PendingActionServiceTest.java`

**Interfaces:**
- Produces: `PendingActionService.prepare(...)`, `confirm(...)`, and `cancel(...)`.
- Consumes: `PendingActionRepository`, `CartPort`, `AgentClock`, and `AgentProperties`.

- [ ] **Step 1: Write failing confirmation tests**

```java
@ExtendWith(MockitoExtension.class)
class PendingActionServiceTest {
    @Mock PendingActionRepository repository;
    @Mock CartPort cartPort;
    AgentClock clock = () -> Instant.parse("2026-08-08T10:00:00Z");

    @Test
    void confirmExecutesCartExactlyOnce() {
        PendingAction pending = TestActions.pending(42L, "idem-1");
        PendingAction executed = TestActions.executed(pending);
        when(repository.findOwned(pending.id(), 42L))
                .thenReturn(Optional.of(pending), Optional.of(executed));
        when(repository.markConfirmed(pending, clock.now())).thenReturn(true);
        when(cartPort.add(42L, pending.payload(), "idem-1"))
                .thenReturn(new CartMutationResult(1L, 1, false));

        PendingActionService service = new PendingActionService(repository, cartPort, clock);
        ActionConfirmation first = service.confirm(pending.id(), 42L);
        ActionConfirmation second = service.confirm(pending.id(), 42L);

        assertThat(first.replayed()).isFalse();
        assertThat(second.replayed()).isTrue();
        verify(cartPort, times(1)).add(42L, pending.payload(), "idem-1");
    }
}
```

- [ ] **Step 2: Verify the test fails**

Run: `mvn -DskipTests=false -pl mall-agent -Dtest=PendingActionServiceTest test`

Expected: FAIL because `PendingActionService` does not exist.

- [ ] **Step 3: Implement transactional confirmation**

```java
@Service
public class PendingActionService {
    @Transactional
    public ActionConfirmation confirm(long actionId, long memberId) {
        PendingAction action = repository.findOwned(actionId, memberId)
                .orElseThrow(() -> AgentApplicationException.notFound("ACTION_NOT_FOUND"));
        if (action.status() == PendingActionStatus.EXECUTED) {
            return ActionConfirmation.replayed(action.id());
        }
        PendingAction confirmed = action.confirm(memberId, clock.now());
        if (!repository.markConfirmed(confirmed, clock.now())) {
            throw AgentApplicationException.conflict("ACTION_STATE_CHANGED");
        }
        CartMutationResult result = cartPort.add(memberId, confirmed.payload(), confirmed.idempotencyKey());
        repository.markExecuted(confirmed.id(), memberId, clock.now());
        return ActionConfirmation.executed(confirmed.id(), result.cartItemId());
    }
}
```

- [ ] **Step 4: Add explicit rejected-path tests**

```java
@Test
void ownerMismatchNeverCallsCart() {
    when(repository.findOwned(9L, 99L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.confirm(9L, 99L))
            .isInstanceOf(AgentApplicationException.class)
            .extracting("code").isEqualTo("ACTION_NOT_FOUND");
    verifyNoInteractions(cartPort);
}

@Test
void expiredActionNeverCallsCart() {
    when(repository.findOwned(9L, 42L)).thenReturn(Optional.of(TestActions.expired(42L)));
    assertThatThrownBy(() -> service.confirm(9L, 42L))
            .hasMessageContaining("expired");
    verifyNoInteractions(cartPort);
}

@Test
void cartFailureMarksActionFailedAndRethrowsStableCode() {
    PendingAction pending = TestActions.pending(42L, "idem-1");
    when(repository.findOwned(pending.id(), 42L)).thenReturn(Optional.of(pending));
    when(repository.markConfirmed(any(), any())).thenReturn(true);
    when(cartPort.add(anyLong(), any(), anyString())).thenThrow(new RuntimeException("db down"));
    assertThatThrownBy(() -> service.confirm(pending.id(), 42L))
            .isInstanceOf(AgentApplicationException.class)
            .extracting("code").isEqualTo("CART_EXECUTION_FAILED");
    verify(repository).markFailed(pending.id(), 42L, "CART_EXECUTION_FAILED", clock.now());
}
```

Run: `mvn -DskipTests=false -pl mall-agent -Dtest=PendingActionServiceTest test`

Expected: PASS with tests proving no cart call on every rejected path.

- [ ] **Step 5: Commit**

```bash
git add mall-agent/src/main/java/com/macro/mall/agent/application mall-agent/src/test/java/com/macro/mall/agent/application
git commit -m "feat(agent): secure pending cart actions"
```

---

### Task 5: Create request-scoped Spring AI tools and the orchestrator

**Files:**
- Create: `mall-agent/src/main/java/com/macro/mall/agent/application/AgentExecutionContext.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/application/AgentTurnCommand.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/application/ExecutionState.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/application/ShoppingToolFactory.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/application/AgentOrchestrator.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/application/AgentResponseAssembler.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/application/AgentEvents.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/infrastructure/ai/QwenChatModelConfiguration.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/infrastructure/ai/AgentSystemPrompt.java`
- Create: `mall-agent/src/main/resources/application-agent.yml`
- Test: `mall-agent/src/test/java/com/macro/mall/agent/application/ShoppingToolFactoryTest.java`
- Test: `mall-agent/src/test/java/com/macro/mall/agent/application/AgentOrchestratorTest.java`

**Interfaces:**
- Produces: `Flux<AgentEvent> AgentOrchestrator.stream(AgentTurnCommand command)`.
- Consumes: Spring AI `ChatModel`, domain ports, repositories, `PendingActionService`, and the authenticated member ID already stored in `AgentTurnCommand`.

- [ ] **Step 1: Write the failing tool security test**

```java
@Test
void toolSchemaDoesNotExposeMemberId() {
    AgentExecutionContext context = new AgentExecutionContext(42L, 7L, 8L, "trace-1");
    ToolCallback[] callbacks = factory.create(context);

    assertThat(callbacks).extracting(ToolCallback::getName)
            .containsExactlyInAnyOrder("searchProducts", "getProductDetails", "compareProducts",
                    "calculateBestPromotion", "getMemberPreferences", "prepareAddToCart");
    assertThat(callbacks).allSatisfy(callback ->
            assertThat(callback.getToolDefinition().inputSchema()).doesNotContain("memberId"));
}
```

- [ ] **Step 2: Write the failing execution-budget test**

```java
@Test
void stopsAfterFiveToolCalls() {
    when(chatModel.call(any(Prompt.class))).thenReturn(
            toolCall("searchProducts"), toolCall("searchProducts"), toolCall("searchProducts"),
            toolCall("searchProducts"), toolCall("searchProducts"), toolCall("searchProducts"));

    StepVerifier.create(orchestrator.stream(TestTurns.command(42L)))
            .expectNextMatches(event -> event.type() == AgentEventType.MESSAGE_STARTED)
            .thenConsumeWhile(event -> event.type() != AgentEventType.MESSAGE_FAILED)
            .expectNextMatches(event -> event.errorCode().equals("TOOL_BUDGET_EXCEEDED"))
            .verifyComplete();
}
```

- [ ] **Step 3: Verify both tests fail**

Run: `mvn -DskipTests=false -pl mall-agent -Dtest=ShoppingToolFactoryTest,AgentOrchestratorTest test`

Expected: FAIL because tools and orchestrator do not exist.

- [ ] **Step 4: Implement request-scoped callbacks**

Create callback objects per turn so the authenticated member is captured server-side:

```java
public ToolCallback[] create(AgentExecutionContext context) {
    ShoppingTools tools = new ShoppingTools(context, catalog, promotions, preferences, pendingActions);
    return ToolCallbacks.from(tools);
}

final class ShoppingTools {
    @Tool(description = "Search currently listed products using validated shopping constraints")
    ProductSearchResult searchProducts(@Valid ProductSearchRequest request) {
        return ProductSearchResult.from(catalog.search(request.toCriteria()));
    }

    @Tool(description = "Prepare an add-to-cart action that still requires explicit user confirmation")
    PendingActionView prepareAddToCart(@Valid PrepareCartRequest request) {
        return PendingActionView.from(pendingActions.prepare(
                context.conversationId(), context.memberId(), request.toPayload()));
    }
}
```

- [ ] **Step 5: Configure Qwen through Spring AI auto-configuration**

```java
@Configuration(proxyBeanMethods = false)
@Profile("!agent-mock")
class QwenChatModelConfiguration {
    @Bean
    ChatClient shoppingChatClient(ChatModel chatModel) {
        return ChatClient.builder(chatModel).build();
    }
}
```

```yaml
spring:
  config:
    activate:
      on-profile: "!agent-mock"
  ai:
    model:
      chat: openai
    openai:
      api-key: ${DASHSCOPE_API_KEY}
      base-url: ${DASHSCOPE_BASE_URL:https://dashscope.aliyuncs.com/compatible-mode}
      chat:
        completions-path: /v1/chat/completions
        options:
          model: ${DASHSCOPE_MODEL:qwen-plus}
          temperature: 0.2
mall:
  agent:
    model: ${DASHSCOPE_MODEL:qwen-plus}
    max-tool-calls: ${AGENT_MAX_TOOL_CALLS:5}
    turn-timeout: ${AGENT_TURN_TIMEOUT:45s}
    tool-timeout: ${AGENT_TOOL_TIMEOUT:3s}
    pending-action-ttl: ${AGENT_PENDING_ACTION_TTL:10m}
    conversation-retention-days: ${AGENT_RETENTION_DAYS:90}
    mock-enabled: false
```

Add an `ApplicationContextRunner` test with `ConfigDataApplicationContextInitializer`, `spring.config.import=classpath:application-agent.yml`, the non-mock profile, and no `DASHSCOPE_API_KEY`; expected startup failure contains the property name but never a key value. A second test supplies `DASHSCOPE_API_KEY=fake-test-key` and asserts one `ChatClient` bean. The literal is test-only and is included in the documented Gitleaks allowlist by exact line fingerprint, never by a broad path exclusion.

- [ ] **Step 6: Implement the explicit tool loop**

Use a minimal authenticated command and a factory that always receives persisted identifiers explicitly:

```java
public record AgentTurnCommand(long conversationId, long memberId, String content) {
    public AgentTurnCommand {
        if (conversationId < 1 || memberId < 1) throw new IllegalArgumentException("Invalid turn owner");
        if (content == null || content.isBlank() || content.length() > 2000) {
            throw new IllegalArgumentException("Message content must contain 1..2000 characters");
        }
    }
}

public final class AgentEvents {
    public static AgentEvent failed(long conversationId, long messageId, long sequence,
                                    String traceId, String code, Instant now) {
        return new AgentEvent(conversationId, messageId, sequence, AgentEventType.MESSAGE_FAILED,
                traceId, Map.of(), code, now);
    }
    private AgentEvents() {}
}
```

`AgentEvents` also implements `started`, `delta`, `toolStarted`, `toolCompleted`, `toolFailed`, `artifact`, `actionRequired`, and `completed` with the same explicit identifier/sequence pattern.

The orchestrator must:

```java
public Flux<AgentEvent> stream(AgentTurnCommand command) {
    return Flux.defer(() -> {
        conversations.findOwned(command.conversationId(), command.memberId())
                .orElseThrow(() -> AgentApplicationException.notFound("CONVERSATION_NOT_FOUND"));
        messages.append(AgentMessage.user(command.conversationId(), command.content(), clock.instant()));
        AgentMessage assistant = messages.append(AgentMessage.assistantPending(
                command.conversationId(), AgentSystemPrompt.VERSION, properties.model(), clock.instant()));
        ExecutionState state = ExecutionState.start(command, assistant.id(),
                UUID.randomUUID().toString(), properties.maxToolCalls());
        return executeModelAndTools(state)
                .timeout(properties.turnTimeout())
                .onErrorResume(TimeoutException.class, error -> Flux.just(AgentEvents.failed(
                        state.conversationId(), state.assistantMessageId(), state.nextSequence(),
                        state.traceId(), "TURN_TIMEOUT", clock.instant())));
    });
}
```

Use Spring AI's user-controlled tool-calling manager for each iteration. Emit `tool.started`, execute a validated callback, persist a redacted tool record, emit `tool.completed` or `tool.failed`, append the tool result to conversation history, and repeat only while budget remains.

- [ ] **Step 7: Run orchestrator and schema tests**

Run: `mvn -DskipTests=false -pl mall-agent -Dtest=ShoppingToolFactoryTest,AgentOrchestratorTest test`

Expected: PASS; Mockito verifies no sixth tool execution and no callback schema contains `memberId`.

- [ ] **Step 8: Commit**

```bash
git add mall-agent/src/main/java/com/macro/mall/agent/application mall-agent/src/main/java/com/macro/mall/agent/infrastructure/ai mall-agent/src/test
git commit -m "feat(agent): orchestrate Qwen commerce tools"
```

---

### Task 6: Expose owner-scoped REST and SSE APIs

**Files:**
- Create: `mall-agent/src/main/java/com/macro/mall/agent/api/AgentConversationController.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/api/AgentActionController.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/api/AgentPreferenceController.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/api/AgentExceptionHandler.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/api/dto/AgentApiModels.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/api/sse/AgentSseMapper.java`
- Create: `mall-agent/src/main/java/com/macro/mall/agent/application/AgentEventReplayService.java`
- Test: `mall-agent/src/test/java/com/macro/mall/agent/api/AgentConversationControllerTest.java`
- Test: `mall-agent/src/test/java/com/macro/mall/agent/api/AgentActionControllerTest.java`

**Interfaces:**
- Produces: the REST and SSE contract frozen in the approved design.
- Consumes: `CurrentMemberPort`, `AgentOrchestrator`, conversation services, preference services, and `PendingActionService`.

- [ ] **Step 1: Write failing WebFlux controller tests**

```java
@WebFluxTest(AgentConversationController.class)
class AgentConversationControllerTest {
    @Test
    void streamsTypedEventsForOwnedConversation() {
        when(currentMember.requireMemberId()).thenReturn(42L);
        when(orchestrator.stream(any())).thenReturn(Flux.just(
                AgentEvents.started(7L, 8L, 0L, "trace-1", now),
                AgentEvents.delta(7L, 8L, 1L, "trace-1", "推荐", now),
                AgentEvents.completed(7L, 8L, 2L, "trace-1", now)));

        webTestClient.post().uri("/agent/conversations/7/messages")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue(Map.of("content", "推荐开发本"))
                .exchange()
                .expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM)
                .returnResult(String.class)
                .getResponseBody()
                .as(StepVerifier::create)
                .expectNextCount(3)
                .verifyComplete();
    }
}
```

- [ ] **Step 2: Verify controller tests fail**

Run: `mvn -DskipTests=false -pl mall-agent -Dtest=AgentConversationControllerTest,AgentActionControllerTest test`

Expected: FAIL because the controllers are missing.

- [ ] **Step 3: Implement REST and SSE endpoints**

```java
@RestController
@RequestMapping("/agent/conversations")
@Validated
public class AgentConversationController {
    @PostMapping(path = "/{conversationId}/messages", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<AgentSseEvent>> send(
            @PathVariable long conversationId,
            @Valid @RequestBody SendAgentMessageRequest request) {
        long memberId = currentMember.requireMemberId();
        return orchestrator.stream(new AgentTurnCommand(conversationId, memberId, request.content()))
                .map(sseMapper::toServerSentEvent);
    }

    @GetMapping(path = "/{conversationId}/messages/{messageId}/events",
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<AgentSseEvent>> replay(
            @PathVariable long conversationId,
            @PathVariable long messageId,
            @RequestHeader(name = "Last-Event-ID", defaultValue = "0") long lastEventId) {
        long memberId = currentMember.requireMemberId();
        return replayService.replay(conversationId, messageId, memberId, lastEventId)
                .map(sseMapper::toServerSentEvent);
    }
}
```

`AgentSseMapper` freezes these wire names: `MESSAGE_STARTED -> message.started`, `TEXT_DELTA -> message.delta`, `TOOL_STARTED -> tool.started`, `TOOL_COMPLETED -> tool.completed`, `TOOL_FAILED -> tool.failed`, `ACTION_REQUIRED -> action.required`, `MESSAGE_COMPLETED -> message.completed`, and `MESSAGE_FAILED -> message.failed`. `ARTIFACT_UPDATED` maps by validated `data.artifactType`: only `product-cards` and `comparison` are accepted, producing `artifact.product-cards` and `artifact.comparison`. The SSE `id` is the decimal event sequence and every `data` object includes that same `sequence`.

Set message content length to `1..2000`, use stable error codes, and never serialize exception messages or stack traces.

- [ ] **Step 4: Implement action confirmation mapping**

```java
@PostMapping("/{actionId}/confirm")
public CommonResult<ActionConfirmationResponse> confirm(@PathVariable long actionId) {
    long memberId = currentMember.requireMemberId();
    return CommonResult.success(ActionConfirmationResponse.from(actions.confirm(actionId, memberId)));
}
```

- [ ] **Step 5: Test validation, owner mismatch and generic errors**

Add a replay test that inserts sequences 1, 2 and 3, requests with `Last-Event-ID: 1`, and asserts only 2 and 3 are returned. Repeat with another member and expect 404 without revealing whether the conversation exists.

Run: `mvn -DskipTests=false -pl mall-agent -Dtest='*ControllerTest' test`

Expected: PASS; invalid content returns 400, missing auth maps to 401, unknown owned resources return 404, state conflicts return 409.

- [ ] **Step 6: Run the full module suite**

Run: `mvn -DskipTests=false -pl mall-agent -am test`

Expected: PASS with no real Qwen call.

- [ ] **Step 7: Commit**

```bash
git add mall-agent
git commit -m "feat(agent): expose streaming shopping APIs"
```
