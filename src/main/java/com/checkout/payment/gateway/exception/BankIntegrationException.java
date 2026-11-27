package com.checkout.payment.gateway.exception;

public class BankIntegrationException extends RuntimeException {
  public BankIntegrationException(String message, Exception e) {
    super(message, e);
  }
}
