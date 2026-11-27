package com.checkout.payment.gateway.exception;

public class BankUnavailableException extends RuntimeException {
  public BankUnavailableException(String message) {
    super(message);
  }

  public BankUnavailableException(String message, Exception e) {
    super(message, e);
  }
}
