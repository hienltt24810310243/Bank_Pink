package com.epu.bank.app;

import com.epu.bank.exceptions.AccountLockedException;
import com.epu.bank.exceptions.InsufficientFundsException;
import com.epu.bank.exceptions.InvalidAmountException;
import com.epu.bank.exceptions.InvalidCredentialsException;
import com.epu.bank.models.Account;
import com.epu.bank.models.Transaction;
import com.epu.bank.net.BankSocketClient;
import com.epu.bank.net.BankSocketProtocol;
import com.epu.bank.services.ATMNetworkManager;
import com.epu.bank.services.ATMService;
import com.epu.bank.services.EmailOtpService;

import java.io.IOException;
import java.text.DecimalFormat;
import java.util.List;
import java.util.Scanner;

/**
 * Ứng dụng Console mô phỏng Hệ thống ATM Ngân hàng EPU (hỗ trợ TCP Socket 8888 + HMAC-SHA256).
 */
public class ATMConsoleApp {
    private static final ATMService atmService = new ATMService();
    private static final BankSocketClient socketClient = new BankSocketClient("127.0.0.1", 8888);
    private static final Scanner scanner = new Scanner(System.in);
    private static String currentStationId = "ATM01";
    private static String currentSessionToken = null;
    private static boolean lastTcpConnected = false;

    public static void main(String[] args) {
        System.out.println("===============================================================");
        System.out.println("    TRƯỜNG ĐẠI HỌC ĐIỆN LỰC - KHOA CÔNG NGHỆ THÔNG TIN");
        System.out.println("          HỆ THỐNG MÔ PHỎNG ATM NGÂN HÀNG (CONSOLE)");
        System.out.println("       Kết nối TCP Socket 8888 • Bảo mật HMAC-SHA256");
        System.out.println("===============================================================");

        selectStation();
        sendHeartbeat();
        System.out.println(">> Trạng thái kết nối: "
                + (lastTcpConnected ? "ĐÃ KẾT NỐI TCP SERVER (127.0.0.1:8888)" : "CHẾ ĐỘ CỤC BỘ (Chưa bật NOC Server)"));

        while (true) {
            Account currentAccount = loginScreen();
            if (currentAccount != null) {
                mainMenu(currentAccount);
            }
        }
    }

    private static void selectStation() {
        System.out.println("Chọn trạm ATM (1: ATM01 - Cầu Giấy | 2: ATM02 - Đống Đa | 3: ATM03 - Hà Đông) [Mặc định 1]: ");
        String line = readLine();
        if ("2".equals(line)) currentStationId = "ATM02";
        else if ("3".equals(line)) currentStationId = "ATM03";
        else currentStationId = "ATM01";
        System.out.println(">> Đang vận hành tại trạm: " + currentStationId);
    }

    private static void sendHeartbeat() {
        BankSocketProtocol.SocketRequest req = new BankSocketProtocol.SocketRequest(BankSocketProtocol.CMD_HEARTBEAT);
        req.setStationId(currentStationId);
        req.setClientIp("127.0.0.1");
        try {
            socketClient.send(req);
            lastTcpConnected = true;
        } catch (IOException ex) {
            ATMNetworkManager.sendHeartbeat(currentStationId, "127.0.0.1");
            lastTcpConnected = false;
        }
    }

    private static void sendOffline() {
        BankSocketProtocol.SocketRequest req = new BankSocketProtocol.SocketRequest(BankSocketProtocol.CMD_OFFLINE);
        req.setStationId(currentStationId);
        try {
            socketClient.send(req);
        } catch (IOException ex) {
            ATMNetworkManager.setStationOffline(currentStationId);
        }
    }

    private static Account refreshAccount(String accountNumber) {
        BankSocketProtocol.SocketRequest req = new BankSocketProtocol.SocketRequest(BankSocketProtocol.CMD_GET_ACCOUNT);
        req.setStationId(currentStationId);
        req.setAccountNumber(accountNumber);
        try {
            BankSocketProtocol.SocketResponse resp = socketClient.send(req);
            lastTcpConnected = true;
            return resp.isSuccess() ? resp.getAccount() : atmService.getAccount(accountNumber);
        } catch (IOException ex) {
            lastTcpConnected = false;
            return atmService.getAccount(accountNumber);
        }
    }

    /**
     * Màn hình đăng nhập tài khoản & mã PIN
     */
    private static Account loginScreen() {
        while (true) {
            System.out.println("\n----------------- [ ĐĂNG NHẬP THẺ ATM (" + currentStationId + ") ] -----------------");
            System.out.println("Gợi ý TK test: 1001 (PIN: 123456) | 1002 (PIN: 111111) | 1003 (PIN: 222222)");
            System.out.print("Nhập Số tài khoản (hoặc 'exit' để tắt ứng dụng): ");
            String accNum = readLine();

            if (accNum.equalsIgnoreCase("exit")) {
                sendOffline();
                System.out.println("Cảm ơn bạn đã sử dụng dịch vụ ATM EPU. Hẹn gặp lại!");
                System.exit(0);
            }

            if (accNum.isEmpty()) {
                System.out.println(">> Lỗi: Số tài khoản không được để trống!");
                continue;
            }

            if (accNum.length() > 4 && (accNum.endsWith("1001") || accNum.endsWith("1002") || accNum.endsWith("1003"))) {
                accNum = accNum.substring(accNum.length() - 4);
            }

            System.out.print("Nhập Mã PIN (6 số): ");
            String pin = readLine();

            try {
                Account acc;
                BankSocketProtocol.SocketRequest req = new BankSocketProtocol.SocketRequest(BankSocketProtocol.CMD_LOGIN);
                req.setStationId(currentStationId);
                req.setAccountNumber(accNum);
                req.setPin(pin);
                try {
                    BankSocketProtocol.SocketResponse resp = socketClient.send(req);
                    lastTcpConnected = true;
                    if (resp.isSuccess()) {
                        acc = resp.getAccount();
                        currentSessionToken = resp.getSessionToken();
                    } else if (BankSocketProtocol.ERR_CONCURRENT_SESSION.equals(resp.getErrorType())) {
                        throw new ATMService.ConcurrentSessionException(resp.getMessage());
                    } else if (BankSocketProtocol.ERR_STATION_MAINTENANCE.equals(resp.getErrorType())) {
                        throw new IllegalStateException(resp.getMessage());
                    } else if (BankSocketProtocol.ERR_ACCOUNT_LOCKED.equals(resp.getErrorType())) {
                        throw new AccountLockedException(resp.getMessage());
                    } else {
                        throw new InvalidCredentialsException(resp.getMessage());
                    }
                } catch (IOException ioEx) {
                    lastTcpConnected = false;
                    ATMNetworkManager.ensureStationOperational(currentStationId);
                    ATMService.SessionLoginResult res = atmService.loginSession(accNum, pin, currentStationId);
                    acc = res.account;
                    currentSessionToken = res.sessionToken;
                }

                System.out.println("\n>>> ĐĂNG NHẬP THÀNH CÔNG! Chào mừng chủ tài khoản: " + acc.getOwnerName());
                return acc;
            } catch (ATMService.ConcurrentSessionException e) {
                System.out.println(">> [CẢNH BÁO ĐA PHIÊN]: " + e.getMessage());
            } catch (IllegalStateException e) {
                System.out.println(">> [TRẠM ĐANG BẢO TRÌ]: " + e.getMessage());
            } catch (InvalidCredentialsException | AccountLockedException e) {
                System.out.println(">> [XÁC THỰC THẤT BẠI]: " + e.getMessage());
            }
        }
    }

    /**
     * Menu chức năng chính sau khi đăng nhập thành công
     */
    private static void mainMenu(Account acc) {
        boolean loggedIn = true;
        while (loggedIn) {
            Account latest = refreshAccount(acc.getAccountNumber());
            if (latest != null) {
                acc = latest;
            }
            System.out.println("\n===============================================================");
            System.out.printf("  TRẠM: %s | CHỦ TK: %s | STK: %s | EMAIL: %s\n",
                    currentStationId, acc.getOwnerName(), acc.getAccountNumber(), acc.getEmail());
            System.out.println("===============================================================");
            System.out.println("  1. Kiểm tra số dư tài khoản");
            System.out.println("  2. Rút tiền mặt (Bội số 50.000 VNĐ)");
            System.out.println("  3. Nạp tiền vào tài khoản");
            System.out.println("  4. Xem tất cả lịch sử giao dịch");
            System.out.println("  5. Chuyển tiền liên tài khoản 24/7");
            System.out.println("  6. Đổi mã PIN thẻ ATM");
            System.out.println("  7. Đăng xuất tài khoản");
            System.out.println("  8. Cập nhật Email nhận mã OTP");
            System.out.println("===============================================================");
            System.out.print("Vui lòng chọn chức năng (1-8): ");

            String choice = readLine();
            switch (choice) {
                case "1":
                    handleCheckBalance(acc);
                    break;
                case "2":
                    handleWithdraw(acc);
                    break;
                case "3":
                    handleDeposit(acc);
                    break;
                case "4":
                    handleTransactionHistory(acc);
                    break;
                case "5":
                    handleTransfer(acc);
                    break;
                case "6":
                    handleChangePin(acc);
                    break;
                case "7":
                    logoutConsoleSession(acc.getAccountNumber());
                    System.out.println("\n>> Đăng xuất thành công! Vui lòng nhận lại thẻ tại khe đọc thẻ.");
                    loggedIn = false;
                    break;
                case "8":
                    handleUpdateEmail(acc);
                    break;
                default:
                    System.out.println(">> Lựa chọn không hợp lệ! Vui lòng nhập số từ 1 đến 8.");
            }
        }
    }

    /**
     * 1. Kiểm tra số dư
     */
    private static void handleCheckBalance(Account acc) {
        Account latest = refreshAccount(acc.getAccountNumber());
        if (latest != null) {
            acc = latest;
        }
        System.out.println("\n--- [ THÔNG TIN SỐ DƯ HIỆN TẠI ] ---");
        System.out.println("Số tài khoản:  " + acc.getAccountNumber());
        System.out.println("Chủ tài khoản: " + acc.getOwnerName());
        System.out.printf("Số dư khả dụng: %,.0f VNĐ\n", acc.getBalance());
        System.out.println("Hạn mức duy trì tối thiểu: 50,000 VNĐ");
        pressEnterToContinue();
    }

    private static void logoutConsoleSession(String accNum) {
        String tok = currentSessionToken;
        currentSessionToken = null;
        BankSocketProtocol.SocketRequest req = new BankSocketProtocol.SocketRequest(BankSocketProtocol.CMD_LOGOUT);
        req.setStationId(currentStationId);
        req.setAccountNumber(accNum);
        req.setSessionToken(tok);
        try {
            socketClient.send(req);
        } catch (IOException ex) {
            atmService.logoutSession(accNum, tok);
        }
    }

    private static void handleUpdateEmail(Account acc) {
        System.out.println("\n--- [ CẬP NHẬT EMAIL NHẬN MÃ OTP ] ---");
        System.out.println("Email hiện tại: " + acc.getEmail());
        System.out.print("Nhập địa chỉ Email mới (Enter để giữ nguyên): ");
        String newEmail = readLine();
        if (newEmail.isEmpty()) return;
        try {
            BankSocketProtocol.SocketRequest req = new BankSocketProtocol.SocketRequest(BankSocketProtocol.CMD_UPDATE_EMAIL);
            req.setStationId(currentStationId);
            req.setAccountNumber(acc.getAccountNumber());
            req.setEmail(newEmail);
            try {
                BankSocketProtocol.SocketResponse resp = socketClient.send(req);
                lastTcpConnected = true;
                if (!resp.isSuccess()) throw new IllegalArgumentException(resp.getMessage());
            } catch (IOException ioEx) {
                lastTcpConnected = false;
                atmService.updateAccountEmail(acc.getAccountNumber(), newEmail);
            }
            acc.setEmail(newEmail);
            System.out.println(">> Đã cập nhật Email OTP thành: " + newEmail);
        } catch (Exception e) {
            System.out.println(">> [LỖI]: " + e.getMessage());
        }
        pressEnterToContinue();
    }

    private static String requestOtpViaConsole(Account acc, String reason) {
        System.out.println("\n[BẢO MẬT 2 LỚP - EMAIL OTP] " + reason);
        String msg;
        BankSocketProtocol.SocketRequest otpReq = new BankSocketProtocol.SocketRequest(BankSocketProtocol.CMD_REQUEST_OTP);
        otpReq.setStationId(currentStationId);
        otpReq.setAccountNumber(acc.getAccountNumber());
        otpReq.setNote(reason);
        try {
            BankSocketProtocol.SocketResponse otpResp = socketClient.send(otpReq);
            lastTcpConnected = true;
            msg = otpResp.getMessage();
        } catch (IOException ioEx) {
            lastTcpConnected = false;
            msg = EmailOtpService.issueAndSendOtp(
                    acc.getAccountNumber(), acc.getOwnerName(), acc.getEmail(), currentStationId, reason).statusMessage;
        }
        System.out.println(">> " + msg);
        System.out.print("Nhập mã OTP gồm 6 chữ số (Enter để hủy): ");
        String code = readLine();
        return code.isEmpty() ? null : code;
    }

    /**
     * 2. Rút tiền mặt
     */
    private static void handleWithdraw(Account acc) {
        Account latest = refreshAccount(acc.getAccountNumber());
        if (latest != null) {
            acc = latest;
        }
        System.out.println("\n--- [ RÚT TIỀN MẶT ] ---");
        System.out.printf("Số dư hiện tại: %,.0f VNĐ | Hạn mức ngày còn lại: %,.0f VNĐ\n",
                acc.getBalance(), acc.getRemainingDailyWithdrawLimit());
        System.out.println("Lưu ý: Số tiền phải là BỘI SỐ CỦA 50.000 VNĐ (tối đa 5.000.000 VNĐ/lần)");
        System.out.print("Nhập số tiền muốn rút (VNĐ): ");

        try {
            double amount = Double.parseDouble(readLine());
            double newBalance;
            String otpCode = null;
            while (true) {
                BankSocketProtocol.SocketRequest req = new BankSocketProtocol.SocketRequest(BankSocketProtocol.CMD_WITHDRAW);
                req.setStationId(currentStationId);
                req.setAccountNumber(acc.getAccountNumber());
                req.setAmount(amount);
                req.setSessionToken(currentSessionToken);
                req.setOtpCode(otpCode);
                try {
                    BankSocketProtocol.SocketResponse resp = socketClient.send(req);
                    lastTcpConnected = true;
                    if (resp.isSuccess()) {
                        newBalance = resp.getBalance();
                        break;
                    } else if (BankSocketProtocol.ERR_OTP_REQUIRED.equals(resp.getErrorType())) {
                        otpCode = requestOtpViaConsole(acc, resp.getMessage());
                        if (otpCode == null) {
                            System.out.println(">> Đã hủy giao dịch rút tiền.");
                            pressEnterToContinue();
                            return;
                        }
                        continue;
                    } else if (BankSocketProtocol.ERR_STATION_MAINTENANCE.equals(resp.getErrorType())
                            || BankSocketProtocol.ERR_STATION_LOW_CASH.equals(resp.getErrorType())
                            || BankSocketProtocol.ERR_SESSION_INVALID.equals(resp.getErrorType())) {
                        throw new IllegalStateException(resp.getMessage());
                    } else if (BankSocketProtocol.ERR_INSUFFICIENT_FUNDS.equals(resp.getErrorType())) {
                        throw new InsufficientFundsException(resp.getMessage());
                    } else {
                        throw new InvalidAmountException(resp.getMessage());
                    }
                } catch (IOException ioEx) {
                    lastTcpConnected = false;
                    ATMNetworkManager.ensureSufficientCashVault(currentStationId, amount);
                    try {
                        newBalance = atmService.withdrawWithSecurity(
                                acc.getAccountNumber(), amount, currentStationId, currentSessionToken, otpCode);
                    } catch (ATMService.OtpRequiredException otpEx) {
                        otpCode = requestOtpViaConsole(acc, otpEx.getMessage());
                        if (otpCode == null) {
                            System.out.println(">> Đã hủy giao dịch rút tiền.");
                            pressEnterToContinue();
                            return;
                        }
                        continue;
                    }
                    DecimalFormat df = new DecimalFormat("#,### VNĐ");
                    ATMNetworkManager.recordTransaction(currentStationId, -amount, "Rút tiền " + df.format(amount));
                    break;
                }
            }
            System.out.println("\n>>> GIAO DỊCH RÚT TIỀN THÀNH CÔNG!");
            System.out.printf("Số tiền đã rút: %,.0f VNĐ\n", amount);
            System.out.printf("Số dư còn lại:  %,.0f VNĐ\n", newBalance);
            System.out.println("Vui lòng nhận tiền tại khe nhả tiền của máy ATM!");
        } catch (NumberFormatException e) {
            System.out.println(">> Lỗi: Số tiền nhập vào phải là ký tự số hợp lệ!");
        } catch (IllegalStateException | InvalidAmountException | InsufficientFundsException e) {
            System.out.println(">> [GIAO DỊCH THẤT BẠI]: " + e.getMessage());
        }
        pressEnterToContinue();
    }

    /**
     * 3. Nạp tiền
     */
    private static void handleDeposit(Account acc) {
        System.out.println("\n--- [ NẠP TIỀN VÀO TÀI KHOẢN ] ---");
        System.out.println("Lưu ý: Máy ATM chấp nhận các mệnh giá bội số của 50.000 VNĐ");
        System.out.print("Nhập số tiền nạp (VNĐ): ");

        try {
            double amount = Double.parseDouble(readLine());
            double newBalance;
            BankSocketProtocol.SocketRequest req = new BankSocketProtocol.SocketRequest(BankSocketProtocol.CMD_DEPOSIT);
            req.setStationId(currentStationId);
            req.setAccountNumber(acc.getAccountNumber());
            req.setAmount(amount);
            req.setSessionToken(currentSessionToken);
            try {
                BankSocketProtocol.SocketResponse resp = socketClient.send(req);
                lastTcpConnected = true;
                if (resp.isSuccess()) {
                    newBalance = resp.getBalance();
                } else if (BankSocketProtocol.ERR_STATION_MAINTENANCE.equals(resp.getErrorType())
                        || BankSocketProtocol.ERR_SESSION_INVALID.equals(resp.getErrorType())) {
                    throw new IllegalStateException(resp.getMessage());
                } else {
                    throw new InvalidAmountException(resp.getMessage());
                }
            } catch (IOException ioEx) {
                lastTcpConnected = false;
                ATMNetworkManager.ensureStationOperational(currentStationId);
                atmService.validateSession(acc.getAccountNumber(), currentSessionToken);
                newBalance = atmService.deposit(acc.getAccountNumber(), amount);
                DecimalFormat df = new DecimalFormat("#,### VNĐ");
                ATMNetworkManager.recordTransaction(currentStationId, amount, "Nạp tiền " + df.format(amount));
            }
            System.out.println("\n>>> GIAO DỊCH NẠP TIỀN THÀNH CÔNG!");
            System.out.printf("Số tiền đã nạp: %,.0f VNĐ\n", amount);
            System.out.printf("Số dư mới:      %,.0f VNĐ\n", newBalance);
        } catch (NumberFormatException e) {
            System.out.println(">> Lỗi: Số tiền nhập vào phải là ký tự số!");
        } catch (IllegalStateException | InvalidAmountException e) {
            System.out.println(">> [NẠP TIỀN THẤT BẠI]: " + e.getMessage());
        }
        pressEnterToContinue();
    }

    /**
     * 4. Xem tất cả lịch sử giao dịch (có xác thực OTP Email)
     */
    private static void handleTransactionHistory(Account acc) {
        System.out.println("\n--- [ TẤT CẢ LỊCH SỬ GIAO DỊCH ] ---");
        String otpCode = null;
        while (true) {
            try {
                BankSocketProtocol.SocketRequest req = new BankSocketProtocol.SocketRequest(BankSocketProtocol.CMD_VERIFY_HISTORY_OTP);
                req.setStationId(currentStationId);
                req.setAccountNumber(acc.getAccountNumber());
                req.setSessionToken(currentSessionToken);
                req.setOtpCode(otpCode);
                try {
                    BankSocketProtocol.SocketResponse resp = socketClient.send(req);
                    lastTcpConnected = true;
                    if (resp.isSuccess()) {
                        if (resp.getAccount() != null) acc = resp.getAccount();
                        break;
                    } else if (BankSocketProtocol.ERR_OTP_REQUIRED.equals(resp.getErrorType())) {
                        otpCode = requestOtpViaConsole(acc, resp.getMessage());
                        if (otpCode == null) {
                            System.out.println(">> Đã hủy xem lịch sử giao dịch.");
                            pressEnterToContinue();
                            return;
                        }
                        continue;
                    } else {
                        throw new IllegalStateException(resp.getMessage());
                    }
                } catch (IOException ioEx) {
                    lastTcpConnected = false;
                    ATMNetworkManager.ensureStationOperational(currentStationId);
                    try {
                        Account verified = atmService.verifyOtpForHistory(
                                acc.getAccountNumber(), currentStationId, currentSessionToken, otpCode);
                        if (verified != null) acc = verified;
                        break;
                    } catch (ATMService.OtpRequiredException otpEx) {
                        otpCode = requestOtpViaConsole(acc, otpEx.getMessage());
                        if (otpCode == null) {
                            System.out.println(">> Đã hủy xem lịch sử giao dịch.");
                            pressEnterToContinue();
                            return;
                        }
                    }
                }
            } catch (Exception ex) {
                System.out.println(">> [LỖI XÁC THỰC OTP]: " + ex.getMessage());
                pressEnterToContinue();
                return;
            }
        }

        List<Transaction> allList = acc.getAllTransactionsReversed();

        if (allList == null || allList.isEmpty()) {
            System.out.println("Chưa có phát sinh giao dịch nào trên tài khoản này.");
        } else {
            System.out.println("Tổng số giao dịch: " + allList.size());
            System.out.println("---------------------------------------------------------------------------------------------------");
            System.out.printf("%-12s | %-19s | %-28s | %-16s | %-16s | %-10s\n",
                    "Mã GD", "Thời Gian", "Loại Giao Dịch", "Số Tiền", "Số Dư Sau GD", "Trạng Thái");
            System.out.println("---------------------------------------------------------------------------------------------------");
            for (Transaction tx : allList) {
                System.out.printf("%-12s | %-19s | %-28s | %16s | %16s | %-10s\n",
                        tx.getTransactionId(),
                        tx.getTimestamp(),
                        tx.getType(),
                        tx.getFormattedAmount(),
                        tx.getFormattedBalanceAfter(),
                        tx.getStatus());
            }
            System.out.println("---------------------------------------------------------------------------------------------------");
        }
        pressEnterToContinue();
    }

    /**
     * 5. Chuyển khoản liên tài khoản 24/7
     */
    private static void handleTransfer(Account acc) {
        System.out.println("\n--- [ CHUYỂN KHOẢN NHANH 24/7 ] ---");
        System.out.print("Nhập Số tài khoản người nhận: ");
        String toAccNum = readLine();

        System.out.print("Nhập Số tiền cần chuyển (VNĐ): ");
        try {
            double amount = Double.parseDouble(readLine());
            System.out.print("Nhập Nội dung chuyển khoản: ");
            String note = readLine();
            if (note.isEmpty()) note = "Chuyen tien ATM";

            double newBalance;
            String otpCode = null;
            while (true) {
                BankSocketProtocol.SocketRequest req = new BankSocketProtocol.SocketRequest(BankSocketProtocol.CMD_TRANSFER);
                req.setStationId(currentStationId);
                req.setAccountNumber(acc.getAccountNumber());
                req.setTargetAccount(toAccNum);
                req.setAmount(amount);
                req.setNote(note);
                req.setSessionToken(currentSessionToken);
                req.setOtpCode(otpCode);
                try {
                    BankSocketProtocol.SocketResponse resp = socketClient.send(req);
                    lastTcpConnected = true;
                    if (resp.isSuccess()) {
                        newBalance = resp.getBalance();
                        break;
                    } else if (BankSocketProtocol.ERR_OTP_REQUIRED.equals(resp.getErrorType())) {
                        otpCode = requestOtpViaConsole(acc, resp.getMessage());
                        if (otpCode == null) {
                            System.out.println(">> Đã hủy giao dịch chuyển khoản.");
                            pressEnterToContinue();
                            return;
                        }
                        continue;
                    } else if (BankSocketProtocol.ERR_STATION_MAINTENANCE.equals(resp.getErrorType())
                            || BankSocketProtocol.ERR_SESSION_INVALID.equals(resp.getErrorType())) {
                        throw new IllegalStateException(resp.getMessage());
                    } else if (BankSocketProtocol.ERR_INSUFFICIENT_FUNDS.equals(resp.getErrorType())) {
                        throw new InsufficientFundsException(resp.getMessage());
                    } else if (BankSocketProtocol.ERR_INVALID_CREDENTIALS.equals(resp.getErrorType())) {
                        throw new InvalidCredentialsException(resp.getMessage());
                    } else {
                        throw new InvalidAmountException(resp.getMessage());
                    }
                } catch (IOException ioEx) {
                    lastTcpConnected = false;
                    ATMNetworkManager.ensureStationOperational(currentStationId);
                    try {
                        newBalance = atmService.transferWithSecurity(
                                acc.getAccountNumber(), toAccNum, amount, note, currentStationId, currentSessionToken, otpCode);
                    } catch (ATMService.OtpRequiredException otpEx) {
                        otpCode = requestOtpViaConsole(acc, otpEx.getMessage());
                        if (otpCode == null) {
                            System.out.println(">> Đã hủy giao dịch chuyển khoản.");
                            pressEnterToContinue();
                            return;
                        }
                        continue;
                    }
                    DecimalFormat df = new DecimalFormat("#,### VNĐ");
                    ATMNetworkManager.recordTransaction(currentStationId, 0,
                            "Chuyển khoản " + df.format(amount) + " tới TK " + toAccNum);
                    break;
                }
            }
            System.out.println("\n>>> GIAO DỊCH CHUYỂN TIỀN THÀNH CÔNG!");
            System.out.printf("Người nhận: TK %s\n", toAccNum);
            System.out.printf("Số tiền:    %,.0f VNĐ\n", amount);
            System.out.printf("Số dư còn lại: %,.0f VNĐ\n", newBalance);
        } catch (NumberFormatException e) {
            System.out.println(">> Lỗi: Số tiền không hợp lệ!");
        } catch (IllegalStateException | InvalidAmountException | InsufficientFundsException | InvalidCredentialsException e) {
            System.out.println(">> [CHUYỂN KHOẢN THẤT BẠI]: " + e.getMessage());
        }
        pressEnterToContinue();
    }

    /**
     * 6. Đổi mã PIN
     */
    private static void handleChangePin(Account acc) {
        System.out.println("\n--- [ ĐỔI MÃ PIN THẺ ATM ] ---");
        System.out.print("Nhập mã PIN hiện tại: ");
        String oldPin = readLine();

        System.out.print("Nhập mã PIN mới (6 chữ số): ");
        String newPin = readLine();

        System.out.print("Xác nhận lại mã PIN mới: ");
        String confirmPin = readLine();

        if (!newPin.equals(confirmPin)) {
            System.out.println(">> Lỗi: Xác nhận mã PIN mới không khớp!");
            pressEnterToContinue();
            return;
        }

        try {
            String otpCode = null;
            while (true) {
                BankSocketProtocol.SocketRequest req = new BankSocketProtocol.SocketRequest(BankSocketProtocol.CMD_CHANGE_PIN);
                req.setStationId(currentStationId);
                req.setAccountNumber(acc.getAccountNumber());
                req.setPin(oldPin);
                req.setNewPin(newPin);
                req.setSessionToken(currentSessionToken);
                req.setOtpCode(otpCode);
                try {
                    BankSocketProtocol.SocketResponse resp = socketClient.send(req);
                    lastTcpConnected = true;
                    if (resp.isSuccess()) {
                        break;
                    } else if (BankSocketProtocol.ERR_OTP_REQUIRED.equals(resp.getErrorType())) {
                        otpCode = requestOtpViaConsole(acc, resp.getMessage());
                        if (otpCode == null) {
                            System.out.println(">> Đã hủy đổi mã PIN.");
                            pressEnterToContinue();
                            return;
                        }
                        continue;
                    } else if (BankSocketProtocol.ERR_STATION_MAINTENANCE.equals(resp.getErrorType())
                            || BankSocketProtocol.ERR_SESSION_INVALID.equals(resp.getErrorType())) {
                        throw new IllegalStateException(resp.getMessage());
                    } else if (BankSocketProtocol.ERR_INVALID_CREDENTIALS.equals(resp.getErrorType())) {
                        throw new InvalidCredentialsException(resp.getMessage());
                    } else {
                        throw new InvalidAmountException(resp.getMessage());
                    }
                } catch (IOException ioEx) {
                    lastTcpConnected = false;
                    ATMNetworkManager.ensureStationOperational(currentStationId);
                    try {
                        atmService.changePinWithSecurity(
                                acc.getAccountNumber(), oldPin, newPin,
                                currentStationId, currentSessionToken, otpCode);
                    } catch (ATMService.OtpRequiredException otpEx) {
                        otpCode = requestOtpViaConsole(acc, otpEx.getMessage());
                        if (otpCode == null) {
                            System.out.println(">> Đã hủy đổi mã PIN.");
                            pressEnterToContinue();
                            return;
                        }
                        continue;
                    }
                    ATMNetworkManager.recordTransaction(currentStationId, 0, "Đổi mã PIN");
                    break;
                }
            }
            System.out.println("\n>>> ĐỔI MÃ PIN THÀNH CÔNG! Mã PIN mới đã được mã hóa bảo mật SHA-256.");
            System.out.println("Vui lòng ghi nhớ mã PIN mới cho các lần giao dịch tiếp theo.");
        } catch (IllegalStateException | InvalidCredentialsException | InvalidAmountException e) {
            System.out.println(">> [ĐỔI MÃ PIN THẤT BẠI]: " + e.getMessage());
        }
        pressEnterToContinue();
    }

    private static String readLine() {
        if (!scanner.hasNextLine()) {
            System.out.println("\nKết thúc phiên làm việc.");
            System.exit(0);
        }
        String line = scanner.nextLine().trim();
        // Loại bỏ ký tự tàng hình (BOM, Zero-width space, format characters)
        line = line.replaceAll("[\\p{C}\\p{Cf}]", "").trim();
        return line;
    }

    private static void pressEnterToContinue() {
        System.out.print("\nNhấn phím [ENTER] để tiếp tục...");
        if (scanner.hasNextLine()) {
            scanner.nextLine();
        }
    }
}
