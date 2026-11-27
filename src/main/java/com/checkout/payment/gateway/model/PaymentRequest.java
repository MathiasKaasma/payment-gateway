package com.checkout.payment.gateway.model;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record PaymentRequest(
    @NotNull @Pattern(regexp = "\\d{14,19}", message = "must be 14-19 digits") String cardNumber,
    @NotNull @Min(1) @Max(12) Integer expiryMonth,
    @NotNull @Min(1) @Max(9999) Integer expiryYear,
    @NotNull @Pattern(regexp = "GBP|USD|EUR", message = "must be GBP, USD or EUR") String currency,
    @NotNull @Positive Long amount,
    @NotNull @Pattern(regexp = "\\d{3,4}", message = "must be 3-4 digits") String cvv) {

  // Mask card data, record would otherwise print PII
  @Override
  public String toString() {
    return "PaymentRequest[cardNumber=****, expiryMonth="
        + expiryMonth
        + ", expiryYear="
        + expiryYear
        + ", currency="
        + currency
        + ", amount="
        + amount
        + ", cvv=***]";
  }
}
