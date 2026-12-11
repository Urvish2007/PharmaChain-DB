package com.pharmachain.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.pharmachain.ai.CoreDataTools;
import com.pharmachain.ai.QualityAuditTools;
import com.pharmachain.ai.ReadOnlySqlTool;
import com.pharmachain.ai.SalesTools;
import com.pharmachain.ai.StaffTools;
import com.pharmachain.ai.SupplyChainTools;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Boots a real, disposable PostgreSQL 16 container, loads the exact schema this project ships
 * (DDL + seed data + all four triggers + all three views + the recall procedure, plus the
 * app_user security table and its seeded demo accounts), then drives the running Spring Boot
 * app through MockMvc. An in-memory database (H2 etc.) cannot be used here because it does not
 * understand PL/pgSQL triggers - these tests would pass even if trg_deduct_stock_on_dispense or
 * trg_prevent_bad_sales were silently broken, and they'd also miss real BCrypt/JWT behavior.
 *
 * <p>The schema is loaded with a raw `psql -f` exec per file (not Testcontainers'
 * withInitScript), because withInitScript's naive statement splitter does not understand
 * Postgres's dollar-quoted ($$ ... $$) function bodies and would mangle the trigger/procedure
 * definitions.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BusinessRuleIntegrationTest {

    private static final DockerImageName PGVECTOR_IMAGE =
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres");

    /**
     * Same order as db/setup.sh. These are the real scripts from /db (put on the test classpath
     * by pom.xml's testResources), not copies, so the tests always run against the shipped schema.
     */
    private static final List<String> SCHEMA_FILES = List.of(
            "01_schema_and_data.sql",
            "02_security_schema.sql",
            "03_fda_compliance_triggers.sql",
            "03_staff_expansion.sql",
            "03_1000_medicines.sql",
            "04_audit_ledger.sql",
            "05_multi_facility.sql",
            "06_serialization_and_tracking.sql");

    @Container
    static PostgreSQLContainer<?> POSTGRES = createContainer();

    private static PostgreSQLContainer<?> createContainer() {
        PostgreSQLContainer<?> container = new PostgreSQLContainer<>(PGVECTOR_IMAGE)
                .withDatabaseName("pharmachain")
                .withUsername("postgres")
                .withPassword("postgres");
        for (String file : SCHEMA_FILES) {
            container.withCopyFileToContainer(MountableFile.forClasspathResource("db/" + file), "/db/" + file);
        }
        return container;
    }


    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        POSTGRES.start(); // PER_CLASS: Spring builds the context before @Container would start it
        // app.jwt.secret has no default (by design) - tests supply their own throwaway key
        registry.add("app.jwt.secret", () -> "integration-test-only-secret-0123456789-abcdefghijklmnop");
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        // No Ollama in this test environment - the VectorStore bean itself still gets created
        // (schema init only touches Postgres, not the embedding model), but skip the startup
        // ingestion step, which would otherwise try to call Ollama and fail.
        registry.add("app.ai.ingest-compliance-docs-on-startup", () -> "false");
        // Guarantees OpenAiChatModel bean construction succeeds even with no real key
        // present in this environment; nothing here exercises an actual Groq API call.
        registry.add("spring.ai.openai.api-key", () -> "test-key-placeholder");
        registry.add("spring.ai.openai.base-url", () -> "https://api.groq.com/openai");
    }

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    private String adminToken;

    @BeforeAll
    void setUp() throws Exception {
        for (String file : SCHEMA_FILES) {
            loadSchemaFile("/db/" + file);
        }
        adminToken = login("admin", "Admin@123");
    }

    /**
     * Every script must load with ZERO errors: ON_ERROR_STOP=1 makes psql exit non-zero on the
     * first failing statement. (Deliberate rule-violation demos live in db/demo/, not here.)
     */
    private void loadSchemaFile(String containerPath) throws Exception {
        ExecResult result = POSTGRES.execInContainer(
                "psql", "-U", POSTGRES.getUsername(), "-d", POSTGRES.getDatabaseName(),
                "-v", "ON_ERROR_STOP=1", "-q", "-f", containerPath);
        if (result.getExitCode() != 0) {
            throw new IllegalStateException("Failed to load " + containerPath + ":\n" + result.getStderr());
        }
    }

    private String login(String username, String password) throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "%s"}
                                """.formatted(username, password)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode node = objectMapper.readTree(body);
        return node.get("token").asText();
    }

    // ---------------------------------------------------------------------
    // Auth itself
    // ---------------------------------------------------------------------

    @Test
    void loggingInWithValidCredentialsReturnsABearerToken() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "admin", "password": "Admin@123"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    void loggingInWithAWrongPasswordIsRejected() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "admin", "password": "not-the-right-password"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void callingAProtectedEndpointWithNoTokenIsRejected() throws Exception {
        mockMvc.perform(post("/api/v1/sales")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"invoiceNo": 9200, "transactionDate": "2024-01-15", "currency": "INR",
                                 "accountNo": "ACC011", "totalValue": 5000.00, "batchNo": 5001, "saleQty": 10}
                                """))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aSalesAccountCannotDeleteMasterData() throws Exception {
        String salesToken = login("sales.rep", "Sales@123");
        mockMvc.perform(delete("/api/v1/materials/MAT001")
                        .header("Authorization", "Bearer " + salesToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    // ---------------------------------------------------------------------
    // Business rules, now driven through an authenticated admin session
    // ---------------------------------------------------------------------

    /**
     * Item_ID 2 (MAT002) has a Stock of 2000 in the seed data. Asking to dispense far more than
     * that is rejected by BatchService's stock check (trg_deduct_stock_on_dispense is the second
     * line of defence behind it) - and the app must return a clean 422, not a 500.
     */
    @Test
    void dispensingMoreThanAvailableStockIsBlockedByTheDatabaseTrigger() throws Exception {
        mockMvc.perform(post("/api/v1/batches/5001/dispense")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"itemId": 2, "quantityIssued": 999999}
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("BUSINESS_RULE_VIOLATION"));
    }

    /** Batch 5003's only QC report (PQC003) is FAILED (status R) - trg_prevent_bad_sales must block the sale. */
    @Test
    void sellingABatchThatFailedQcIsBlockedByTheDatabaseTrigger() throws Exception {
        mockMvc.perform(post("/api/v1/sales")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"invoiceNo": 9101, "transactionDate": "2024-01-15", "currency": "INR",
                                 "accountNo": "ACC011", "totalValue": 5000.00, "batchNo": 5003, "saleQty": 10}
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("DB_RULE_VIOLATION"));
    }

    /** Batch 5000 does not exist in Product_Quality_Check at all - "untested" must also be blocked. */
    @Test
    void sellingAnUntestedBatchIsBlockedByTheDatabaseTrigger() throws Exception {
        mockMvc.perform(post("/api/v1/sales")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"invoiceNo": 9102, "transactionDate": "2024-01-15", "currency": "INR",
                                 "accountNo": "ACC011", "totalValue": 5000.00, "batchNo": 5000, "saleQty": 10}
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("DB_RULE_VIOLATION"));
    }

    /** Batch 5001's QC report (PQC001) is PASSED and the batch is released (A) - the sale must succeed end to end. */
    @Test
    void sellingABatchThatPassedQcSucceeds() throws Exception {
        mockMvc.perform(post("/api/v1/sales")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"invoiceNo": 9103, "transactionDate": "2024-01-15", "currency": "INR",
                                 "accountNo": "ACC011", "totalValue": 5000.00, "batchNo": 5001, "saleQty": 10}
                                """))
                .andExpect(status().isCreated());
    }

    /** A batch dated in the future must be rejected before it ever reaches the database. */
    @Test
    void creatingABatchWithAFutureManufacturingDateIsRejected() throws Exception {
        mockMvc.perform(post("/api/v1/batches")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"batchNo": 7000, "batchSize": 1000, "mfgDate": "2099-01-01",
                                 "expDate": "2099-08-01", "productId": "PRD001"}
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("BUSINESS_RULE_VIOLATION"));
    }

    // ---------------------------------------------------------------------
    // Regression tests for this review pass: Spring Data JPA's save() calls merge() (not
    // persist()) whenever a manually-assigned @Id is already non-null, which is always true for
    // every client-supplied id in this project. Before the fix, a duplicate id would silently
    // overwrite the existing row instead of failing - these prove it now fails clearly instead.
    // ---------------------------------------------------------------------

    @Test
    void creatingAMaterialWithAnIdThatAlreadyExistsIsRejectedNotSilentlyOverwritten() throws Exception {
        String body = """
                {"materialId": "MAT999", "materialName": "Test Material", "materialType": "Excipient",
                 "storageCondition": "Room Temp", "shelfLife": 24, "therapeuticCategory": "None",
                 "materialState": "Solid", "hazardous": false, "inflammable": false, "uom": "kg",
                 "reorderLevel": 100}
                """;

        // First creation succeeds...
        mockMvc.perform(post("/api/v1/materials")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());

        // ...a second creation with the same id must be rejected, not silently accepted as an edit.
        mockMvc.perform(post("/api/v1/materials")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("BUSINESS_RULE_VIOLATION"));
    }

    @Test
    void dispensingTheSameLotToTheSameBatchTwiceIsRejectedNotSilentlyMerged() throws Exception {
        String body = """
                {"itemId": 1, "quantityIssued": 5}
                """;

        mockMvc.perform(post("/api/v1/batches/5002/dispense")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());

        // A second dispense of the exact same (batch, item) pair must be rejected. Before the
        // fix, this would silently UPDATE quantity_issued without trg_deduct_stock_on_dispense
        // re-firing (it's a BEFORE INSERT trigger), silently drifting the stock ledger.
        mockMvc.perform(post("/api/v1/batches/5002/dispense")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("BUSINESS_RULE_VIOLATION"));
    }

    // ---------------------------------------------------------------------
    // Regression tests: malformed client input must come back as 400, not a generic 500.
    // ---------------------------------------------------------------------

    @Test
    void aNonNumericBatchNumberInThePathReturns400NotA500() throws Exception {
        mockMvc.perform(get("/api/v1/batches/not-a-number")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));
    }

    @Test
    void malformedJsonBodyReturns400NotA500() throws Exception {
        mockMvc.perform(post("/api/v1/materials")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ this is not valid json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST_BODY"));
    }

    // ---------------------------------------------------------------------
    // Regression tests: AUDITOR is read-only across every write endpoint in the project.
    // ---------------------------------------------------------------------

    @Test
    void auditorCannotCreateMaterials() throws Exception {
        String auditorToken = login("auditor", "Audit@123");
        mockMvc.perform(post("/api/v1/materials")
                        .header("Authorization", "Bearer " + auditorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"materialId": "MAT998", "materialName": "Test", "materialType": "Excipient",
                                 "storageCondition": "Room Temp", "shelfLife": 24, "therapeuticCategory": "None",
                                 "materialState": "Solid", "hazardous": false, "inflammable": false, "uom": "kg",
                                 "reorderLevel": 100}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void warehouseManagerCanCreateMaterials() throws Exception {
        String whToken = login("wh.manager", "Wh@12345");
        mockMvc.perform(post("/api/v1/materials")
                        .header("Authorization", "Bearer " + whToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"materialId": "MAT997", "materialName": "Test", "materialType": "Excipient",
                                 "storageCondition": "Room Temp", "shelfLife": 24, "therapeuticCategory": "None",
                                 "materialState": "Solid", "hazardous": false, "inflammable": false, "uom": "kg",
                                 "reorderLevel": 100}
                                """))
                .andExpect(status().isCreated());
    }

    // ---------------------------------------------------------------------
    // Regression tests for the second review pass
    // ---------------------------------------------------------------------

    /** 5004 was recalled in the seed data. Before the fix, only FAILED was blocked, so a RECALLED batch could be sold. */
    @Test
    void sellingARecalledBatchIsBlocked() throws Exception {
        mockMvc.perform(post("/api/v1/sales")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"invoiceNo": 9104, "transactionDate": "2024-01-15", "currency": "INR",
                                 "accountNo": "ACC011", "totalValue": 100.00, "batchNo": 5004, "saleQty": 1}
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("DB_RULE_VIOLATION"));
    }

    /** Selling more units than are left unsold must be blocked. */
    @Test
    void overSellingABatchIsBlocked() throws Exception {
        mockMvc.perform(post("/api/v1/sales")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"invoiceNo": 9105, "transactionDate": "2024-01-15", "currency": "INR",
                                 "accountNo": "ACC011", "totalValue": 100.00, "batchNo": 5002, "saleQty": 99999999}
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("DB_RULE_VIOLATION"));
    }

    /** facility_id is NOT NULL since db/05; a create request without one uses the default facility. */
    @Test
    void creatingABatchWithoutAFacilityUsesTheDefaultFacility() throws Exception {
        mockMvc.perform(post("/api/v1/batches")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"batchNo": 7101, "batchSize": 1000, "mfgDate": "2026-01-01",
                                 "expDate": "2027-01-01", "productId": "PRD001"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.utQA").value("UT"))
                .andExpect(jsonPath("$.facility.facilityId").value("FAC001"));
    }

    /** UT -> (QC PASSED) -> QA -> (QA release by the QUALITY_ASSURANCE role) -> A. */
    @Test
    void aBatchIsReleasedOnlyAfterPassingQc() throws Exception {
        mockMvc.perform(post("/api/v1/batches")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"batchNo": 7102, "batchSize": 1000, "mfgDate": "2026-01-01",
                                 "expDate": "2027-01-01", "productId": "PRD001"}
                                """))
                .andExpect(status().isCreated());

        String qaToken = login("qa.manager", "Qa@12345");

        // Not tested yet -> release refused
        mockMvc.perform(post("/api/v1/batches/7102/qa-release")
                        .header("Authorization", "Bearer " + qaToken))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("BUSINESS_RULE_VIOLATION"));

        mockMvc.perform(post("/api/v1/quality-checks/products")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reportId": "PQC7102", "batchNo": 7102, "analysisDate": "2026-01-10",
                                 "analystName": "Test Analyst", "sampleSize": 10, "processState": "Final",
                                 "test": "Assay", "limits": "95-105%", "results": "PASSED"}
                                """))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/batches/7102/qa-release")
                        .header("Authorization", "Bearer " + qaToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.utQA").value("A"));
    }

    @Test
    void auditorCannotTransferStock() throws Exception {
        String auditorToken = login("auditor", "Audit@123");
        mockMvc.perform(post("/api/v1/transfers/initiate")
                        .header("Authorization", "Bearer " + auditorToken)
                        .param("fromFacility", "FAC001")
                        .param("toFacility", "FAC002")
                        .param("materialId", "MAT001")
                        .param("sourceInvoiceNo", "1001")
                        .param("quantity", "1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void auditorCannotCreateElectronicSignatures() throws Exception {
        String auditorToken = login("auditor", "Audit@123");
        mockMvc.perform(post("/api/v1/signatures")
                        .header("Authorization", "Bearer " + auditorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"password": "Audit@123", "action": "APPROVE", "meaning": "Approved",
                                 "entityName": "Batch", "entityId": "5001"}
                                """))
                .andExpect(status().isForbidden());
    }

    /** The consumer tracking page works without a token, under /api/v1/public. */
    @Test
    void publicTrackingNeedsNoTokenAndFlagsUnknownSerials() throws Exception {
        mockMvc.perform(get("/api/v1/public/tracking/not-a-real-serial"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticityStatus").value("Invalid / Counterfeit"));
    }

    @Test
    void generatingAnUnboundedNumberOfSerialsIsRejected() throws Exception {
        mockMvc.perform(post("/api/v1/serialization/generate/5001")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("count", "50000000"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theAuditLedgerChainVerifies() throws Exception {
        // creates at least one ledger entry, then checks the hash chain end to end
        mockMvc.perform(post("/api/v1/batches")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"batchNo": 7103, "batchSize": 500, "mfgDate": "2026-02-01",
                                 "expDate": "2027-02-01", "productId": "PRD002"}
                                """))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/audit-ledger/verify")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isValid").value(true));
    }

    // ------------------------------------------------------------------ AI copilot data tools
    // Every query the copilot can run is executed here against the real shipped schema, so a
    // renamed column or a broken join fails CI instead of failing silently inside a chat answer.

    @Autowired
    private CoreDataTools coreDataTools;
    @Autowired
    private QualityAuditTools qualityAuditTools;
    @Autowired
    private SupplyChainTools supplyChainTools;
    @Autowired
    private SalesTools salesTools;
    @Autowired
    private StaffTools staffTools;
    @Autowired
    private ReadOnlySqlTool readOnlySqlTool;

    private void signInAs(String role) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "copilot-test", "n/a", List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    @Test
    void copilotCoreToolsReadTheWholeCatalogue() {
        Map<String, Object> overview = coreDataTools.getDatabaseOverview();
        assertThat(overview).containsKeys("counts", "batchesByStatus", "expiry", "productsByType");

        assertThat(coreDataTools.searchMedicines(null, null, 200)).hasSizeGreaterThanOrEqualTo(20);
        assertThat(coreDataTools.searchMedicines("omepra", "Capsule", 5)).isNotEmpty();

        Map<String, Object> medicine = coreDataTools.getMedicineDetails("PRD001");
        assertThat(medicine).containsKeys("product", "formula", "batches", "salesByCustomer", "recalls");
        assertThat(coreDataTools.getMedicineDetails("no-such-medicine-xyz")).containsKey("error");

        assertThat(coreDataTools.searchBatches("A", null, null, false, 3650, 10)).isNotNull();
        assertThat(coreDataTools.searchBatches(null, "para", "FAC001", null, null, null)).isNotNull();

        Map<String, Object> history = coreDataTools.getBatchFullHistory(5001L);
        assertThat(history).containsKeys("batch", "qualityChecks", "materialsDispensed", "productionSteps",
                "sales", "recalls", "serialNumbers", "auditLedger");
        assertThat(coreDataTools.getBatchFullHistory(99999999L)).containsKey("error");
    }

    @Test
    void copilotDomainToolsRunWithoutErrors() {
        assertThat(qualityAuditTools.getQualityChecks(null, "PASSED", null, null, 5)).isNotEmpty();
        assertThat(qualityAuditTools.getQualityChecks("material", null, null, null, 5)).isNotNull();
        assertThat(qualityAuditTools.getRecalls(null)).isNotNull();
        assertThat(qualityAuditTools.getSerialNumbers(null, 5001L)).isNotNull();
        assertThat(qualityAuditTools.getSerialNumbers("NO-SUCH-SERIAL", null)).isEmpty();
        assertThat(qualityAuditTools.getAuditTrail(null, null, null, 5)).containsKeys("ledger", "qcResultChanges");

        assertThat(supplyChainTools.searchMaterials(null, 5)).isNotEmpty();
        assertThat(supplyChainTools.getWarehouseStock(null, null, true, 5)).isNotNull();
        assertThat(supplyChainTools.getFacilitiesAndTransfers()).containsKeys("facilities", "recentTransfers");
        assertThat(supplyChainTools.getEquipmentStatus(null)).isNotNull();

        assertThat(salesTools.getSalesSummary(null, null, null, null))
                .containsKeys("totals", "topMedicines", "topCustomers", "recentInvoices");
        assertThat(salesTools.getSalesSummary("2000-01-01", "2100-12-31", "a", "a")).containsKey("totals");
        assertThat(salesTools.getAccounts(null, null, 5)).isNotEmpty();
    }

    @Test
    void copilotStaffAndCustomSqlRespectRoles() {
        try {
            signInAs("SALES");
            assertThat(staffTools.getStaff(null, null, 5)).isInstanceOf(Map.class);
            assertThat(readOnlySqlTool.runReadOnlySql("SELECT 1 AS one")).containsKey("error");

            signInAs("ADMIN");
            assertThat(staffTools.getStaff(null, null, 5)).isInstanceOf(List.class);
            assertThat(readOnlySqlTool.describeDatabaseSchema(null)).containsKey("tables");
            assertThat(readOnlySqlTool.describeDatabaseSchema("batch")).containsKey("columns");

            Map<String, Object> ok = readOnlySqlTool.runReadOnlySql(
                    "SELECT product_type, count(*) AS n FROM pharma_manufacturing.product_master GROUP BY product_type");
            assertThat(ok).containsKey("rows").doesNotContainKey("error");

            assertThat(readOnlySqlTool.runReadOnlySql("SELECT * FROM pharma_manufacturing.app_user")).containsKey("error");
            assertThat(readOnlySqlTool.runReadOnlySql(
                    "WITH x AS (SELECT 1) SELECT * FROM x")).containsKey("rows");
            // the guard's text filter is not the only protection: the transaction itself is READ ONLY
            assertThat(readOnlySqlTool.runReadOnlySql(
                    "SELECT * FROM pharma_manufacturing.batch WHERE batch_no = 5001")).containsKey("rows");
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
