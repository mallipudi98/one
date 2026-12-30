package in.javahome.notification;

import org.json.JSONObject;
import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.concurrent.TimeUnit;

/** Session-bound SMS OTP endpoints: POST /api/otp/send and POST /api/otp/verify. */
@WebServlet(urlPatterns = {"/api/otp/send", "/api/otp/verify"})
public class OtpServlet extends HttpServlet {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long OTP_LIFETIME_MS = TimeUnit.MINUTES.toMillis(5);
    private static final long RESEND_WAIT_MS = TimeUnit.SECONDS.toMillis(60);
    private static final int MAX_ATTEMPTS = 5;

    protected void doPost(HttpServletRequest req, HttpServletResponse res) throws ServletException, IOException {
        res.setContentType("application/json");
        res.setCharacterEncoding("UTF-8");
        try {
            JSONObject body = readBody(req);
            if ("/api/otp/send".equals(req.getServletPath())) {
                sendOtp(req, res, body);
            } else if ("/api/otp/verify".equals(req.getServletPath())) {
                verifyOtp(req, res, body);
            } else {
                res.setStatus(404);
                res.getWriter().write(new JSONObject().put("error", "OTP endpoint not found.").toString());
            }
        } catch (IllegalArgumentException e) {
            res.setStatus(400);
            res.getWriter().write(new JSONObject().put("error", e.getMessage()).toString());
        } catch (Exception e) {
            getServletContext().log("OTP request failed", e);
            res.setStatus(502);
            res.getWriter().write(new JSONObject().put("error", "OTP service is temporarily unavailable. Please try again.").toString());
        }
    }

    private void sendOtp(HttpServletRequest req, HttpServletResponse res, JSONObject body) throws Exception {
        String phone = body.optString("phone", "").trim();
        if (!phone.matches("^\\+[1-9][0-9]{7,14}$")) {
            throw new IllegalArgumentException("Enter a phone number in international format, for example +919876543210.");
        }
        HttpSession session = req.getSession(true);
        Long lastSent = (Long) session.getAttribute("nexusOtpLastSent");
        if (lastSent != null && System.currentTimeMillis() - lastSent.longValue() < RESEND_WAIT_MS) {
            res.setStatus(429);
            res.getWriter().write(new JSONObject().put("error", "Please wait 60 seconds before requesting another code.").toString());
            return;
        }
        Integer sentCount = (Integer) session.getAttribute("nexusOtpSentCount");
        Long countWindow = (Long) session.getAttribute("nexusOtpCountWindow");
        long now = System.currentTimeMillis();
        if (countWindow == null || now - countWindow.longValue() > TimeUnit.HOURS.toMillis(1)) {
            sentCount = Integer.valueOf(0);
            session.setAttribute("nexusOtpCountWindow", Long.valueOf(now));
        }
        if (sentCount != null && sentCount.intValue() >= 5) {
            res.setStatus(429);
            res.getWriter().write(new JSONObject().put("error", "OTP request limit reached. Try again in an hour.").toString());
            return;
        }

        String code = String.format(java.util.Locale.ROOT, "%06d", RANDOM.nextInt(1000000));
        sendSms(phone, "Your NexusShop verification code is " + code + ". It expires in 5 minutes. Do not share this code.");
        session.setAttribute("nexusOtpPhone", phone);
        session.setAttribute("nexusOtpHash", hash(code));
        session.setAttribute("nexusOtpExpires", Long.valueOf(now + OTP_LIFETIME_MS));
        session.setAttribute("nexusOtpAttempts", Integer.valueOf(0));
        session.setAttribute("nexusOtpLastSent", Long.valueOf(now));
        session.setAttribute("nexusOtpSentCount", Integer.valueOf((sentCount == null ? 0 : sentCount.intValue()) + 1));
        res.getWriter().write(new JSONObject().put("sent", true).put("message", "A verification code has been sent.").toString());
    }

    private void verifyOtp(HttpServletRequest req, HttpServletResponse res, JSONObject body) throws Exception {
        String phone = body.optString("phone", "").trim();
        String code = body.optString("code", "").trim();
        if (!code.matches("^[0-9]{6}$")) throw new IllegalArgumentException("Enter the six-digit verification code.");
        HttpSession session = req.getSession(false);
        if (session == null || !phone.equals(session.getAttribute("nexusOtpPhone"))) {
            throw new IllegalArgumentException("Request a new verification code for this phone number.");
        }
        Long expires = (Long) session.getAttribute("nexusOtpExpires");
        Integer attempts = (Integer) session.getAttribute("nexusOtpAttempts");
        if (expires == null || System.currentTimeMillis() > expires.longValue()) {
            clearOtp(session);
            throw new IllegalArgumentException("This code has expired. Request a new one.");
        }
        int used = attempts == null ? 0 : attempts.intValue();
        if (used >= MAX_ATTEMPTS) {
            clearOtp(session);
            throw new IllegalArgumentException("Too many incorrect attempts. Request a new code.");
        }
        session.setAttribute("nexusOtpAttempts", Integer.valueOf(used + 1));
        String expected = (String) session.getAttribute("nexusOtpHash");
        if (expected == null || !MessageDigest.isEqual(expected.getBytes("UTF-8"), hash(code).getBytes("UTF-8"))) {
            throw new IllegalArgumentException("The verification code is incorrect.");
        }
        session.setAttribute("nexusVerifiedPhone", phone);
        clearOtp(session);
        res.getWriter().write(new JSONObject().put("verified", true).put("phone", phone).toString());
    }

    private static void sendSms(String to, String text) throws Exception {
        String sid = required("TWILIO_ACCOUNT_SID");
        String token = required("TWILIO_AUTH_TOKEN");
        String from = required("TWILIO_PHONE_NUMBER");
        String endpoint = "https://api.twilio.com/2010-04-01/Accounts/" + sid + "/Messages.json";
        String data = "To=" + URLEncoder.encode(to, "UTF-8")
                + "&From=" + URLEncoder.encode(from, "UTF-8")
                + "&Body=" + URLEncoder.encode(text, "UTF-8");
        HttpURLConnection connection = (HttpURLConnection) new URL(endpoint).openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(15000);
        connection.setDoOutput(true);
        String auth = Base64.getEncoder().encodeToString((sid + ":" + token).getBytes("UTF-8"));
        connection.setRequestProperty("Authorization", "Basic " + auth);
        connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
        byte[] bytes = data.getBytes("UTF-8");
        connection.setFixedLengthStreamingMode(bytes.length);
        OutputStream output = connection.getOutputStream();
        try { output.write(bytes); } finally { output.close(); }
        int status = connection.getResponseCode();
        InputStream stream = status >= 200 && status < 300 ? connection.getInputStream() : connection.getErrorStream();
        if (stream != null) {
            try { while (stream.read() != -1) { /* drain response */ } } finally { stream.close(); }
        }
        connection.disconnect();
        if (status < 200 || status >= 300) throw new IOException("SMS provider rejected the request (HTTP " + status + ").");
    }

    private static JSONObject readBody(HttpServletRequest req) throws IOException {
        StringBuilder raw = new StringBuilder();
        BufferedReader reader = req.getReader();
        String line;
        while ((line = reader.readLine()) != null && raw.length() < 4000) raw.append(line);
        if (raw.length() >= 4000) throw new IllegalArgumentException("Request is too large.");
        return new JSONObject(raw.toString());
    }

    private static String hash(String value) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes("UTF-8"));
        StringBuilder result = new StringBuilder();
        for (byte b : digest) result.append(String.format("%02x", b & 0xff));
        return result.toString();
    }

    private static void clearOtp(HttpSession session) {
        session.removeAttribute("nexusOtpPhone");
        session.removeAttribute("nexusOtpHash");
        session.removeAttribute("nexusOtpExpires");
        session.removeAttribute("nexusOtpAttempts");
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.trim().isEmpty()) throw new IllegalStateException("Missing SMS provider configuration: " + name);
        return value.trim();
    }
}
