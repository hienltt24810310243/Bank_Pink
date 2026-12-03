package com.epu.bank.services;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.*;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dịch vụ tạo, gửi và xác thực mã OTP qua Email (SMTP STARTTLS/SSL thuần Java JDK 8).
 * Hỗ trợ gửi Email thật qua Gmail SMTP (khi cấu hình trong smtp_config.properties)
 * và tự động fallback sang Hộp thư mô phỏng (OTP_Inbox_<STK>.txt + Log NOC) khi demo offline.
 */
public class EmailOtpService {
    public static final long OTP_TTL_MS = 120_000L; // Hiệu lực 120 giây
    private static final int MAX_VERIFY_ATTEMPTS = 3;
    private static final String SMTP_CONFIG_FILE = "smtp_config.properties";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final ConcurrentHashMap<String, OtpChallenge> CHALLENGES = new ConcurrentHashMap<>();

    public static class OtpChallenge {
        final String accountNumber;
        final String otpCode;
        final String recipientEmail;
        final String reason;
        final long expiresAt;
        int failedAttempts = 0;

        OtpChallenge(String accountNumber, String otpCode, String recipientEmail, String reason, long expiresAt) {
            this.accountNumber = accountNumber;
            this.otpCode = otpCode;
            this.recipientEmail = recipientEmail;
            this.reason = reason;
            this.expiresAt = expiresAt;
        }
    }

    public static class OtpDeliveryResult implements Serializable {
        private static final long serialVersionUID = 1L;
        public final boolean sentViaSmtp;
        public final String recipientEmail;
        public final String statusMessage;
        public final String inboxFilePath;

        public OtpDeliveryResult(boolean sentViaSmtp, String recipientEmail, String statusMessage, String inboxFilePath) {
            this.sentViaSmtp = sentViaSmtp;
            this.recipientEmail = recipientEmail;
            this.statusMessage = statusMessage;
            this.inboxFilePath = inboxFilePath;
        }
    }

    public static File resolveConfigFile(boolean forWrite) {
        File direct = new File(SMTP_CONFIG_FILE);
        if (direct.exists()) return direct;
        File subDir = new File("EPU_Bank_ATM_Java");
        File sub = new File(subDir, SMTP_CONFIG_FILE);
        if (sub.exists()) return sub;
        File parent = new File("..", SMTP_CONFIG_FILE);
        if (parent.exists()) return parent;
        if (forWrite && subDir.isDirectory()) return sub;
        return direct;
    }

    public static Properties loadSmtpConfig() {
        Properties props = new Properties();
        props.setProperty("smtp.host", "smtp.gmail.com");
        props.setProperty("smtp.port", "587");
        props.setProperty("smtp.starttls", "true");
        props.setProperty("smtp.username", "");
        props.setProperty("smtp.password", "");
        props.setProperty("smtp.from", "");

        File f = resolveConfigFile(false);
        if (f.exists()) {
            try (InputStreamReader reader = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8)) {
                props.load(reader);
            } catch (IOException ignored) {
            }
        }
        String envUser = System.getenv("EPU_SMTP_USER");
        String envPass = System.getenv("EPU_SMTP_PASS");
        String envHost = System.getenv("EPU_SMTP_HOST");
        String envPort = System.getenv("EPU_SMTP_PORT");
        if (props.getProperty("smtp.username", "").trim().isEmpty() && envUser != null && !envUser.trim().isEmpty()) {
            props.setProperty("smtp.username", envUser.trim());
            props.setProperty("smtp.from", envUser.trim());
        }
        if (props.getProperty("smtp.password", "").trim().isEmpty() && envPass != null && !envPass.trim().isEmpty()) {
            props.setProperty("smtp.password", envPass.replace(" ", "").trim());
        }
        if (envHost != null && !envHost.trim().isEmpty()) {
            props.setProperty("smtp.host", envHost.trim());
        }
        if (envPort != null && !envPort.trim().isEmpty()) {
            props.setProperty("smtp.port", envPort.trim());
        }
        return props;
    }

    public static void saveSmtpConfig(String host, String port, boolean startTls, String username, String appPassword) throws IOException {
        Properties props = new Properties();
        props.setProperty("smtp.host", host != null && !host.trim().isEmpty() ? host.trim() : "smtp.gmail.com");
        props.setProperty("smtp.port", port != null && !port.trim().isEmpty() ? port.trim() : "587");
        props.setProperty("smtp.starttls", String.valueOf(startTls));
        props.setProperty("smtp.username", username != null ? username.trim() : "");
        props.setProperty("smtp.password", appPassword != null ? appPassword.replace(" ", "").trim() : "");
        props.setProperty("smtp.from", username != null ? username.trim() : "");
        File target = resolveConfigFile(true);
        try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(target), StandardCharsets.UTF_8)) {
            props.store(writer, "EPU Bank ATM - Cau hinh Gmail SMTP gui ma OTP");
        }
    }

    public static void sendTestEmail(String toEmail) throws IOException {
        if (!isSmtpConfigured()) {
            throw new IOException("Chưa cấu hình Gmail người gửi và Mật khẩu ứng dụng (App Password)!");
        }
        if (toEmail == null || !toEmail.contains("@")) {
            throw new IOException("Địa chỉ Email nhận thử nghiệm không hợp lệ!");
        }
        Properties cfg = loadSmtpConfig();
        String nowStr = new SimpleDateFormat("dd/MM/yyyy HH:mm:ss").format(new Date());
        String subject = "[EPU Bank ATM] Kiểm tra kết nối gửi Email OTP thật";
        String body = "Xin chào,\n\n"
                + "Đây là email kiểm tra từ hệ thống EPU Bank ATM.\n"
                + "Cấu hình Gmail SMTP của bạn đã hoạt động thành công!\n"
                + "- Thời gian kiểm tra: " + nowStr + "\n"
                + "- Máy chủ SMTP: " + cfg.getProperty("smtp.host") + ":" + cfg.getProperty("smtp.port") + "\n\n"
                + "Trân trọng,\nNgân hàng Điện lực - EPU Bank";
        sendEmailViaSmtp(cfg, toEmail.trim(), subject, body);
        ATMNetworkManager.logCustomEvent("[EMAIL OTP TEST] Đã gửi thành công email kiểm tra tới " + toEmail.trim());
    }

    public static boolean isSmtpConfigured() {
        Properties props = loadSmtpConfig();
        String user = props.getProperty("smtp.username", "").trim();
        String pass = props.getProperty("smtp.password", "").trim();
        return !user.isEmpty() && !pass.isEmpty();
    }

    /**
     * Sinh mã OTP 6 số ngẫu nhiên, lưu challenge (120s) và gửi tới Email của chủ tài khoản
     */
    public static OtpDeliveryResult issueAndSendOtp(String accountNumber, String ownerName, String email,
                                                    String stationId, String reason) {
        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        String targetEmail = (email != null && !email.trim().isEmpty()) ? email.trim() : "unknown@epu.edu.vn";
        OtpChallenge challenge = new OtpChallenge(
                accountNumber,
                code,
                targetEmail,
                reason != null ? reason : "Xác thực giao dịch bảo mật",
                System.currentTimeMillis() + OTP_TTL_MS
        );
        CHALLENGES.put(accountNumber, challenge);

        String subject = "[EPU Bank ATM] Mã xác thực OTP giao dịch: " + code;
        String nowStr = new SimpleDateFormat("dd/MM/yyyy HH:mm:ss").format(new Date());
        String body = "Xin chào " + (ownerName != null ? ownerName : "Quý khách") + ",\n\n"
                + "Hệ thống EPU Bank phát hiện yêu cầu xác thực bảo mật 2 lớp (OTP):\n"
                + "- Số tài khoản: " + accountNumber + "\n"
                + "- Trạm ATM:     " + (stationId != null ? stationId : "ATM01") + "\n"
                + "- Lý do:        " + challenge.reason + "\n"
                + "- Thời gian:    " + nowStr + "\n\n"
                + ">>> MÃ XÁC THỰC OTP CỦA BẠN LÀ: " + code + " <<<\n"
                + "(Mã có hiệu lực trong 120 giây và tối đa 3 lần nhập sai. Tuyệt đối không chia sẻ cho người khác!)\n\n"
                + "Nếu KHÔNG PHẢI bạn đang giao dịch, vui lòng liên hệ tổng đài 1900 123 456 hoặc báo NOC khóa thẻ khẩn cấp!\n"
                + "Trân trọng,\nNgân hàng Điện lực - EPU Bank";

        // Luôn lưu bản sao vào hộp thư mô phỏng cục bộ để thuận tiện kiểm tra khi demo offline
        String inboxFile = writeSimulatedInbox(accountNumber, targetEmail, subject, body);

        Properties cfg = loadSmtpConfig();
        String smtpUser = cfg.getProperty("smtp.username", "").trim();
        String smtpPass = cfg.getProperty("smtp.password", "").trim();
        if (!smtpUser.isEmpty() && !smtpPass.isEmpty()) {
            try {
                sendEmailViaSmtp(cfg, targetEmail, subject, body);
                ATMNetworkManager.logCustomEvent("[EMAIL OTP] Đã gửi mã OTP thật qua SMTP tới " + targetEmail
                        + " cho STK [" + accountNumber + "] (" + challenge.reason + ").");
                return new OtpDeliveryResult(
                        true,
                        targetEmail,
                        "Đã gửi mã OTP 6 chữ số tới Email thật: " + targetEmail + " (hiệu lực 120 giây).",
                        inboxFile
                );
            } catch (Exception ex) {
                ATMNetworkManager.logCustomEvent("[EMAIL OTP LỖI SMTP] Không gửi được qua SMTP tới " + targetEmail
                        + " (" + ex.getMessage() + "). Đã chuyển sang Hộp thư mô phỏng: " + inboxFile);
                return new OtpDeliveryResult(
                        false,
                        targetEmail,
                        "Không kết nối được SMTP (" + ex.getMessage() + "). Đã lưu thư OTP vào tệp mô phỏng: " + inboxFile,
                        inboxFile
                );
            }
        }

        ATMNetworkManager.logCustomEvent("[EMAIL OTP - MÔ PHỎNG] Chưa cấu hình Gmail SMTP; đã ghi thư OTP cho "
                + targetEmail + " (STK [" + accountNumber + "]) vào " + inboxFile);
        return new OtpDeliveryResult(
                false,
                targetEmail,
                "Chưa cấu hình Gmail SMTP thật -> Đã gửi vào Hộp thư mô phỏng: " + inboxFile
                        + " (có thể cấu hình Gmail App Password trong NOC -> Bảo mật Thẻ / Email).",
                inboxFile
        );
    }

    /**
     * Xác thực mã OTP người dùng nhập vào (tối đa 3 lần, hết hạn 120s)
     */
    public static boolean verifyOtp(String accountNumber, String inputCode) {
        if (accountNumber == null || inputCode == null) return false;
        OtpChallenge ch = CHALLENGES.get(accountNumber);
        if (ch == null) {
            throw new IllegalStateException("Chưa có yêu cầu mã OTP hoặc mã OTP đã hết hạn. Vui lòng gửi lại mã mới!");
        }
        if (System.currentTimeMillis() > ch.expiresAt) {
            CHALLENGES.remove(accountNumber);
            throw new IllegalStateException("Mã OTP đã hết hạn (quá 120 giây). Vui lòng yêu cầu gửi lại mã mới!");
        }
        if (ch.otpCode.equals(inputCode.trim())) {
            CHALLENGES.remove(accountNumber);
            return true;
        }
        ch.failedAttempts++;
        if (ch.failedAttempts >= MAX_VERIFY_ATTEMPTS) {
            CHALLENGES.remove(accountNumber);
            ATMNetworkManager.logCustomEvent("[CẢNH BÁO OTP] STK [" + accountNumber
                    + "] nhập sai mã OTP 3 lần liên tiếp — đã hủy phiên OTP!");
            throw new IllegalStateException("Nhập sai mã OTP quá 3 lần! Phiên OTP đã bị hủy, vui lòng thao tác lại.");
        }
        int rem = MAX_VERIFY_ATTEMPTS - ch.failedAttempts;
        throw new IllegalStateException("Mã OTP không chính xác! Còn " + rem + " lần thử.");
    }

    public static void clearChallenge(String accountNumber) {
        if (accountNumber != null) CHALLENGES.remove(accountNumber);
    }

    /**
     * Trả về mã OTP hiện tại trong bộ nhớ (phục vụ kiểm thử tự động trong dự án)
     */
    public static String peekActiveOtpForTest(String accountNumber) {
        OtpChallenge ch = CHALLENGES.get(accountNumber);
        return ch != null ? ch.otpCode : null;
    }

    private static String writeSimulatedInbox(String accountNumber, String toEmail, String subject, String body) {
        String fileName = "OTP_Inbox_" + accountNumber + ".txt";
        File f = new File(fileName);
        try (BufferedWriter bw = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8))) {
            bw.write('\uFEFF');
            bw.write("To: " + toEmail + "\n");
            bw.write("Subject: " + subject + "\n");
            bw.write("------------------------------------------------------------\n");
            bw.write(body + "\n");
        } catch (IOException ignored) {
        }
        return f.getName();
    }

    /**
     * Bật TLSv1.2 (và TLSv1.3 nếu JDK hỗ trợ) để tương thích chắc chắn với smtp.gmail.com trên JDK 8
     */
    private static void enableModernTls(SSLSocket ssl) {
        String[] supported = ssl.getSupportedProtocols();
        List<String> enabled = new ArrayList<>();
        if (supported != null) {
            for (String p : supported) {
                if ("TLSv1.3".equals(p) || "TLSv1.2".equals(p)) {
                    enabled.add(p);
                }
            }
        }
        if (!enabled.isEmpty()) {
            ssl.setEnabledProtocols(enabled.toArray(new String[0]));
        }
    }

    /**
     * Gửi email trực tiếp qua giao thức SMTP (STARTTLS cổng 587 hoặc SSL cổng 465) không cần thư viện ngoài
     */
    public static void sendEmailViaSmtp(Properties cfg, String toEmail, String subject, String body) throws IOException {
        String host = cfg.getProperty("smtp.host", "smtp.gmail.com").trim();
        int port = Integer.parseInt(cfg.getProperty("smtp.port", "587").trim());
        boolean useStartTls = Boolean.parseBoolean(cfg.getProperty("smtp.starttls", "true").trim());
        boolean useImplicitSsl = port == 465 || Boolean.parseBoolean(cfg.getProperty("smtp.ssl", "false").trim());
        String username = cfg.getProperty("smtp.username", "").trim();
        String password = cfg.getProperty("smtp.password", "").trim();
        String fromEmail = cfg.getProperty("smtp.from", username).trim();
        if (fromEmail.isEmpty()) fromEmail = username;

        Socket rawSocket = null;
        try {
            if (useImplicitSsl) {
                SSLSocketFactory sf = (SSLSocketFactory) SSLSocketFactory.getDefault();
                SSLSocket ssl = (SSLSocket) sf.createSocket();
                ssl.connect(new InetSocketAddress(host, port), 8000);
                ssl.setSoTimeout(12000);
                enableModernTls(ssl);
                ssl.startHandshake();
                rawSocket = ssl;
            } else {
                rawSocket = new Socket();
                rawSocket.connect(new InetSocketAddress(host, port), 8000);
                rawSocket.setSoTimeout(12000);
            }

            BufferedReader reader = new BufferedReader(new InputStreamReader(rawSocket.getInputStream(), StandardCharsets.UTF_8));
            BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(rawSocket.getOutputStream(), StandardCharsets.UTF_8));

            expectSmtpCode(reader, 220);
            sendSmtpCmd(writer, "EHLO localhost");
            expectSmtpCode(reader, 250);

            if (useStartTls && !useImplicitSsl) {
                sendSmtpCmd(writer, "STARTTLS");
                expectSmtpCode(reader, 220);
                SSLSocketFactory sf = (SSLSocketFactory) SSLSocketFactory.getDefault();
                SSLSocket tls = (SSLSocket) sf.createSocket(rawSocket, host, port, true);
                tls.setSoTimeout(12000);
                enableModernTls(tls);
                tls.startHandshake();
                rawSocket = tls;
                reader = new BufferedReader(new InputStreamReader(tls.getInputStream(), StandardCharsets.UTF_8));
                writer = new BufferedWriter(new OutputStreamWriter(tls.getOutputStream(), StandardCharsets.UTF_8));
                sendSmtpCmd(writer, "EHLO localhost");
                expectSmtpCode(reader, 250);
            }

            sendSmtpCmd(writer, "AUTH LOGIN");
            expectSmtpCode(reader, 334);
            sendSmtpCmd(writer, Base64.getEncoder().encodeToString(username.getBytes(StandardCharsets.UTF_8)));
            expectSmtpCode(reader, 334);
            sendSmtpCmd(writer, Base64.getEncoder().encodeToString(password.getBytes(StandardCharsets.UTF_8)));
            expectSmtpCode(reader, 235);

            sendSmtpCmd(writer, "MAIL FROM:<" + fromEmail + ">");
            expectSmtpCode(reader, 250);
            sendSmtpCmd(writer, "RCPT TO:<" + toEmail + ">");
            expectSmtpCode(reader, 250);
            sendSmtpCmd(writer, "DATA");
            expectSmtpCode(reader, 354);

            String encodedSubj = "=?UTF-8?B?" + Base64.getEncoder().encodeToString(subject.getBytes(StandardCharsets.UTF_8)) + "?=";
            String msg = "From: EPU Bank ATM <" + fromEmail + ">\r\n"
                    + "To: <" + toEmail + ">\r\n"
                    + "Subject: " + encodedSubj + "\r\n"
                    + "MIME-Version: 1.0\r\n"
                    + "Content-Type: text/plain; charset=UTF-8\r\n"
                    + "Content-Transfer-Encoding: base64\r\n\r\n"
                    + Base64.getMimeEncoder(76, "\r\n".getBytes(StandardCharsets.US_ASCII))
                            .encodeToString(body.getBytes(StandardCharsets.UTF_8))
                    + "\r\n.";
            writer.write(msg + "\r\n");
            writer.flush();
            expectSmtpCode(reader, 250);

            try {
                sendSmtpCmd(writer, "QUIT");
                expectSmtpCode(reader, 221);
            } catch (IOException ignored) {
                // Thư đã được chấp nhận ở 250 OK sau DATA
            }
        } finally {
            if (rawSocket != null) {
                try { rawSocket.close(); } catch (IOException ignored) {}
            }
        }
    }

    private static void sendSmtpCmd(BufferedWriter writer, String cmd) throws IOException {
        writer.write(cmd + "\r\n");
        writer.flush();
    }

    private static void expectSmtpCode(BufferedReader reader, int expectedCode) throws IOException {
        String lastLine = null;
        StringBuilder fullResp = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            lastLine = line;
            if (fullResp.length() > 0) fullResp.append(" ");
            fullResp.append(line);
            if (line.length() < 4 || line.charAt(3) != '-') {
                break;
            }
        }
        if (lastLine == null || !lastLine.startsWith(String.valueOf(expectedCode))) {
            String raw = fullResp.length() > 0 ? fullResp.toString() : "EOF";
            if (lastLine != null && lastLine.startsWith("535")) {
                throw new IOException("535 Sai Gmail hoặc Mật khẩu ứng dụng! Hãy tạo App Password 16 ký tự tại myaccount.google.com/apppasswords (không dùng mật khẩu Gmail thường).");
            }
            if (lastLine != null && lastLine.startsWith("534")) {
                throw new IOException("534 Gmail yêu cầu Xác minh 2 bước + Mật khẩu ứng dụng (App Password) 16 ký tự.");
            }
            throw new IOException("SMTP trả về: " + raw + " (kỳ vọng " + expectedCode + ")");
        }
    }
}
