package com.checkout.payment.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.checkout.payment.gateway.client.BankClient;
import com.checkout.payment.gateway.exception.BankIntegrationException;
import com.checkout.payment.gateway.exception.BankUnavailableException;
import com.checkout.payment.gateway.repository.PaymentsRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Full app over HTTP with a mocked bank and a fixed clock. */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class PaymentGatewayIntegrationTest {

  private static final String AUTHORIZED_CARD = "2222405343248877";

  @TestConfiguration
  static class FixedClockConfig {
    @Bean
    @Primary
    Clock fixedClock() {
      return Clock.fixed(Instant.parse("2026-11-15T10:00:00Z"), ZoneOffset.UTC);
    }
  }

  @Autowired private MockMvc mvc;
  @Autowired private ObjectMapper objectMapper;
  @MockBean private BankClient bankClient;
  @SpyBean private PaymentsRepository paymentsRepository;

  @Test
  void whenBankAuthorizesThenPaymentIsSavedAndFetchable() throws Exception {
    when(bankClient.authorize(any())).thenReturn(true);

    String body =
        postPayment(validRequest())
            .andExpect(status().isCreated())
            .andExpect(header().string("Location", startsWith("/api/payments/")))
            .andExpect(jsonPath("$.status").value("Authorized"))
            .andExpect(jsonPath("$.card_number_last_four").value("8877"))
            .andExpect(jsonPath("$.expiry_month").value(4))
            .andExpect(jsonPath("$.expiry_year").value(2030))
            .andExpect(jsonPath("$.currency").value("GBP"))
            .andExpect(jsonPath("$.amount").value(1050))
            .andExpect(jsonPath("$.card_number").doesNotExist())
            .andExpect(jsonPath("$.cvv").doesNotExist())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String id = objectMapper.readTree(body).get("id").asText();

    mvc.perform(get("/api/payments/" + id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(id))
        .andExpect(jsonPath("$.status").value("Authorized"))
        .andExpect(jsonPath("$.card_number_last_four").value("8877"));
  }

  @Test
  void whenBankDeclinesThenPaymentIsSavedAsDeclined() throws Exception {
    when(bankClient.authorize(any())).thenReturn(false);

    postPayment(validRequest())
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.status").value("Declined"));
  }

  @Test
  void whenLastFourStartsWithZeroThenZeroIsKept() throws Exception {
    when(bankClient.authorize(any())).thenReturn(true);
    Map<String, Object> request = validRequest();
    request.put("card_number", "22224053432480123");

    postPayment(request).andExpect(jsonPath("$.card_number_last_four").value("0123"));
  }

  @ParameterizedTest(name = "{0} = {1}")
  @MethodSource("invalidFields")
  void whenFieldInvalidThenRejectedAndBankNotCalled(String field, Object value) throws Exception {
    Map<String, Object> request = validRequest();
    request.put(field, value);

    postPayment(request)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"))
        .andExpect(jsonPath("$.errors[*].field", hasItem(field)));
    verify(bankClient, never()).authorize(any());
    verify(paymentsRepository, never()).add(any());
  }

  static Stream<Arguments> invalidFields() {
    return Stream.of(
        Arguments.of("card_number", null),
        Arguments.of("card_number", "1234567890123"), // 13 digits
        Arguments.of("card_number", "12345678901234567890"), // 20 digits
        Arguments.of("card_number", "2222abcd43248877"),
        Arguments.of("expiry_month", null),
        Arguments.of("expiry_month", 0),
        Arguments.of("expiry_month", 13),
        Arguments.of("expiry_year", null),
        Arguments.of("expiry_year", 0),
        Arguments.of("expiry_year", 10000),
        Arguments.of("currency", null),
        Arguments.of("currency", "JPY"),
        Arguments.of("currency", "gbp"),
        Arguments.of("amount", null),
        Arguments.of("amount", 0),
        Arguments.of("amount", -1),
        Arguments.of("cvv", null),
        Arguments.of("cvv", "12"),
        Arguments.of("cvv", "12345"),
        Arguments.of("cvv", "12a"));
  }

  @ParameterizedTest(name = "card_number length {0}")
  @ValueSource(ints = {14, 19})
  void whenCardNumberIs14Or19DigitsThenAccepted(int length) throws Exception {
    when(bankClient.authorize(any())).thenReturn(true);
    Map<String, Object> request = validRequest();
    request.put("card_number", "1".repeat(length));

    postPayment(request).andExpect(status().isCreated());
  }

  @Test
  void whenCardExpiredLastMonthThenRejectedAndBankNotCalled() throws Exception {
    Map<String, Object> request = validRequest();
    request.put("expiry_month", 10);
    request.put("expiry_year", 2026);

    postPayment(request)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"))
        .andExpect(jsonPath("$.errors[*].field", hasItem("expiry_month")))
        .andExpect(jsonPath("$.errors[*].field", hasItem("expiry_year")));
    verify(bankClient, never()).authorize(any());
  }

  @Test
  void whenCardExpiresThisMonthThenAccepted() throws Exception {
    when(bankClient.authorize(any())).thenReturn(true);
    Map<String, Object> request = validRequest();
    request.put("expiry_month", 11);
    request.put("expiry_year", 2026);

    postPayment(request).andExpect(status().isCreated());
  }

  @ParameterizedTest(name = "amount = {0}")
  @ValueSource(strings = {"10.5", "\"100\""})
  void whenAmountNotJsonIntegerThenRejected(String amountJson) throws Exception {
    String json = objectMapper.writeValueAsString(validRequest()).replace("1050", amountJson);

    postJson(json)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"))
        .andExpect(jsonPath("$.message").value("Malformed request body"));
    verify(bankClient, never()).authorize(any());
  }

  @Test
  void whenBodyIsBrokenJsonThenRejected() throws Exception {
    postJson("{\"card_number\":")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("Malformed request body"));
  }

  @Test
  void whenBankUnavailableThenBadGatewayAndNothingSaved() throws Exception {
    when(bankClient.authorize(any())).thenThrow(new BankUnavailableException("Bank unavailable"));

    postPayment(validRequest())
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.message").value("Bank unavailable"))
        .andExpect(jsonPath("$.status").doesNotExist());
    verify(paymentsRepository, never()).add(any());
  }

  @Test
  void whenBankRejectsOurRequestThenInternalErrorAndNothingSaved() throws Exception {
    when(bankClient.authorize(any()))
        .thenThrow(new BankIntegrationException("Bank rejected our request: 400", null));

    postPayment(validRequest())
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.message").value("Internal server error"));
    verify(paymentsRepository, never()).add(any());
  }

  @Test
  void whenPaymentIdUnknownThenNotFound() throws Exception {
    mvc.perform(get("/api/payments/0bb07405-6d44-4b50-a14f-7ae0beff13ad"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.message").value("Payment not found"));
  }

  @Test
  void whenPaymentIdNotUuidThenBadRequest() throws Exception {
    mvc.perform(get("/api/payments/abc"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("Invalid payment id"))
        .andExpect(jsonPath("$.status").doesNotExist());
  }

  @Test
  void whenCardDataSentThenItNeverAppearsInLogs(CapturedOutput output) throws Exception {
    when(bankClient.authorize(any())).thenReturn(true);
    postPayment(validRequest());

    Map<String, Object> invalidCard = validRequest();
    invalidCard.put("card_number", "2222abcd43248877");
    postPayment(invalidCard);

    String malformed = objectMapper.writeValueAsString(validRequest()).replace("1050", "10.5");
    postJson(malformed);

    when(bankClient.authorize(any())).thenThrow(new BankUnavailableException("Bank unavailable"));
    postPayment(validRequest());

    assertThat(output.getAll()).doesNotContain(AUTHORIZED_CARD).doesNotContain("2222abcd43248877");
  }

  @Test
  void whenAppIsUpThenLivenessAndReadinessAreUp() throws Exception {
    mvc.perform(get("/actuator/health/liveness"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("UP"));
    mvc.perform(get("/actuator/health/readiness"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("UP"));
  }

  @Test
  void whenPaymentProcessedThenCountedByStatus() throws Exception {
    when(bankClient.authorize(any())).thenReturn(true);
    double before = paymentsCount("Authorized");

    postPayment(validRequest());

    assertThat(paymentsCount("Authorized")).isEqualTo(before + 1);
  }

  private double paymentsCount(String status) throws Exception {
    MockHttpServletResponse response =
        mvc.perform(get("/actuator/metrics/payments").param("tag", "status:" + status))
            .andReturn()
            .getResponse();
    if (response.getStatus() == 404) {
      return 0;
    }
    return objectMapper
        .readTree(response.getContentAsString())
        .get("measurements")
        .get(0)
        .get("value")
        .asDouble();
  }

  private Map<String, Object> validRequest() {
    Map<String, Object> request = new LinkedHashMap<>();
    request.put("card_number", AUTHORIZED_CARD);
    request.put("expiry_month", 4);
    request.put("expiry_year", 2030);
    request.put("currency", "GBP");
    request.put("amount", 1050);
    request.put("cvv", "123");
    return request;
  }

  private ResultActions postPayment(Map<String, Object> request) throws Exception {
    return postJson(objectMapper.writeValueAsString(request));
  }

  private ResultActions postJson(String json) throws Exception {
    return mvc.perform(post("/api/payments").contentType(MediaType.APPLICATION_JSON).content(json));
  }
}
