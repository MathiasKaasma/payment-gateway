package com.checkout.payment.gateway.client;

import com.checkout.payment.gateway.exception.BankIntegrationException;
import com.checkout.payment.gateway.exception.BankUnavailableException;
import com.checkout.payment.gateway.model.PaymentRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

@Component
public class BankClient {

  private final RestTemplate restTemplate;
  private final String baseUrl;

  public BankClient(RestTemplate restTemplate, @Value("${bank.base-url}") String baseUrl) {
    this.restTemplate = restTemplate;
    this.baseUrl = baseUrl;
  }

  public boolean authorize(PaymentRequest request) {
    String expiryDate = String.format("%02d/%d", request.expiryMonth(), request.expiryYear());

    BankPaymentRequest bankRequest =
        new BankPaymentRequest(
            request.cardNumber(), expiryDate, request.currency(), request.amount(), request.cvv());

    BankPaymentResponse res;
    try {
      res =
          restTemplate.postForObject(baseUrl + "/payments", bankRequest, BankPaymentResponse.class);
    } catch (HttpClientErrorException e) {
      throw new BankIntegrationException("Bank rejected our request: " + e.getStatusCode(), e);
    } catch (RestClientException e) {
      throw new BankUnavailableException("Bank unavailable", e);
    }

    if (res == null || res.authorized() == null) {
      throw new BankUnavailableException("Bank unavailable");
    }

    return res.authorized();
  }
}
