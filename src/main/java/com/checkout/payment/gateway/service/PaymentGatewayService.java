package com.checkout.payment.gateway.service;

import com.checkout.payment.gateway.client.BankClient;
import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.exception.PaymentNotFoundException;
import com.checkout.payment.gateway.exception.PaymentRejectedException;
import com.checkout.payment.gateway.model.PaymentRequest;
import com.checkout.payment.gateway.model.PaymentResponse;
import com.checkout.payment.gateway.repository.PaymentsRepository;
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

  public PaymentGatewayService(
      PaymentsRepository paymentsRepository, BankClient bankClient, Clock clock) {
    this.paymentsRepository = paymentsRepository;
    this.bankClient = bankClient;
    this.clock = clock;
  }

  public PaymentResponse getPaymentById(UUID id) {
    LOG.debug("Requesting access to to payment with ID {}", id);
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

    return paymentResponse;
  }
}
