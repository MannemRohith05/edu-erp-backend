
package com.eduerp.service;

import com.eduerp.dto.EmailRequest;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailParseException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class EmailService {

    private final JavaMailSender mailSender;

    @Value("${app.mail.from:${spring.mail.username}}")
    private String fromAddress;

    // =====================================================
    // 1. EXISTING PLAIN TEXT EMAIL
    // =====================================================

    public void sendEmail(EmailRequest request) {

        SimpleMailMessage message = new SimpleMailMessage();

        message.setFrom(fromAddress);
        message.setTo(request.getTo());
        message.setSubject(request.getSubject());
        message.setText(request.getBody());

        if (StringUtils.hasText(request.getCc())) {
            message.setCc(request.getCc());
        }

        mailSender.send(message);
    }

    // =====================================================
    // 2. HTML OTP EMAIL
    // =====================================================

    public void sendOtpEmail(
            String recipient,
            String userName,
            String otp,
            int expirySeconds,
            String subject) {

        String html = buildOtpHtml(
                userName,
                otp,
                expirySeconds
        );

        sendHtmlEmail(
                recipient,
                null,
                subject,
                html
        );
    }

    // =====================================================
    // 3. HTML PAYMENT RECEIPT EMAIL
    // =====================================================

    public void sendPaymentReceipt(EmailRequest request) {

        String html = buildPaymentHtml(request.getBody());

        sendHtmlEmail(
                request.getTo(),
                request.getCc(),
                request.getSubject(),
                html
        );
    }

    // =====================================================
    // 4. COMMON HTML EMAIL SENDER
    // =====================================================

    private void sendHtmlEmail(
            String recipient,
            String cc,
            String subject,
            String html) {

        try {

            MimeMessage message = mailSender.createMimeMessage();

            MimeMessageHelper helper =
                    new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(fromAddress);
            helper.setTo(recipient);
            helper.setSubject(subject);

            if (StringUtils.hasText(cc)) {
                helper.setCc(cc);
            }

            helper.setText(html, true);

            mailSender.send(message);

        } catch (MessagingException ex) {

            throw new MailParseException(
                    "Unable to prepare HTML email",
                    ex
            );
        }
    }

    // =====================================================
    // 5. OTP EMAIL TEMPLATE
    // =====================================================

    private String buildOtpHtml(
            String userName,
            String otp,
            int expirySeconds) {

        String safeName = escape(userName);
        String safeOtp = escape(otp);
        String expiryText = formatExpiry(expirySeconds);

        return """
                <!DOCTYPE html>
                <html>
                <head>
                    <meta charset="UTF-8">
                    <meta name="viewport"
                          content="width=device-width, initial-scale=1.0">
                    <title>EduERP Verification</title>
                </head>

                <body style="
                    margin:0;
                    padding:25px 10px;
                    background-color:#0f0f1a;
                    font-family:Arial,Helvetica,sans-serif;
                ">

                    <table width="100%%" cellpadding="0"
                           cellspacing="0" role="presentation">
                        <tr>
                            <td align="center">

                                <table width="100%%" cellpadding="0"
                                       cellspacing="0" role="presentation"
                                       style="
                                           max-width:560px;
                                           background-color:#1f1f2b;
                                           border:1px solid #343445;
                                           border-radius:16px;
                                           overflow:hidden;
                                       ">

                                    <tr>
                                        <td align="center"
                                            style="
                                                padding:32px 20px;
                                                background-color:#25253a;
                                            ">

                                            <div style="
                                                display:inline-block;
                                                padding:11px 24px;
                                                background-color:#667eea;
                                                border-radius:10px;
                                                color:#ffffff;
                                                font-size:21px;
                                                font-weight:bold;
                                                letter-spacing:1px;
                                            ">
                                                EDU ERP
                                            </div>

                                            <h1 style="
                                                color:#ffffff;
                                                font-size:25px;
                                                margin:24px 0 10px;
                                            ">
                                                Verify Your Account
                                            </h1>

                                            <p style="
                                                color:#b8b8ca;
                                                font-size:14px;
                                                margin:0;
                                            ">
                                                Secure access to your EduERP account
                                            </p>

                                        </td>
                                    </tr>

                                    <tr>
                                        <td style="padding:30px 25px;">

                                            <h2 style="
                                                color:#ffffff;
                                                font-size:21px;
                                                margin:0 0 14px;
                                            ">
                                                Welcome, %s!
                                            </h2>

                                            <p style="
                                                color:#c5c5d3;
                                                font-size:14px;
                                                line-height:24px;
                                            ">
                                                We received a request to verify
                                                your EduERP account. Use the
                                                verification code below to continue.
                                            </p>

                                            <div style="
                                                margin:28px 0;
                                                padding:24px 12px;
                                                text-align:center;
                                                background-color:#151522;
                                                border:1px solid #454567;
                                                border-radius:12px;
                                            ">

                                                <p style="
                                                    color:#a1a1b5;
                                                    font-size:12px;
                                                    margin:0 0 12px;
                                                    letter-spacing:1px;
                                                ">
                                                    YOUR VERIFICATION CODE
                                                </p>

                                                <div style="
                                                    color:#8B9BFF;
                                                    font-size:34px;
                                                    font-weight:bold;
                                                    letter-spacing:9px;
                                                ">
                                                    %s
                                                </div>

                                            </div>

                                            <div style="
                                                padding:16px;
                                                background-color:#25253a;
                                                border-radius:10px;
                                            ">

                                                <p style="
                                                    color:#8B9BFF;
                                                    font-size:14px;
                                                    font-weight:bold;
                                                    margin:0 0 7px;
                                                ">
                                                    Code expiry
                                                </p>

                                                <p style="
                                                    color:#c5c5d3;
                                                    font-size:13px;
                                                    line-height:21px;
                                                    margin:0;
                                                ">
                                                    This verification code expires
                                                    in %s. Please use it before
                                                    it expires.
                                                </p>

                                            </div>

                                            <p style="
                                                color:#c5c5d3;
                                                font-size:13px;
                                                line-height:22px;
                                                margin-top:24px;
                                            ">
                                                If you did not request this code,
                                                please ignore this email.
                                                Never share your OTP with anyone,
                                                including EduERP staff.
                                            </p>

                                            <p style="
                                                color:#ffffff;
                                                font-size:13px;
                                                line-height:22px;
                                                margin-top:25px;
                                            ">
                                                Best regards,<br>
                                                <strong style="color:#8B9BFF;">
                                                    EduERP Team
                                                </strong>
                                            </p>

                                        </td>
                                    </tr>

                                    <tr>
                                        <td align="center"
                                            style="
                                                padding:20px 15px;
                                                background-color:#181824;
                                                border-top:1px solid #343445;
                                            ">

                                            <p style="
                                                color:#88889e;
                                                font-size:11px;
                                                margin:0;
                                            ">
                                                © 2026 EduERP. All rights reserved.
                                            </p>

                                            <p style="
                                                color:#66667c;
                                                font-size:11px;
                                                margin:8px 0 0;
                                            ">
                                                Automated security notification.
                                            </p>

                                        </td>
                                    </tr>

                                </table>

                            </td>
                        </tr>
                    </table>

                </body>
                </html>
                """.formatted(
                safeName,
                safeOtp,
                escape(expiryText)
        );
    }

    // =====================================================
    // 6. PAYMENT RECEIPT EMAIL TEMPLATE
    // =====================================================

    private String buildPaymentHtml(String body) {

        String studentName = "Student";
        String amount = "Payment received";

        StringBuilder rows = new StringBuilder();

        if (body != null && !body.isBlank()) {

            String[] lines = body.split("\\R");

            for (String line : lines) {

                String[] parts = line.split(":", 2);

                if (parts.length != 2) {
                    continue;
                }

                String label = parts[0].trim();
                String value = parts[1].trim();

                if (label.equalsIgnoreCase("Student")) {
                    studentName = value;
                }

                if (label.equalsIgnoreCase(
                        "Amount paid in this transaction")) {
                    amount = value;
                }

                rows.append("""
                        <tr>
                            <td style="
                                padding:12px 8px;
                                color:#a1a1b5;
                                border-bottom:1px solid #343445;
                                font-size:13px;
                            ">%s</td>

                            <td align="right" style="
                                padding:12px 8px;
                                color:#ffffff;
                                border-bottom:1px solid #343445;
                                font-size:13px;
                                font-weight:600;
                                word-break:break-word;
                            ">%s</td>
                        </tr>
                        """.formatted(
                        escape(label),
                        escape(value)
                ));
            }
        }

        return """
                <!DOCTYPE html>
                <html>
                <head>
                    <meta charset="UTF-8">
                    <meta name="viewport"
                          content="width=device-width, initial-scale=1.0">
                    <title>EduERP Payment Receipt</title>
                </head>

                <body style="
                    margin:0;
                    padding:25px 10px;
                    background-color:#0f0f1a;
                    font-family:Arial,Helvetica,sans-serif;
                ">

                    <table width="100%%" cellpadding="0"
                           cellspacing="0" role="presentation">
                        <tr>
                            <td align="center">

                                <table width="100%%" cellpadding="0"
                                       cellspacing="0" role="presentation"
                                       style="
                                           max-width:560px;
                                           background-color:#1f1f2b;
                                           border:1px solid #343445;
                                           border-radius:16px;
                                           overflow:hidden;
                                       ">

                                    <tr>
                                        <td align="center"
                                            style="
                                                padding:32px 20px;
                                                background-color:#25253a;
                                            ">

                                            <div style="
                                                display:inline-block;
                                                padding:11px 24px;
                                                background-color:#667eea;
                                                border-radius:10px;
                                                color:#ffffff;
                                                font-size:21px;
                                                font-weight:bold;
                                            ">
                                                EDU ERP
                                            </div>

                                            <h1 style="
                                                color:#ffffff;
                                                font-size:25px;
                                                margin:24px 0 10px;
                                            ">
                                                Payment Successful!
                                            </h1>

                                            <p style="
                                                color:#b8b8ca;
                                                font-size:14px;
                                                margin:0;
                                            ">
                                                Your payment has been confirmed.
                                            </p>

                                            <div style="
                                                margin-top:25px;
                                                color:#8B9BFF;
                                                font-size:27px;
                                                font-weight:bold;
                                            ">
                                                %s
                                            </div>

                                            <p style="
                                                color:#b8b8ca;
                                                font-size:12px;
                                                margin:7px 0 0;
                                            ">
                                                Amount received
                                            </p>

                                        </td>
                                    </tr>

                                    <tr>
                                        <td style="padding:28px 24px;">

                                            <h2 style="
                                                color:#ffffff;
                                                font-size:21px;
                                                margin:0 0 14px;
                                            ">
                                                Thank you, %s!
                                            </h2>

                                            <p style="
                                                color:#c5c5d3;
                                                font-size:14px;
                                                line-height:24px;
                                            ">
                                                Your transaction has been
                                                successfully recorded in EduERP.
                                                Please keep this email as your
                                                payment confirmation.
                                            </p>

                                            <div style="
                                                margin-top:25px;
                                                padding:17px;
                                                background-color:#151522;
                                                border:1px solid #454567;
                                                border-radius:12px;
                                            ">

                                                <h3 style="
                                                    color:#8B9BFF;
                                                    font-size:17px;
                                                    margin:0 0 15px;
                                                ">
                                                    Payment Receipt
                                                </h3>

                                                <table width="100%%"
                                                       cellpadding="0"
                                                       cellspacing="0">
                                                    %s
                                                </table>

                                            </div>

                                            <div style="
                                                margin-top:22px;
                                                padding:16px;
                                                background-color:#25253a;
                                                border-radius:10px;
                                            ">

                                                <p style="
                                                    margin:0;
                                                    color:#8B9BFF;
                                                    font-size:14px;
                                                    font-weight:bold;
                                                ">
                                                    Payment Verified
                                                </p>

                                                <p style="
                                                    margin:8px 0 0;
                                                    color:#b8b8ca;
                                                    font-size:12px;
                                                    line-height:20px;
                                                ">
                                                    Your payment details have
                                                    been recorded successfully.
                                                </p>

                                            </div>

                                            <p style="
                                                color:#ffffff;
                                                font-size:13px;
                                                line-height:22px;
                                                margin-top:25px;
                                            ">
                                                Best regards,<br>
                                                <strong style="color:#8B9BFF;">
                                                    EduERP Team
                                                </strong>
                                            </p>

                                        </td>
                                    </tr>

                                    <tr>
                                        <td align="center"
                                            style="
                                                padding:22px 15px;
                                                background-color:#181824;
                                                border-top:1px solid #343445;
                                            ">

                                            <p style="
                                                color:#88889e;
                                                font-size:11px;
                                                margin:0;
                                            ">
                                                © 2026 EduERP. All rights reserved.
                                            </p>

                                            <p style="
                                                color:#66667c;
                                                font-size:11px;
                                                margin:8px 0 0;
                                            ">
                                                Automated payment receipt.
                                                Please do not reply.
                                            </p>

                                        </td>
                                    </tr>

                                </table>

                            </td>
                        </tr>
                    </table>

                </body>
                </html>
                """.formatted(
                escape(amount),
                escape(studentName),
                rows.toString()
        );
    }

    // =====================================================
    // 7. OTP EXPIRY FORMATTER
    // =====================================================

    private String formatExpiry(int seconds) {

        if (seconds < 60) {
            return seconds +
                    (seconds == 1 ? " second" : " seconds");
        }

        int minutes = seconds / 60;
        int remainingSeconds = seconds % 60;

        if (remainingSeconds == 0) {
            return minutes +
                    (minutes == 1 ? " minute" : " minutes");
        }

        return minutes + " minutes and " +
                remainingSeconds + " seconds";
    }

    // =====================================================
    // 8. HTML ESCAPE
    // =====================================================

    private String escape(String value) {

        if (value == null) {
            return "";
        }

        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}