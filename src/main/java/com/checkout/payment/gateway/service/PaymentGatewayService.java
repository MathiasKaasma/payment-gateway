package com.checkout.payment.gateway.service;

import com.checkout.payment.gateway.client.BankClient;
import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.exception.PaymentNotFoundException;
import com.checkout.payment.gateway.exception.PaymentRejectedException;
import com.checkout.payment.gateway.model.PaymentRequest;
import com.checkout.payment.gateway.model.PaymentResponse;
import com.checkout.payment.gateway.repository.PaymentsRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.YearMonth;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class PaymentGatewayService {

  private static final Logger LOG = LoggerFactory.getLogger(PaymentGatewayService.class);

  private final PaymentsRepository paymentsRepository;
  private final BankClient bankClient;
  private final Clock clock;
  private final MeterRegistry meterRegistry;

  public PaymentGatewayService(
      PaymentsRepository paymentsRepository,
      BankClient bankClient,
      Clock clock,
      MeterRegistry meterRegistry) {
    this.paymentsRepository = paymentsRepository;
    this.bankClient = bankClient;
    this.clock = clock;
    this.meterRegistry = meterRegistry;
  }

  public PaymentResponse getPaymentById(UUID id) {
    LOG.debug("Fetching payment {}", id);
    return paymentsRepository
        .get(id)
        .orElseThrow(() -> new PaymentNotFoundException("Payment not found"));
  }

  public PaymentResponse processPayment(PaymentRequest request) {
    YearMonth expiry = YearMonth.of(request.expiryYear(), request.expiryMonth());
    if (expiry.isBefore(YearMonth.now(clock))) {
      throw new PaymentRejectedException("Card expired");
    }

    UUID id = UUID.randomUUID();

    LOG.info(
        "Payment sent to bank: id={} amount={} currency={}",
        id,
        request.amount(),
        request.currency());
    boolean authorized = bankClient.authorize(request);

    PaymentStatus status = authorized ? PaymentStatus.AUTHORIZED : PaymentStatus.DECLINED;
    String cardNumberLastFour = request.cardNumber().substring(request.cardNumber().length() - 4);

    PaymentResponse paymentResponse =
        new PaymentResponse(
            id,
            status,
            cardNumberLastFour,
            request.expiryMonth(),
            request.expiryYear(),
            request.currency(),
            request.amount());

    paymentsRepository.add(paymentResponse);
    meterRegistry.counter("payments", "status", status.getName()).increment();
    LOG.info(
        "Payment processed: id={} status={} amount={} currency={}",
        id,
        status.getName(),
        request.amount(),
        request.currency());

    return paymentResponse;
  }
}
