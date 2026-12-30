package in.javahome.notification;

import javax.mail.Message;
import javax.mail.PasswordAuthentication;
import javax.mail.Session;
import javax.mail.Transport;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;
import java.util.Properties;

/** Sends transactional order confirmations using the SMTP account configured on the server. */
public final class EmailNotificationService {
    private EmailNotificationService() { }

    public static void sendOrderReceipt(String recipient, String paymentId, int amountPaise) throws Exception {
        String host = required("SMTP_HOST");
        String username = required("SMTP_USERNAME");
        String password = required("SMTP_PASSWORD");
        String from = required("SMTP_FROM");
        String portValue = System.getenv("SMTP_PORT");
        final int port = portValue == null || portValue.trim().isEmpty() ? 587 : Integer.parseInt(portValue);
        if (port < 1 || port > 65535) throw new IllegalStateException("SMTP_PORT is invalid.");

        Properties properties = new Properties();
        properties.put("mail.smtp.host", host);
        properties.put("mail.smtp.port", String.valueOf(port));
        properties.put("mail.smtp.auth", "true");
        properties.put("mail.smtp.starttls.enable", "true");
        properties.put("mail.smtp.starttls.required", "true");
        properties.put("mail.smtp.connectiontimeout", "10000");
        properties.put("mail.smtp.timeout", "10000");
        properties.put("mail.smtp.writetimeout", "10000");

        Session session = Session.getInstance(properties, new javax.mail.Authenticator() {
            protected PasswordAuthentication getPasswordAuthentication() {
                return new PasswordAuthentication(username, password);
            }
        });
        MimeMessage message = new MimeMessage(session);
        message.setFrom(new InternetAddress(from));
        message.setRecipient(Message.RecipientType.TO, new InternetAddress(recipient));
        message.setSubject("Your NexusShop payment is confirmed", "UTF-8");
        String amount = String.format(java.util.Locale.US, "%.2f", amountPaise / 100.0);
        message.setText("Thank you for shopping with NexusShop.\n\n"
                + "Your payment has been verified.\n"
                + "Payment reference: " + paymentId + "\n"
                + "Amount paid: INR " + amount + "\n\n"
                + "Keep this email as your payment confirmation.\nNexusShop", "UTF-8");
        Transport.send(message);
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalStateException("Missing required mail setting: " + name);
        }
        return value.trim();
    }
}
