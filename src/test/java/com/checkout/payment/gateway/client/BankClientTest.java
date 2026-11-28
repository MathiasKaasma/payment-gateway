package com.checkout.payment.gateway.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServiceUnavailable;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.checkout.payment.gateway.exception.BankIntegrationException;
import com.checkout.payment.gateway.exception.BankUnavailableException;
import com.checkout.payment.gateway.model.PaymentRequest;
import java.net.SocketTimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestTemplate;

/** Request we send to the bank and how its replies are mapped. */
class BankClientTest {

  private static final String BANK_URL = "http://bank/payments";

  private MockRestServiceServer bank;
  private BankClient bankClient;

  @BeforeEach
  void setUp() {
    RestTemplate restTemplate = new RestTemplate();
    bank = MockRestServiceServer.bindTo(restTemplate).build();
    bankClient = new BankClient(restTemplate, "http://bank");
  }

  @Test
  void whenAuthorizingThenSendsBankFormat() {
    bank.expect(requestTo(BANK_URL))
        .andExpect(method(HttpMethod.POST))
        .andExpect(jsonPath("$.card_number").value("2222405343248877"))
        .andExpect(jsonPath("$.expiry_date").value("04/2030"))
        .andExpect(jsonPath("$.currency").value("GBP"))
        .andExpect(jsonPath("$.amount").value(1050))
        .andExpect(jsonPath("$.cvv").value("012"))
        .andRespond(bankReply("{\"authorized\":true,\"authorization_code\":\"abc\"}"));

    bankClient.authorize(request());

    bank.verify();
  }

  @ParameterizedTest(name = "authorized = {0}")
  @ValueSource(booleans = {true, false})
  void whenBankAnswersThenItsAuthorizedFlagIsReturned(boolean authorized) {
    bank.expect(requestTo(BANK_URL)).andRespond(bankReply("{\"authorized\":" + authorized + "}"));

    assertThat(bankClient.authorize(request())).isEqualTo(authorized);
  }

  @Test
  void whenBankReturns503ThenBankUnavailable() {
    bank.expect(requestTo(BANK_URL)).andRespond(withServiceUnavailable());

    assertThatThrownBy(() -> bankClient.authorize(request()))
        .isInstanceOf(BankUnavailableException.class);
  }

  @Test
  void whenBankTimesOutThenBankUnavailable() {
    bank.expect(requestTo(BANK_URL))
        .andRespond(
            r -> {
              throw new SocketTimeoutException("Read timed out");
            });

    assertThatThrownBy(() -> bankClient.authorize(request()))
        .isInstanceOf(BankUnavailableException.class);
  }

  @Test
  void whenBankReturns400ThenIntegrationError() {
    bank.expect(requestTo(BANK_URL)).andRespond(withBadRequest());

    assertThatThrownBy(() -> bankClient.authorize(request()))
        .isInstanceOf(BankIntegrationException.class);
  }

  @Test
  void whenBankBodyEmptyThenBankUnavailable() {
    bank.expect(requestTo(BANK_URL)).andRespond(withSuccess());

    assertThatThrownBy(() -> bankClient.authorize(request()))
        .isInstanceOf(BankUnavailableException.class);
  }

  @Test
  void whenAuthorizedFieldMissingThenBankUnavailable() {
    bank.expect(requestTo(BANK_URL)).andRespond(bankReply("{}"));

    assertThatThrownBy(() -> bankClient.authorize(request()))
        .isInstanceOf(BankUnavailableException.class);
  }

  private static PaymentRequest request() {
    return new PaymentRequest("2222405343248877", 4, 2030, "GBP", 1050L, "012");
  }

  private static ResponseCreator bankReply(String json) {
    return withSuccess(json, MediaType.APPLICATION_JSON);
  }
}
