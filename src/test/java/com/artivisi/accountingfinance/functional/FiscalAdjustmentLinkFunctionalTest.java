package com.artivisi.accountingfinance.functional;

import com.artivisi.accountingfinance.dto.JournalEntryRequest;
import com.artivisi.accountingfinance.enums.VoidReason;
import com.artivisi.accountingfinance.functional.service.ServiceTestDataInitializer;
import com.artivisi.accountingfinance.repository.ChartOfAccountRepository;
import com.artivisi.accountingfinance.repository.TransactionRepository;
import com.artivisi.accountingfinance.service.TransactionApiService;
import com.artivisi.accountingfinance.service.TransactionService;
import com.artivisi.accountingfinance.ui.PlaywrightTestBase;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.microsoft.playwright.APIRequest;
import com.microsoft.playwright.APIRequestContext;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.RequestOptions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Issue #66: fiscal adjustment links and the transaction-level koreksi fiskal flag, through the API and
 * the web UI. Reserved test years 2205 (API) and 2206 (web).
 */
@DisplayName("Fiscal adjustment links and transaction flags")
@Import(ServiceTestDataInitializer.class)
class FiscalAdjustmentLinkFunctionalTest extends PlaywrightTestBase {

    private static final String DEDUCTIBLE = "5.8.01";
    private static final String NON_DEDUCTIBLE = "5.8.04";
    private static final String PASAL = "Pasal 6 ayat (1) UU PPh";

    @Autowired private ChartOfAccountRepository accountRepository;
    @Autowired private TransactionService transactionService;
    @Autowired private TransactionApiService transactionApiService;
    @Autowired private TransactionRepository transactionRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private APIRequestContext api;

    @BeforeEach
    void setUp() {
        api = playwright.request().newContext(new APIRequest.NewContextOptions().setBaseURL(baseUrl()));
    }

    @AfterEach
    void tearDown() {
        api.dispose();
    }

    @Test
    @DisplayName("API: links on create/update with sum check; flag, generate a linked draft; void sets reviewRequired")
    void apiLinksFlagsAndReview() throws Exception {
        String token = deviceToken();
        UUID a = post(DEDUCTIBLE, "1591500", LocalDate.of(2205, 4, 2));
        UUID b = post(NON_DEDUCTIBLE, "400000", LocalDate.of(2205, 5, 2));
        UUID c = post(NON_DEDUCTIBLE, "331042", LocalDate.of(2205, 6, 2));

        Map<String, Object> mismatched = adjustment("700000", List.of(link(b, "400000"), link(c, "331042")));
        assertThat(json(api.post("/api/fiscal-adjustments", withBody(token, mismatched)), 400).get("message").asText())
                .isEqualTo("Jumlah koreksi 700000 tidak sama dengan jumlah transaksi yang ditautkan 731042");

        JsonNode created = json(api.post("/api/fiscal-adjustments",
                withBody(token, adjustment("731042", List.of(link(b, "400000"), link(c, "331042"))))), 201);
        String adjustmentId = created.get("id").asText();
        assertThat(created.get("reviewRequired").asBoolean()).isFalse();
        assertThat(created.get("links")).hasSize(2);
        assertLinkCarriesJournalNumber(created.get("links").get(0));

        // update without links keeps them
        Map<String, Object> noLinks = adjustment("731042", null);
        JsonNode updated = json(api.put("/api/fiscal-adjustments/" + adjustmentId, withBody(token, noLinks)), 200);
        assertThat(updated.get("links")).hasSize(2);

        // flag on a deductible account, generate a linked draft
        assertThat(api.put("/api/fiscal-adjustments/transaction-flags/" + b,
                withBody(token, flag(NON_DEDUCTIBLE))).status()).isEqualTo(400);
        JsonNode flagged = json(api.put("/api/fiscal-adjustments/transaction-flags/" + a,
                withBody(token, flag(DEDUCTIBLE))), 200);
        assertThat(new BigDecimal(flagged.get("amount").asText())).isEqualByComparingTo("1591500");
        assertThat(json(api.get("/api/fiscal-adjustments/transaction-flags?year=2205", auth(token)), 200))
                .hasSize(1);

        assertGeneratedDraftLinks(token, a);

        // void a linked transaction: the confirmed adjustment needs review, amount unchanged
        transactionService.voidTransaction(c, VoidReason.INPUT_ERROR, "uji", "admin");
        JsonNode listed = json(api.get("/api/fiscal-adjustments?year=2205&status=CONFIRMED", auth(token)), 200);
        JsonNode review = null;
        for (JsonNode adj : listed) {
            if (adjustmentId.equals(adj.get("id").asText())) {
                review = adj;
            }
        }
        assertThat(review).isNotNull();
        assertThat(review.get("reviewRequired").asBoolean()).isTrue();
        assertThat(review.get("reviewReason").asText()).contains("dibatalkan");
        assertThat(new BigDecimal(review.get("amount").asText())).isEqualByComparingTo("731042");

        assertThat(api.delete("/api/fiscal-adjustments/transaction-flags/" + a + "?accountCode=" + DEDUCTIBLE, auth(token)).status())
                .isEqualTo(204);
        assertThat(api.delete("/api/fiscal-adjustments/transaction-flags/" + a + "?accountCode=" + DEDUCTIBLE, auth(token)).status())
                .isEqualTo(404);
    }

    /** A link names its transaction's journal number: the journal_number of its lines without the -NN suffix. */
    private void assertLinkCarriesJournalNumber(JsonNode link) {
        assertThat(link.get("status").asText()).isEqualTo("POSTED");
        assertThat(link.get("transactionNumber").asText()).isNotBlank();
        UUID linked = UUID.fromString(link.get("transactionId").asText());
        List<String> lineNumbers = jdbcTemplate.queryForList(
                "SELECT journal_number FROM journal_entries WHERE id_transaction = ? ORDER BY journal_number",
                String.class, linked);
        assertThat(lineNumbers).hasSizeGreaterThanOrEqualTo(2).allMatch(n -> n.matches("JE-\\d{4}-\\d+-\\d{2}"));
        String journalNumber = lineNumbers.get(0).substring(0, lineNumbers.get(0).length() - 3);
        assertThat(link.get("journalNumbers")).hasSize(1);
        assertThat(link.get("journalNumbers").get(0).asText()).isEqualTo(journalNumber);
    }

    /** Generating 2205 drafts one adjustment from the flagged transaction, linked to it. */
    private void assertGeneratedDraftLinks(String token, UUID flaggedTransaction) throws Exception {
        JsonNode generated = json(api.post("/api/fiscal-adjustments/generate?year=2205", auth(token)), 200);
        JsonNode flagDraft = null;
        for (JsonNode d : generated.get("drafts")) {
            if (PASAL.equals(d.get("pasal").asText())) {
                flagDraft = d;
            }
        }
        assertThat(flagDraft).as("draft from the flagged transaction in %s", generated).isNotNull();
        assertThat(new BigDecimal(flagDraft.get("amount").asText())).isEqualByComparingTo("1591500");
        assertThat(flagDraft.get("links").get(0).get("transactionId").asText()).isEqualTo(flaggedTransaction.toString());
        assertThat(generated.get("flagsCoveredByAccount")).isEmpty();
    }

    @Test
    @DisplayName("Web: flag on the transaction page, draft lists the linked transaction, voiding it shows 'Perlu ditinjau' and an SPT checklist warning")
    void webFlagDraftAndReview() {
        UUID writeOff = post(DEDUCTIBLE, "1591500", LocalDate.of(2206, 4, 2));
        String number = transactionRepository.findById(writeOff).orElseThrow().getTransactionNumber();

        loginAsAdmin();
        navigateTo("/transactions/" + writeOff);
        waitForPageLoad();
        assertThat(page.locator("#fiscal-flag-section")).isVisible();
        page.locator("#fiscal-flag-account").selectOption(DEDUCTIBLE);
        page.locator("#fiscal-flag-category").selectOption("PERMANENT");
        page.locator("#fiscal-flag-direction").selectOption("POSITIVE");
        page.locator("#fiscal-flag-pasal").fill(PASAL);
        page.locator("#btn-fiscal-flag").click();
        waitForPageLoad();
        assertThat(page.locator("[data-testid='fiscal-flag-" + DEDUCTIBLE + "']")).containsText(PASAL);

        navigateTo("/reports/rekonsiliasi-fiskal?year=2206");
        waitForPageLoad();
        page.locator("#btn-generate-drafts").click();
        waitForPageLoad();
        Locator draft = page.locator("[data-testid='draft-" + DEDUCTIBLE + "']");
        assertThat(draft.locator("[data-testid='adjustment-links'] a")).hasText(number);
        String journalNumber = jdbcTemplate.queryForObject("SELECT DISTINCT left(journal_number, -3) FROM journal_entries "
                + "WHERE id_transaction = ?", String.class, writeOff);
        assertThat(draft.locator("[data-testid='link-journal-numbers']")).hasText(journalNumber);
        assertThat(draft.locator("input[name='amount']")).not().isEditable();
        draft.locator(".btn-confirm-draft").click();
        waitForPageLoad();

        navigateTo("/transactions/" + writeOff);
        waitForPageLoad();
        assertThat(page.locator("#fiscal-adjustment-links")).containsText("2206:");
        assertThat(page.locator("#fiscal-adjustment-links")).containsText("CONFIRMED");

        transactionService.voidTransaction(writeOff, VoidReason.INPUT_ERROR, "uji", "admin");

        navigateTo("/reports/rekonsiliasi-fiskal?year=2206");
        waitForPageLoad();
        Locator row = page.locator("#adjustment-items tr").filter(new Locator.FilterOptions().setHasText(number));
        assertThat(row.locator("[data-testid='adjustment-review']")).hasText("Perlu ditinjau");
        assertThat(row.locator("[data-testid='adjustment-links']")).containsText("VOID");

        navigateTo("/reports/spt-checklist?year=2206");
        waitForPageLoad();
        assertThat(page.locator("[data-testid='adjustment-review-warning']"))
                .containsText("1 koreksi fiskal perlu ditinjau");
        assertThat(page.locator("[data-testid='adjustment-review-warning']")).containsText(number);
    }

    private Map<String, Object> adjustment(String amount, List<Map<String, Object>> links) {
        Map<String, Object> body = new java.util.HashMap<>(Map.of(
                "year", 2205, "description", "Sanksi pajak", "adjustmentCategory", "PERMANENT",
                "adjustmentDirection", "POSITIVE", "amount", new BigDecimal(amount),
                "accountCode", NON_DEDUCTIBLE, "pasal", "Pasal 9 ayat (1) huruf k UU PPh"));
        if (links != null) {
            body.put("links", links);
        }
        return body;
    }

    private static Map<String, Object> link(UUID transactionId, String amount) {
        return Map.of("transactionId", transactionId.toString(), "amount", new BigDecimal(amount));
    }

    private static Map<String, Object> flag(String accountCode) {
        return Map.of("accountCode", accountCode, "adjustmentCategory", "PERMANENT",
                "adjustmentDirection", "POSITIVE", "pasal", PASAL);
    }

    private UUID post(String accountCode, String amount, LocalDate date) {
        BigDecimal value = new BigDecimal(amount);
        UUID account = accountRepository.findByAccountCode(accountCode).orElseThrow().getId();
        UUID bank = accountRepository.findByAccountCode("1.1.02").orElseThrow().getId();
        UUID id = transactionApiService.createJournalEntry(new JournalEntryRequest(date, "Uji koreksi " + accountCode, null, List.of(
                new JournalEntryRequest.JournalLineRequest(account, value, BigDecimal.ZERO),
                new JournalEntryRequest.JournalLineRequest(bank, BigDecimal.ZERO, value))), "admin").transactionId();
        transactionService.post(id, "admin");
        return id;
    }

    private static RequestOptions auth(String token) {
        return RequestOptions.create().setHeader("Authorization", "Bearer " + token);
    }

    private static RequestOptions withBody(String token, Object body) {
        return auth(token).setHeader("Content-Type", "application/json").setData(body);
    }

    private JsonNode json(APIResponse response, int status) throws Exception {
        org.assertj.core.api.Assertions.assertThat(response.status()).as(response.text()).isEqualTo(status);
        return objectMapper.readTree(response.text());
    }

    private String deviceToken() throws Exception {
        APIResponse codeResponse = api.post("/api/device/code", RequestOptions.create()
                .setHeader("Content-Type", "application/json").setData(Map.of("clientId", "fiscal-link-test")));
        JsonNode code = json(codeResponse, 200);

        loginAsAdmin();
        navigateTo("/device?code=" + code.get("userCode").asText());
        waitForPageLoad();
        page.locator("input[name='deviceName']").fill("Fiscal Link Test");
        page.locator("button[type='submit']:has-text('Otorisasi Perangkat')").click();
        waitForPageLoad();

        AtomicReference<String> ref = new AtomicReference<>();
        await().atMost(Duration.ofSeconds(20)).pollInterval(Duration.ofSeconds(2)).until(() -> {
            APIResponse tokenResponse = api.post("/api/device/token", RequestOptions.create()
                    .setHeader("Content-Type", "application/json").setData(Map.of("deviceCode", code.get("deviceCode").asText())));
            if (tokenResponse.ok()) {
                ref.set(objectMapper.readTree(tokenResponse.text()).get("accessToken").asText());
                return true;
            }
            return false;
        });
        return ref.get();
    }
}
