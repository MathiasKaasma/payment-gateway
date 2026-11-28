package com.checkout.payment.gateway.exception;

import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.model.ErrorResponse;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import java.util.Comparator;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@ControllerAdvice
public class CommonExceptionHandler {

  private static final Logger LOG = LoggerFactory.getLogger(CommonExceptionHandler.class);
  private static final PropertyNamingStrategies.SnakeCaseStrategy SNAKE_CASE =
      new PropertyNamingStrategies.SnakeCaseStrategy();

  @ExceptionHandler(PaymentNotFoundException.class)
  public ResponseEntity<ErrorResponse> handleException(PaymentNotFoundException ex) {
    LOG.info("Payment lookup failed: reason=not_found");
    return new ResponseEntity<>(new ErrorResponse(ex.getMessage()), HttpStatus.NOT_FOUND);
  }

  @ExceptionHandler(PaymentRejectedException.class)
  public ResponseEntity<ErrorResponse> handleException(PaymentRejectedException ex) {
    LOG.info("Payment rejected: reason=card_expired");
    return new ResponseEntity<>(
        new ErrorResponse(
            PaymentStatus.REJECTED,
            ex.getMessage(),
            List.of(
                new ErrorResponse.FieldViolation("expiry_month", ex.getMessage()),
                new ErrorResponse.FieldViolation("expiry_year", ex.getMessage()))),
        HttpStatus.BAD_REQUEST);
  }

  @ExceptionHandler(BankUnavailableException.class)
  public ResponseEntity<ErrorResponse> handleException(BankUnavailableException ex) {
    LOG.error("Bank call failed: status=502 cause={}", ex.getMessage());
    return new ResponseEntity<>(new ErrorResponse("Bank unavailable"), HttpStatus.BAD_GATEWAY);
  }

  @ExceptionHandler(BankIntegrationException.class)
  public ResponseEntity<ErrorResponse> handleException(BankIntegrationException ex) {
    LOG.error("Bank call failed: status=500 cause={}", ex.getMessage());
    return new ResponseEntity<>(
        new ErrorResponse("Internal server error"), HttpStatus.INTERNAL_SERVER_ERROR);
  }

  // @Valid failed in controller
  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ErrorResponse> handleException(MethodArgumentNotValidException ex) {
    List<ErrorResponse.FieldViolation> errors =
        ex.getBindingResult().getFieldErrors().stream()
            .map(
                e ->
                    new ErrorResponse.FieldViolation(
                        SNAKE_CASE.translate(e.getField()), e.getDefaultMessage()))
            .sorted(Comparator.comparing(ErrorResponse.FieldViolation::field))
            .toList();
    LOG.info(
        "Payment rejected: reason=invalid_fields fields={}",
        errors.stream().map(ErrorResponse.FieldViolation::field).toList());
    return new ResponseEntity<>(
        new ErrorResponse(PaymentStatus.REJECTED, "Invalid payment request", errors),
        HttpStatus.BAD_REQUEST);
  }

  // @RequestBody failed in controller, e.g. broken JSON or wrong types (10.5, "100")
  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<ErrorResponse> handleException(HttpMessageNotReadableException ex) {
    LOG.info("Payment rejected: reason=malformed_body");
    return new ResponseEntity<>(
        new ErrorResponse(PaymentStatus.REJECTED, "Malformed request body", null),
        HttpStatus.BAD_REQUEST);
  }

  // @PathVariable failed in controller, id is not a UUID
  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  public ResponseEntity<ErrorResponse> handleException(MethodArgumentTypeMismatchException ex) {
    LOG.info("Payment lookup failed: reason=invalid_id");
    return new ResponseEntity<>(new ErrorResponse("Invalid payment id"), HttpStatus.BAD_REQUEST);
  }
}
