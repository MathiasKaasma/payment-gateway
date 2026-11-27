package com.checkout.payment.gateway.model;

import com.checkout.payment.gateway.enums.PaymentStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorResponse(PaymentStatus status, String message, List<FieldViolation> errors) {

  public ErrorResponse(String message) {
    this(null, message, null);
  }

  public record FieldViolation(String field, String message) {}
}
