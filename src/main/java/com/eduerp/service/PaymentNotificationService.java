
package com.eduerp.service;

import com.eduerp.dto.EmailRequest;
import com.eduerp.entity.FeeInvoice;
import com.eduerp.entity.FeePayment;
import com.eduerp.entity.FeePaymentStatus;
import com.eduerp.entity.NotificationChannel;
import com.eduerp.entity.NotificationStatus;
import com.eduerp.entity.PaymentNotification;
import com.eduerp.repository.FeePaymentRepository;
import com.eduerp.repository.PaymentNotificationRepository;

import lombok.RequiredArgsConstructor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PaymentNotificationService {

    private static final Logger log =
            LoggerFactory.getLogger(PaymentNotificationService.class);

    private final PaymentNotificationRepository notificationRepository;
    private final FeePaymentRepository paymentRepository;
    private final EmailService emailService;
    private final SmsService smsService;

    @Value("${app.finance.notification-email:}")
    private String financeEmail;

    /**
     * Records pending notifications inside the payment transaction.
     * Sends notifications only after the transaction commits.
     */
    @Transactional
    public void notifyVerifiedPayment(FeePayment payment) {

        if (payment == null ||
                payment.getStatus() != FeePaymentStatus.CONFIRMED) {
            return;
        }

        FeeInvoice invoice = payment.getInvoice();

        BigDecimal paidToDate = calculatePaidToDate(invoice);

        BigDecimal balance = calculateBalance(invoice, paidToDate);

        String body = buildReceiptBody(payment, paidToDate, balance);

        List<Long> notificationIds = new ArrayList<>();

        // Student email notification
        String studentEmail =
                invoice.getStudent().getUser().getEmail();

        if (studentEmail != null && !studentEmail.isBlank()) {

            PaymentNotification notification =
                    recordPending(
                            payment,
                            NotificationChannel.EMAIL,
                            studentEmail
                    );

            if (notification != null) {
                notificationIds.add(notification.getId());
            }
        }

        // Finance email notification
        if (financeEmail != null
                && !financeEmail.isBlank()
                && !financeEmail.equalsIgnoreCase(studentEmail)) {

            PaymentNotification notification =
                    recordPending(
                            payment,
                            NotificationChannel.EMAIL,
                            financeEmail
                    );

            if (notification != null) {
                notificationIds.add(notification.getId());
            }
        }

        // Student SMS notification
        if (payment.getMobileNumber() != null
                && !payment.getMobileNumber().isBlank()) {

            PaymentNotification notification =
                    recordPending(
                            payment,
                            NotificationChannel.SMS,
                            payment.getMobileNumber()
                    );

            if (notification != null) {
                notificationIds.add(notification.getId());
            }
        }

        // Dispatch only after payment transaction commits
        if (TransactionSynchronizationManager.isActualTransactionActive()) {

            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {

                        @Override
                        public void afterCommit() {
                            dispatchAll(notificationIds, body, balance);
                        }
                    }
            );

        } else {

            dispatchAll(notificationIds, body, balance);
        }
    }

    /**
     * Calculates total confirmed payment amount for an invoice.
     */
    private BigDecimal calculatePaidToDate(FeeInvoice invoice) {

        return paymentRepository
                .findByInvoiceIdOrderByPaidAtDesc(invoice.getId())
                .stream()
                .filter(item ->
                        item.getStatus() == FeePaymentStatus.CONFIRMED
                )
                .map(FeePayment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Calculates remaining invoice balance.
     */
    private BigDecimal calculateBalance(
            FeeInvoice invoice,
            BigDecimal paidToDate
    ) {

        return invoice.getAmount()
                .add(invoice.getAdjustment())
                .subtract(paidToDate)
                .max(BigDecimal.ZERO);
    }

    /**
     * Builds the payment receipt details.
     */
    private String buildReceiptBody(
            FeePayment payment,
            BigDecimal paidToDate,
            BigDecimal balance
    ) {

        FeeInvoice invoice = payment.getInvoice();

        return "Student: "
                + invoice.getStudent().getUser().getFullName() + "\n"

                + "Student ID: "
                + invoice.getStudent().getStudentId() + "\n"

                + "Invoice ID: "
                + invoice.getId() + "\n"

                + "Fee category: "
                + invoice.getCategory() + "\n"

                + "Invoice total: INR "
                + invoice.getAmount().toPlainString() + "\n"

                + "Amount paid in this transaction: INR "
                + payment.getAmount().toPlainString() + "\n"

                + "Total paid to date: INR "
                + paidToDate.toPlainString() + "\n"

                + "Remaining balance: INR "
                + balance.toPlainString() + "\n"

                + "Payment status: "
                + payment.getStatus() + "\n"

                + "Payment date: "
                + payment.getConfirmedAt() + "\n"

                + "Razorpay payment reference: "
                + payment.getProviderPaymentId() + "\n"

                + "Razorpay order reference: "
                + payment.getProviderOrderId() + "\n"

                + "Receipt reference: "
                + payment.getProviderPaymentId();
    }

    /**
     * Records a pending notification.
     */
    private PaymentNotification recordPending(
            FeePayment payment,
            NotificationChannel channel,
            String recipient
    ) {

        return notificationRepository
                .findByPaymentIdAndChannelAndRecipient(
                        payment.getId(),
                        channel,
                        recipient
                )
                .orElseGet(() ->
                        notificationRepository.save(
                                PaymentNotification.builder()
                                        .payment(payment)
                                        .channel(channel)
                                        .recipient(recipient)
                                        .status(NotificationStatus.PENDING)
                                        .attempts(0)
                                        .build()
                        )
                );
    }

    /**
     * Dispatches all notifications.
     */
    public void dispatchAll(
            List<Long> notificationIds,
            String body,
            BigDecimal balance
    ) {

        for (Long id : notificationIds) {

            try {

                dispatchSingle(id, body, balance);

            } catch (Exception ex) {

                log.warn(
                        "Payment notification dispatch error for id={}: {}",
                        id,
                        ex.getMessage()
                );
            }
        }
    }

    /**
     * Sends email or SMS for a notification.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void dispatchSingle(
            Long notificationId,
            String body,
            BigDecimal balance
    ) {

        PaymentNotification notification =
                notificationRepository.findById(notificationId).orElse(null);

        if (notification == null
                || notification.getStatus() == NotificationStatus.SENT) {
            return;
        }

        notification.setAttempts(
                notification.getAttempts() + 1
        );

        try {

            if (notification.getChannel() == NotificationChannel.EMAIL) {

                emailService.sendPaymentReceipt(
                        new EmailRequest(
                                notification.getRecipient(),
                                null,
                                "Edu ERP | Payment Successful - Your Receipt",
                                body
                        )
                );

            } else if (
                    notification.getChannel() == NotificationChannel.SMS
            ) {

                FeePayment payment = notification.getPayment();

                smsService.sendPaymentConfirmation(
                        notification.getRecipient(),
                        payment.getProviderPaymentId(),
                        payment.getAmount(),
                        balance
                );
            }

            notification.setStatus(NotificationStatus.SENT);
            notification.setSentAt(LocalDateTime.now());
            notification.setLastError(null);

        } catch (Exception ex) {

            notification.setStatus(NotificationStatus.FAILED);
            notification.setLastError(safeError(ex.getMessage()));

            log.warn(
                    "Failed to send payment notification {}: {}",
                    notificationId,
                    ex.getMessage()
            );
        }

        notificationRepository.save(notification);
    }

    /**
     * Retries failed notifications.
     */
    @Transactional
    public void retry(Long notificationId) {

        PaymentNotification notification =
                notificationRepository.findById(notificationId)
                        .orElseThrow(() ->
                                new IllegalArgumentException(
                                        "Notification not found"
                                )
                        );

        if (notification.getStatus() == NotificationStatus.SENT) {
            return;
        }

        FeePayment payment = notification.getPayment();

        FeeInvoice invoice = payment.getInvoice();

        BigDecimal paid = calculatePaidToDate(invoice);

        BigDecimal balance = calculateBalance(invoice, paid);

        String body = buildReceiptBody(payment, paid, balance);

        if (notification.getChannel() == NotificationChannel.EMAIL) {

            sendEmail(notification, body);

        } else {

            sendSms(notification, balance);
        }
    }

    /**
     * Sends the HTML payment receipt during retry.
     */
    private void sendEmail(
            PaymentNotification notification,
            String body
    ) {

        try {

            notification.setAttempts(
                    notification.getAttempts() + 1
            );

            emailService.sendPaymentReceipt(
                    new EmailRequest(
                            notification.getRecipient(),
                            null,
                            "Edu ERP | Payment Successful - Your Receipt",
                            body
                    )
            );

            notification.setStatus(NotificationStatus.SENT);
            notification.setSentAt(LocalDateTime.now());
            notification.setLastError(null);

        } catch (Exception ex) {

            notification.setStatus(NotificationStatus.FAILED);
            notification.setLastError(safeError(ex.getMessage()));

            log.warn(
                    "Payment receipt retry failed: {}",
                    ex.getMessage()
            );
        }

        notificationRepository.save(notification);
    }

    /**
     * Sends SMS during retry.
     */
    private void sendSms(
            PaymentNotification notification,
            BigDecimal balance
    ) {

        try {

            notification.setAttempts(
                    notification.getAttempts() + 1
            );

            FeePayment payment = notification.getPayment();

            smsService.sendPaymentConfirmation(
                    notification.getRecipient(),
                    payment.getProviderPaymentId(),
                    payment.getAmount(),
                    balance
            );

            notification.setStatus(NotificationStatus.SENT);
            notification.setSentAt(LocalDateTime.now());
            notification.setLastError(null);

        } catch (Exception ex) {

            notification.setStatus(NotificationStatus.FAILED);
            notification.setLastError(safeError(ex.getMessage()));

            log.warn(
                    "Payment SMS retry failed: {}",
                    ex.getMessage()
            );
        }

        notificationRepository.save(notification);
    }

    /**
     * Keeps error messages within the database limit.
     */
    private String safeError(String message) {

        if (message == null || message.isBlank()) {
            return "Notification delivery failed";
        }

        return message.length() > 500
                ? message.substring(0, 500)
                : message;
    }
}
