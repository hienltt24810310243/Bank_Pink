package com.epu.bank.net;

import com.epu.bank.exceptions.AccountLockedException;
import com.epu.bank.exceptions.InsufficientFundsException;
import com.epu.bank.exceptions.InvalidAmountException;
import com.epu.bank.exceptions.InvalidCredentialsException;
import com.epu.bank.models.Account;
import com.epu.bank.services.ATMNetworkManager;
import com.epu.bank.services.ATMService;
import com.epu.bank.services.EmailOtpService;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.BindException;
import java.net.ServerSocket;
import java.net.Socket;
import java.text.DecimalFormat;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * TCP Socket Server đa luồng phục vụ các cây ATM Kiosk trên cổng 8888.
 * Mỗi kết nối Socket được xử lý trên 1 luồng riêng trong Thread Pool và dùng Lock theo từng tài khoản.
 */
public class BankSocketServer {
    public static final int DEFAULT_PORT = 8888;
    private static volatile BankSocketServer instance;

    private final int port;
    private final ATMService atmService = new ATMService();
    private final ExecutorService clientPool = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "EPU-Socket-ClientHandler");
        t.setDaemon(true);
        return t;
    });
    private volatile boolean running = false;
    private ServerSocket serverSocket;
    private Thread acceptThread;

    public BankSocketServer(int port) {
        this.port = port;
    }

    public static synchronized BankSocketServer startDefaultIfNeeded() {
        if (instance == null) {
            instance = new BankSocketServer(DEFAULT_PORT);
        }
        instance.start();
        return instance;
    }

    public synchronized boolean start() {
        if (running) {
            return true;
        }
        try {
            serverSocket = new ServerSocket(port);
            running = true;
            acceptThread = new Thread(this::acceptLoop, "EPU-Bank-SocketServer-" + port);
            acceptThread.setDaemon(true);
            acceptThread.start();
            System.out.println("[SOCKET SERVER] Đang lắng nghe kết nối TCP trên cổng " + port);
            return true;
        } catch (BindException be) {
            // Đã có tiến trình NOC Server khác đang lắng nghe cổng 8888
            System.out.println("[SOCKET SERVER] Cổng " + port + " đã được tiến trình NOC khác mở sẵn.");
            return false;
        } catch (IOException e) {
            System.err.println("[SOCKET SERVER LỖI KHỞI TẠO]: " + e.getMessage());
            return false;
        }
    }

    public synchronized void stop() {
        running = false;
        clientPool.shutdownNow();
        try {
            if (serverSocket != null && !serverSocket.isClosed()) {
                serverSocket.close();
            }
        } catch (IOException ignored) {}
    }

    public boolean isRunning() {
        return running;
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket clientSocket = serverSocket.accept();
                clientPool.submit(() -> handleClient(clientSocket));
            } catch (IOException e) {
                if (running) {
                    System.err.println("[SOCKET SERVER ACCEPT LỖI]: " + e.getMessage());
                }
            }
        }
    }

    private void handleClient(Socket socket) {
        try (Socket s = socket) {
            s.setSoTimeout(5000);
            ObjectOutputStream oos = new ObjectOutputStream(s.getOutputStream());
            oos.flush();
            ObjectInputStream ois = new ObjectInputStream(s.getInputStream());

            Object obj = ois.readObject();
            if (!(obj instanceof BankSocketProtocol.SocketRequest)) {
                oos.writeObject(new BankSocketProtocol.SocketResponse(false,
                        BankSocketProtocol.ERR_SECURITY_REJECTED, "Gói tin không đúng định dạng giao thức!"));
                oos.flush();
                return;
            }

            BankSocketProtocol.SocketRequest req = (BankSocketProtocol.SocketRequest) obj;
            BankSocketProtocol.SocketResponse resp = processRequest(req);
            oos.writeObject(resp);
            oos.flush();
        } catch (Exception e) {
            System.err.println("[SOCKET CLIENT HANDLER]: " + e.getMessage());
        }
    }

    /**
     * Xử lý yêu cầu sau khi xác thực chữ ký HMAC-SHA256 và timestamp
     */
    public BankSocketProtocol.SocketResponse processRequest(BankSocketProtocol.SocketRequest req) {
        if (!SocketSecurityUtil.verifyRequest(req)) {
            ATMNetworkManager.logCustomEvent(
                    "[CẢNH BÁO BẢO MẬT SOCKET] Từ chối gói tin sai chữ ký HMAC hoặc quá hạn thời gian từ trạm "
                            + (req != null ? req.getStationId() : "UNKNOWN") + ".");
            return new BankSocketProtocol.SocketResponse(false,
                    BankSocketProtocol.ERR_SECURITY_REJECTED,
                    "Xác thực bảo mật Socket (HMAC-SHA256) không hợp lệ!");
        }

        String cmd = req.getCommand();
        String stationId = req.getStationId() != null ? req.getStationId() : "ATM01";
        DecimalFormat df = new DecimalFormat("#,### VNĐ");

        try {
            switch (cmd) {
                case BankSocketProtocol.CMD_LOGIN: {
                    try {
                        ATMNetworkManager.ensureStationOperational(stationId);
                        ATMService.SessionLoginResult session = atmService.loginSession(
                                req.getAccountNumber(), req.getPin(), stationId);
                        Account acc = session.account;
                        ATMNetworkManager.logCustomEvent("[ĐĂNG NHẬP] Chủ thẻ [" + acc.getAccountNumber()
                                + "] xác thực thành công tại trạm " + stationId + ".");
                        BankSocketProtocol.SocketResponse resp = new BankSocketProtocol.SocketResponse(
                                true, BankSocketProtocol.ERR_NONE, "Đăng nhập thành công");
                        resp.setAccount(acc);
                        resp.setBalance(acc.getBalance());
                        resp.setSessionToken(session.sessionToken);
                        return resp;
                    } catch (ATMService.ConcurrentSessionException ex) {
                        ATMNetworkManager.logCustomEvent("[CẢNH BÁO ĐA PHIÊN] Trạm " + stationId
                                + " cố đăng nhập STK [" + req.getAccountNumber() + "]: " + ex.getMessage());
                        return new BankSocketProtocol.SocketResponse(
                                false, BankSocketProtocol.ERR_CONCURRENT_SESSION, ex.getMessage());
                    } catch (IllegalStateException ex) {
                        ATMNetworkManager.logCustomEvent("[TỪ CHỐI GIAO DỊCH] Trạm " + stationId + " đang bảo trì.");
                        return new BankSocketProtocol.SocketResponse(
                                false, BankSocketProtocol.ERR_STATION_MAINTENANCE, ex.getMessage());
                    } catch (AccountLockedException ex) {
                        ATMNetworkManager.logCustomEvent("[CẢNH BÁO BẢO MẬT] Khóa thẻ [" + req.getAccountNumber()
                                + "] tại trạm " + stationId + ": " + ex.getMessage());
                        return new BankSocketProtocol.SocketResponse(
                                false, BankSocketProtocol.ERR_ACCOUNT_LOCKED, ex.getMessage());
                    } catch (InvalidCredentialsException ex) {
                        ATMNetworkManager.logCustomEvent("[CẢNH BÁO PIN] Trạm " + stationId
                                + " - STK [" + req.getAccountNumber() + "]: " + ex.getMessage());
                        return new BankSocketProtocol.SocketResponse(
                                false, BankSocketProtocol.ERR_INVALID_CREDENTIALS, ex.getMessage());
                    }
                }

                case BankSocketProtocol.CMD_LOGOUT: {
                    atmService.logoutSession(req.getAccountNumber(), req.getSessionToken());
                    ATMNetworkManager.logCustomEvent("[ĐĂNG XUẤT] Chủ thẻ [" + req.getAccountNumber()
                            + "] đã kết thúc phiên tại trạm " + stationId + ".");
                    return new BankSocketProtocol.SocketResponse(true, BankSocketProtocol.ERR_NONE, "Đã đăng xuất phiên.");
                }

                case BankSocketProtocol.CMD_WITHDRAW: {
                    try {
                        ATMNetworkManager.ensureSufficientCashVault(stationId, req.getAmount());
                        double newBal = atmService.withdrawWithSecurity(
                                req.getAccountNumber(), req.getAmount(), stationId, req.getSessionToken(), req.getOtpCode());
                        ATMNetworkManager.recordTransaction(stationId, -req.getAmount(),
                                "Rút tiền " + df.format(req.getAmount()));
                        BankSocketProtocol.SocketResponse resp = new BankSocketProtocol.SocketResponse(
                                true, BankSocketProtocol.ERR_NONE, "Rút tiền thành công");
                        resp.setBalance(newBal);
                        resp.setAccount(atmService.getAccount(req.getAccountNumber()));
                        return resp;
                    } catch (ATMService.OtpRequiredException ex) {
                        ATMNetworkManager.logCustomEvent("[YÊU CẦU OTP] STK [" + req.getAccountNumber()
                                + "] tại " + stationId + ": " + ex.getMessage());
                        return new BankSocketProtocol.SocketResponse(
                                false, BankSocketProtocol.ERR_OTP_REQUIRED, ex.getMessage());
                    } catch (IllegalStateException ex) {
                        String msg = ex.getMessage() != null ? ex.getMessage() : "";
                        String errCode = msg.contains("BẢO TRÌ")
                                ? BankSocketProtocol.ERR_STATION_MAINTENANCE
                                : (msg.contains("Quỹ tiền mặt")
                                ? BankSocketProtocol.ERR_STATION_LOW_CASH
                                : BankSocketProtocol.ERR_SESSION_INVALID);
                        ATMNetworkManager.logCustomEvent("[CẢNH BÁO BẢO MẬT] Trạm " + stationId + ": " + msg);
                        return new BankSocketProtocol.SocketResponse(false, errCode, msg);
                    } catch (InvalidAmountException ex) {
                        return new BankSocketProtocol.SocketResponse(
                                false, BankSocketProtocol.ERR_INVALID_AMOUNT, ex.getMessage());
                    } catch (InsufficientFundsException ex) {
                        return new BankSocketProtocol.SocketResponse(
                                false, BankSocketProtocol.ERR_INSUFFICIENT_FUNDS, ex.getMessage());
                    }
                }

                case BankSocketProtocol.CMD_DEPOSIT: {
                    try {
                        ATMNetworkManager.ensureStationOperational(stationId);
                        atmService.validateSession(req.getAccountNumber(), req.getSessionToken());
                        double newBal = atmService.deposit(req.getAccountNumber(), req.getAmount());
                        ATMNetworkManager.recordTransaction(stationId, req.getAmount(),
                                "Nạp tiền " + df.format(req.getAmount()));
                        BankSocketProtocol.SocketResponse resp = new BankSocketProtocol.SocketResponse(
                                true, BankSocketProtocol.ERR_NONE, "Nạp tiền thành công");
                        resp.setBalance(newBal);
                        resp.setAccount(atmService.getAccount(req.getAccountNumber()));
                        return resp;
                    } catch (IllegalStateException ex) {
                        String errCode = ATMNetworkManager.isStationMaintenance(stationId)
                                ? BankSocketProtocol.ERR_STATION_MAINTENANCE
                                : BankSocketProtocol.ERR_SESSION_INVALID;
                        return new BankSocketProtocol.SocketResponse(false, errCode, ex.getMessage());
                    } catch (InvalidAmountException ex) {
                        return new BankSocketProtocol.SocketResponse(
                                false, BankSocketProtocol.ERR_INVALID_AMOUNT, ex.getMessage());
                    }
                }

                case BankSocketProtocol.CMD_TRANSFER: {
                    try {
                        ATMNetworkManager.ensureStationOperational(stationId);
                        double newBal = atmService.transferWithSecurity(
                                req.getAccountNumber(), req.getTargetAccount(), req.getAmount(),
                                req.getNote(), stationId, req.getSessionToken(), req.getOtpCode());
                        ATMNetworkManager.recordTransaction(stationId, 0,
                                "Chuyển khoản " + df.format(req.getAmount()) + " tới TK " + req.getTargetAccount());
                        BankSocketProtocol.SocketResponse resp = new BankSocketProtocol.SocketResponse(
                                true, BankSocketProtocol.ERR_NONE, "Chuyển khoản thành công");
                        resp.setBalance(newBal);
                        resp.setAccount(atmService.getAccount(req.getAccountNumber()));
                        return resp;
                    } catch (ATMService.OtpRequiredException ex) {
                        ATMNetworkManager.logCustomEvent("[YÊU CẦU OTP] Chuyển khoản STK [" + req.getAccountNumber()
                                + "] tại " + stationId + ": " + ex.getMessage());
                        return new BankSocketProtocol.SocketResponse(
                                false, BankSocketProtocol.ERR_OTP_REQUIRED, ex.getMessage());
                    } catch (IllegalStateException ex) {
                        String errCode = ATMNetworkManager.isStationMaintenance(stationId)
                                ? BankSocketProtocol.ERR_STATION_MAINTENANCE
                                : BankSocketProtocol.ERR_SESSION_INVALID;
                        return new BankSocketProtocol.SocketResponse(false, errCode, ex.getMessage());
                    } catch (InvalidAmountException ex) {
                        return new BankSocketProtocol.SocketResponse(
                                false, BankSocketProtocol.ERR_INVALID_AMOUNT, ex.getMessage());
                    } catch (InsufficientFundsException ex) {
                        return new BankSocketProtocol.SocketResponse(
                                false, BankSocketProtocol.ERR_INSUFFICIENT_FUNDS, ex.getMessage());
                    } catch (InvalidCredentialsException ex) {
                        return new BankSocketProtocol.SocketResponse(
                                false, BankSocketProtocol.ERR_INVALID_CREDENTIALS, ex.getMessage());
                    }
                }

                case BankSocketProtocol.CMD_CHANGE_PIN: {
                    try {
                        ATMNetworkManager.ensureStationOperational(stationId);
                        atmService.changePinWithSecurity(
                                req.getAccountNumber(), req.getPin(), req.getNewPin(),
                                stationId, req.getSessionToken(), req.getOtpCode());
                        ATMNetworkManager.recordTransaction(stationId, 0, "Đổi mã PIN");
                        BankSocketProtocol.SocketResponse resp = new BankSocketProtocol.SocketResponse(
                                true, BankSocketProtocol.ERR_NONE, "Đổi mã PIN thành công");
                        resp.setAccount(atmService.getAccount(req.getAccountNumber()));
                        return resp;
                    } catch (ATMService.OtpRequiredException ex) {
                        ATMNetworkManager.logCustomEvent("[YÊU CẦU OTP] Đổi mã PIN STK [" + req.getAccountNumber()
                                + "] tại " + stationId + ": " + ex.getMessage());
                        return new BankSocketProtocol.SocketResponse(
                                false, BankSocketProtocol.ERR_OTP_REQUIRED, ex.getMessage());
                    } catch (IllegalStateException ex) {
                        String errCode = ATMNetworkManager.isStationMaintenance(stationId)
                                ? BankSocketProtocol.ERR_STATION_MAINTENANCE
                                : BankSocketProtocol.ERR_SESSION_INVALID;
                        return new BankSocketProtocol.SocketResponse(false, errCode, ex.getMessage());
                    } catch (InvalidAmountException ex) {
                        return new BankSocketProtocol.SocketResponse(
                                false, BankSocketProtocol.ERR_INVALID_AMOUNT, ex.getMessage());
                    } catch (InvalidCredentialsException ex) {
                        return new BankSocketProtocol.SocketResponse(
                                false, BankSocketProtocol.ERR_INVALID_CREDENTIALS, ex.getMessage());
                    }
                }

                case BankSocketProtocol.CMD_VERIFY_HISTORY_OTP: {
                    try {
                        ATMNetworkManager.ensureStationOperational(stationId);
                        Account acc = atmService.verifyOtpForHistory(
                                req.getAccountNumber(), stationId, req.getSessionToken(), req.getOtpCode());
                        ATMNetworkManager.logCustomEvent("[SAO KÊ] Chủ thẻ [" + acc.getAccountNumber()
                                + "] xác thực OTP xem Lịch sử & Sao kê tại trạm " + stationId + ".");
                        BankSocketProtocol.SocketResponse resp = new BankSocketProtocol.SocketResponse(
                                true, BankSocketProtocol.ERR_NONE, "Xác thực OTP sao kê thành công");
                        resp.setAccount(acc);
                        resp.setBalance(acc.getBalance());
                        return resp;
                    } catch (ATMService.OtpRequiredException ex) {
                        ATMNetworkManager.logCustomEvent("[YÊU CẦU OTP] Xem Lịch sử STK [" + req.getAccountNumber()
                                + "] tại " + stationId + ": " + ex.getMessage());
                        return new BankSocketProtocol.SocketResponse(
                                false, BankSocketProtocol.ERR_OTP_REQUIRED, ex.getMessage());
                    } catch (IllegalStateException ex) {
                        String errCode = ATMNetworkManager.isStationMaintenance(stationId)
                                ? BankSocketProtocol.ERR_STATION_MAINTENANCE
                                : BankSocketProtocol.ERR_SESSION_INVALID;
                        return new BankSocketProtocol.SocketResponse(false, errCode, ex.getMessage());
                    }
                }

                case BankSocketProtocol.CMD_REQUEST_OTP: {
                    Account acc = atmService.getAccount(req.getAccountNumber());
                    if (acc == null) {
                        return new BankSocketProtocol.SocketResponse(
                                false, BankSocketProtocol.ERR_INVALID_CREDENTIALS, "Không tìm thấy tài khoản!");
                    }
                    if (req.getEmail() != null && !req.getEmail().trim().isEmpty()) {
                        atmService.updateAccountEmail(acc.getAccountNumber(), req.getEmail());
                        acc = atmService.getAccount(acc.getAccountNumber());
                    }
                    EmailOtpService.OtpDeliveryResult res = EmailOtpService.issueAndSendOtp(
                            acc.getAccountNumber(),
                            acc.getOwnerName(),
                            acc.getEmail(),
                            stationId,
                            req.getNote()
                    );
                    BankSocketProtocol.SocketResponse resp = new BankSocketProtocol.SocketResponse(
                            true, BankSocketProtocol.ERR_NONE, res.statusMessage);
                    resp.setAccount(acc);
                    return resp;
                }

                case BankSocketProtocol.CMD_UPDATE_EMAIL: {
                    atmService.updateAccountEmail(req.getAccountNumber(), req.getEmail());
                    Account updated = atmService.getAccount(req.getAccountNumber());
                    ATMNetworkManager.logCustomEvent("[BẢO MẬT] STK [" + req.getAccountNumber()
                            + "] cập nhật Email nhận OTP: " + updated.getEmail());
                    BankSocketProtocol.SocketResponse resp = new BankSocketProtocol.SocketResponse(
                            true, BankSocketProtocol.ERR_NONE, "Cập nhật Email thành công: " + updated.getEmail());
                    resp.setAccount(updated);
                    return resp;
                }

                case BankSocketProtocol.CMD_GET_ACCOUNT: {
                    Account acc = atmService.getAccount(req.getAccountNumber());
                    if (acc == null) {
                        return new BankSocketProtocol.SocketResponse(
                                false, BankSocketProtocol.ERR_INVALID_CREDENTIALS, "Không tìm thấy tài khoản!");
                    }
                    BankSocketProtocol.SocketResponse resp = new BankSocketProtocol.SocketResponse(
                            true, BankSocketProtocol.ERR_NONE, "OK");
                    resp.setAccount(acc);
                    resp.setBalance(acc.getBalance());
                    return resp;
                }

                case BankSocketProtocol.CMD_HEARTBEAT: {
                    String ip = req.getClientIp() != null ? req.getClientIp() : "127.0.0.1";
                    ATMNetworkManager.sendHeartbeat(stationId, ip);
                    return new BankSocketProtocol.SocketResponse(true, BankSocketProtocol.ERR_NONE, "OK");
                }

                case BankSocketProtocol.CMD_OFFLINE: {
                    ATMNetworkManager.setStationOffline(stationId);
                    return new BankSocketProtocol.SocketResponse(true, BankSocketProtocol.ERR_NONE, "OFFLINE");
                }

                default:
                    return new BankSocketProtocol.SocketResponse(
                            false, BankSocketProtocol.ERR_SERVER, "Lệnh không được hỗ trợ: " + cmd);
            }
        } catch (Exception ex) {
            return new BankSocketProtocol.SocketResponse(
                    false, BankSocketProtocol.ERR_SERVER, ex.getMessage());
        }
    }
}
