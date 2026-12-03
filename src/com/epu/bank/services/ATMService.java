package com.epu.bank.services;

import com.epu.bank.exceptions.AccountLockedException;
import com.epu.bank.exceptions.InsufficientFundsException;
import com.epu.bank.exceptions.InvalidAmountException;
import com.epu.bank.exceptions.InvalidCredentialsException;
import com.epu.bank.models.Account;
import com.epu.bank.models.Transaction;
import com.epu.bank.storage.FileStorageManager;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

public class ATMService {
    private static final int MAX_ADMIN_LOGIN_ATTEMPTS = 3;
    private static final Map<String, AdminProfile> ADMIN_ACCOUNTS = new HashMap<>();

    // Fine-grained Account-level Lock tại tầng Service: mỗi số tài khoản dùng 1 ReentrantLock độc lập
    // giúp giao dịch/khóa thẻ ở STK này không làm tắc nghẽn STK khác
    private static final ConcurrentHashMap<String, ReentrantLock> ACCOUNT_LOCKS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, ActiveSession> ACTIVE_SESSIONS = new ConcurrentHashMap<>();
    private static final ReentrantLock ADMIN_LOCK = new ReentrantLock(true);
    private static final Object STORAGE_LOCK = new Object();

    public static final long SESSION_TIMEOUT_MS = 120_000L;    // Phiên tự hết hạn sau 2 phút không hoạt động
    public static final long VELOCITY_WINDOW_MS = 300_000L;    // 5 phút giữa 2 trạm ATM khác khu vực -> yêu cầu OTP
    public static final double HIGH_VALUE_OTP_THRESHOLD = 2000000.0; // >= 2 triệu VNĐ yêu cầu OTP Email

    public static class ActiveSession {
        public final String accountNumber;
        public final String stationId;
        public final String sessionToken;
        public long lastActiveMs;

        public ActiveSession(String accountNumber, String stationId, String sessionToken, long lastActiveMs) {
            this.accountNumber = accountNumber;
            this.stationId = stationId;
            this.sessionToken = sessionToken;
            this.lastActiveMs = lastActiveMs;
        }
    }

    public static class SessionLoginResult {
        public final Account account;
        public final String sessionToken;

        public SessionLoginResult(Account account, String sessionToken) {
            this.account = account;
            this.sessionToken = sessionToken;
        }
    }

    public static class ConcurrentSessionException extends Exception {
        public ConcurrentSessionException(String message) { super(message); }
    }

    public static class OtpRequiredException extends Exception {
        public OtpRequiredException(String message) { super(message); }
    }

    private static class AdminProfile {
        final String adminId;
        final String displayName;
        final String passwordHash;
        int failedAttempts = 0;
        boolean locked = false;

        AdminProfile(String adminId, String displayName, String passwordHash) {
            this.adminId = adminId;
            this.displayName = displayName;
            this.passwordHash = passwordHash;
        }
    }

    static {
        String defaultHash = hashSha256("123456");
        ADMIN_ACCOUNTS.put("NV01", new AdminProfile("NV01", "Đỗ Quang Admin (Quản trị viên)", defaultHash));
        ADMIN_ACCOUNTS.put("NV02", new AdminProfile("NV02", "Nguyễn Văn Kỹ Thuật (Kỹ thuật viên ATM)", defaultHash));
        ADMIN_ACCOUNTS.put("admin", new AdminProfile("admin", "Quản trị viên NOC (Hệ thống)", defaultHash));
    }

    private Map<String, Account> accounts;
    private static final double MIN_BALANCE = 50000.0; // Số dư tối thiểu duy trì tài khoản

    public ATMService() {
        synchronized (STORAGE_LOCK) {
            this.accounts = FileStorageManager.loadAccounts();
        }
    }

    private static ReentrantLock getAccountLock(String accountNumber) {
        String key = (accountNumber != null) ? accountNumber.trim() : "";
        return ACCOUNT_LOCKS.computeIfAbsent(key, k -> new ReentrantLock(true));
    }

    public void syncData() {
        synchronized (STORAGE_LOCK) {
            this.accounts = FileStorageManager.loadAccounts();
        }
    }

    /**
     * Hàm băm mật mã chuẩn SHA-256 (64 ký tự Hex)
     */
    public static String hashSha256(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] bytes = md.digest(raw.getBytes());
            StringBuilder sb = new StringBuilder();
            for (byte b : bytes) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            return raw;
        }
    }

    /**
     * 1. Đăng nhập: Xác thực số tài khoản và mã PIN (Lock riêng theo từng tài khoản)
     */
    public Account login(String accountNumber, String pin)
            throws InvalidCredentialsException, AccountLockedException {
        ReentrantLock lock = getAccountLock(accountNumber);
        lock.lock();
        try {
            synchronized (STORAGE_LOCK) {
                this.accounts = FileStorageManager.loadAccounts();
                Account acc = accounts.get(accountNumber);
                if (acc == null) {
                    throw new InvalidCredentialsException("Số tài khoản [" + accountNumber + "] không tồn tại trên hệ thống!");
                }

                // Kiểm tra xem tài khoản có bị khóa không
                if (acc.isLocked()) {
                    throw new AccountLockedException("Tài khoản đã bị KHÓA do nhập sai mã PIN quá 3 lần. Vui lòng liên hệ quầy giao dịch!");
                }

                String hashedInput = hashSha256(pin);
                boolean isCorrect = acc.getPin().equals(hashedInput) || acc.getPin().equals(pin);

                if (!isCorrect) {
                    int newFails = acc.getFailedAttempts() + 1;
                    acc.setFailedAttempts(newFails);

                    if (newFails >= 3) {
                        acc.setLocked(true);
                        FileStorageManager.saveAccounts(accounts);
                        throw new AccountLockedException("Bạn đã nhập sai mã PIN 3 lần liên tiếp! Thẻ đã bị KHÓA CỨNG để bảo vệ tài khoản!");
                    } else {
                        FileStorageManager.saveAccounts(accounts);
                        throw new InvalidCredentialsException("Mã PIN không chính xác! Bạn còn " + (3 - newFails) + " lần thử trước khi thẻ bị khóa.");
                    }
                }

                // Đăng nhập thành công -> Reset số lần sai về 0
                acc.setFailedAttempts(0);
                FileStorageManager.saveAccounts(accounts);
                return acc;
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * 1b. Đăng nhập có khóa phiên duy nhất theo từng tài khoản (Chặn 2 cây ATM đăng nhập cùng 1 STK một lúc)
     */
    public SessionLoginResult loginSession(String accountNumber, String pin, String stationId)
            throws InvalidCredentialsException, AccountLockedException, ConcurrentSessionException {
        String stId = (stationId != null && !stationId.trim().isEmpty()) ? stationId.trim() : "ATM01";
        ReentrantLock lock = getAccountLock(accountNumber);
        lock.lock();
        try {
            ActiveSession existing = ACTIVE_SESSIONS.get(accountNumber);
            if (existing != null) {
                long now = System.currentTimeMillis();
                boolean expired = (now - existing.lastActiveMs) > SESSION_TIMEOUT_MS;
                boolean holderOffline = !existing.stationId.equals(stId) && !ATMNetworkManager.isStationOnline(existing.stationId);
                if (!expired && !holderOffline && !existing.stationId.equals(stId)) {
                    throw new ConcurrentSessionException("Tài khoản [" + accountNumber
                            + "] hiện đang có phiên giao dịch tại trạm [" + existing.stationId
                            + "]! Không thể đăng nhập đồng thời ở 2 cây ATM khác nhau.");
                }
                if (expired || holderOffline) {
                    ACTIVE_SESSIONS.remove(accountNumber);
                }
            }

            Account acc = login(accountNumber, pin);
            String token = UUID.randomUUID().toString();
            ACTIVE_SESSIONS.put(accountNumber, new ActiveSession(accountNumber, stId, token, System.currentTimeMillis()));
            return new SessionLoginResult(acc, token);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Xác thực Session Token còn hiệu lực của phiên đang giữ khóa
     */
    public void validateSession(String accountNumber, String sessionToken) {
        if (sessionToken == null || sessionToken.trim().isEmpty()) {
            return;
        }
        ActiveSession existing = ACTIVE_SESSIONS.get(accountNumber);
        if (existing == null || !existing.sessionToken.equals(sessionToken)) {
            throw new IllegalStateException("Phiên giao dịch đã hết hạn hoặc bị thu hồi! Vui lòng đăng nhập lại.");
        }
        if ((System.currentTimeMillis() - existing.lastActiveMs) > SESSION_TIMEOUT_MS) {
            ACTIVE_SESSIONS.remove(accountNumber);
            throw new IllegalStateException("Phiên giao dịch đã quá thời gian chờ (2 phút). Vui lòng đăng nhập lại!");
        }
        existing.lastActiveMs = System.currentTimeMillis();
    }

    /**
     * Đăng xuất phiên giao dịch, trả lại quyền đăng nhập cho các trạm khác
     */
    public void logoutSession(String accountNumber, String sessionToken) {
        if (accountNumber == null) return;
        ReentrantLock lock = getAccountLock(accountNumber);
        lock.lock();
        try {
            ActiveSession existing = ACTIVE_SESSIONS.get(accountNumber);
            if (existing != null && (sessionToken == null || sessionToken.equals(existing.sessionToken))) {
                ACTIVE_SESSIONS.remove(accountNumber);
                EmailOtpService.clearChallenge(accountNumber);
            }
        } finally {
            lock.unlock();
        }
    }

    public static void clearAllSessionsForTest() {
        ACTIVE_SESSIONS.clear();
    }

    /**
     * 2. Rút tiền mặt (Lock riêng theo số tài khoản, không chặn tài khoản khác)
     */
    public double withdraw(String accountNumber, double amount)
            throws InvalidAmountException, InsufficientFundsException {
        ReentrantLock lock = getAccountLock(accountNumber);
        lock.lock();
        try {
            synchronized (STORAGE_LOCK) {
                this.accounts = FileStorageManager.loadAccounts();
                Account acc = accounts.get(accountNumber);
                if (acc == null) throw new IllegalArgumentException("Không tìm thấy tài khoản!");
                if (acc.isLocked()) {
                    throw new IllegalStateException("Tài khoản đang bị khóa, không thể thực hiện rút tiền!");
                }

                if (amount <= 0 || amount % 50000 != 0) {
                    throw new InvalidAmountException("Số tiền rút phải là số dương và là BỘI SỐ CỦA 50.000 VNĐ (ví dụ: 100k, 200k, 500k)!");
                }

                if (amount > 5000000.0) {
                    throw new InvalidAmountException("Hạn mức rút tiền tối đa một lần là 5.000.000 VNĐ!");
                }

                if (acc.getBalance() - amount < MIN_BALANCE) {
                    throw new InsufficientFundsException(String.format(
                            "Số dư không đủ! Số dư hiện tại: %,.0f VNĐ. Cần duy trì số dư tối thiểu: %,.0f VNĐ.",
                            acc.getBalance(), MIN_BALANCE));
                }

                if (acc.getDailyWithdrawnToday() + amount > Account.DAILY_WITHDRAW_LIMIT) {
                    throw new InvalidAmountException(String.format(
                            "Vượt quá hạn mức rút tối đa trong ngày (10,000,000 VNĐ/ngày)! Hạn mức còn lại hôm nay: %,.0f VNĐ.",
                            acc.getRemainingDailyWithdrawLimit()));
                }

                acc.setBalance(acc.getBalance() - amount);
                acc.recordDailyWithdrawal(amount);
                String txId = "GD" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
                acc.addTransaction(new Transaction(txId, "Rút tiền mặt", amount, acc.getBalance()));

                FileStorageManager.saveAccounts(accounts);
                return acc.getBalance();
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * 2b. Rút tiền có kiểm tra đủ lớp bảo mật: Session Token + Velocity giữa 2 trạm + OTP Email + Hạn mức ngày
     */
    public double withdrawWithSecurity(String accountNumber, double amount, String stationId,
                                       String sessionToken, String otpCode)
            throws InvalidAmountException, InsufficientFundsException, OtpRequiredException {
        ReentrantLock lock = getAccountLock(accountNumber);
        lock.lock();
        try {
            validateSession(accountNumber, sessionToken);
            synchronized (STORAGE_LOCK) {
                this.accounts = FileStorageManager.loadAccounts();
                Account acc = accounts.get(accountNumber);
                if (acc == null) throw new IllegalArgumentException("Không tìm thấy tài khoản!");
                if (acc.isLocked()) {
                    throw new IllegalStateException("Tài khoản đang bị khóa, không thể thực hiện rút tiền!");
                }

                if (amount <= 0 || amount % 50000 != 0) {
                    throw new InvalidAmountException("Số tiền rút phải là số dương và là BỘI SỐ CỦA 50.000 VNĐ (ví dụ: 100k, 200k, 500k)!");
                }
                if (amount > 5000000.0) {
                    throw new InvalidAmountException("Hạn mức rút tiền tối đa một lần là 5.000.000 VNĐ!");
                }
                if (acc.getBalance() - amount < MIN_BALANCE) {
                    throw new InsufficientFundsException(String.format(
                            "Số dư không đủ! Số dư hiện tại: %,.0f VNĐ. Cần duy trì số dư tối thiểu: %,.0f VNĐ.",
                            acc.getBalance(), MIN_BALANCE));
                }
                if (acc.getDailyWithdrawnToday() + amount > Account.DAILY_WITHDRAW_LIMIT) {
                    throw new InvalidAmountException(String.format(
                            "Vượt quá hạn mức rút tối đa trong ngày (10,000,000 VNĐ/ngày)! Hạn mức còn lại hôm nay: %,.0f VNĐ.",
                            acc.getRemainingDailyWithdrawLimit()));
                }

                enforceEmailOtp(acc, stationId, "Rút tiền mặt", amount, otpCode);

                acc.setBalance(acc.getBalance() - amount);
                acc.recordDailyWithdrawal(amount);
                if (stationId != null && !stationId.trim().isEmpty()) {
                    acc.setLastStationId(stationId.trim());
                    acc.setLastTxEpochMs(System.currentTimeMillis());
                }
                String txId = "GD" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
                acc.addTransaction(new Transaction(txId, "Rút tiền mặt", amount, acc.getBalance()));

                FileStorageManager.saveAccounts(accounts);
                return acc.getBalance();
            }
        } finally {
            lock.unlock();
        }
    }

    private void enforceEmailOtp(Account acc, String stationId, String actionLabel, double amount, String otpCode)
            throws OtpRequiredException {
        String st = (stationId != null && !stationId.trim().isEmpty()) ? stationId.trim() : null;
        StringBuilder reason = new StringBuilder();
        if (st != null && acc.getLastStationId() != null && !acc.getLastStationId().equals(st)) {
            long delta = System.currentTimeMillis() - acc.getLastTxEpochMs();
            if (delta >= 0 && delta < VELOCITY_WINDOW_MS) {
                reason.append("[Cảnh báo bất thường vị trí: ").append(acc.getLastStationId())
                        .append(" -> ").append(st).append(" trong ").append(delta / 1000).append(" giây] ");
            }
        }
        if (amount >= HIGH_VALUE_OTP_THRESHOLD) {
            reason.append(String.format("[Giao dịch giá trị cao >= %,.0f VNĐ] ", HIGH_VALUE_OTP_THRESHOLD));
        }
        reason.append("Xác thực mã OTP qua Email cho chức năng: ").append(actionLabel);

        if (otpCode == null || otpCode.trim().isEmpty()) {
            throw new OtpRequiredException(reason.toString());
        }
        EmailOtpService.verifyOtp(acc.getAccountNumber(), otpCode);
    }

    /**
     * 3. Nạp tiền vào tài khoản (Lock riêng theo số tài khoản)
     */
    public double deposit(String accountNumber, double amount) throws InvalidAmountException {
        ReentrantLock lock = getAccountLock(accountNumber);
        lock.lock();
        try {
            synchronized (STORAGE_LOCK) {
                this.accounts = FileStorageManager.loadAccounts();
                Account acc = accounts.get(accountNumber);
                if (acc == null) throw new IllegalArgumentException("Không tìm thấy tài khoản!");

                if (amount <= 0 || amount % 50000 != 0) {
                    throw new InvalidAmountException("Số tiền nạp phải là số dương và là BỘI SỐ CỦA 50.000 VNĐ!");
                }

                acc.setBalance(acc.getBalance() + amount);
                String txId = "GD" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
                acc.addTransaction(new Transaction(txId, "Nạp tiền vào TK", amount, acc.getBalance()));

                FileStorageManager.saveAccounts(accounts);
                return acc.getBalance();
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * 4. Chuyển khoản 24/7 sang tài khoản khác
     * Khóa theo thứ tự từ điển (STK nhỏ -> STK lớn) trên 2 tài khoản tham gia để chống Deadlock
     * và không làm ảnh hưởng các tài khoản khác đang giao dịch song song.
     */
    public double transfer(String fromAccNum, String toAccNum, double amount, String note)
            throws InvalidAmountException, InsufficientFundsException, InvalidCredentialsException {
        if (fromAccNum == null || toAccNum == null || fromAccNum.equals(toAccNum)) {
            throw new InvalidCredentialsException("Không thể tự chuyển khoản cho chính mình!");
        }

        String firstKey = fromAccNum.compareTo(toAccNum) <= 0 ? fromAccNum : toAccNum;
        String secondKey = fromAccNum.compareTo(toAccNum) <= 0 ? toAccNum : fromAccNum;
        ReentrantLock firstLock = getAccountLock(firstKey);
        ReentrantLock secondLock = getAccountLock(secondKey);

        firstLock.lock();
        try {
            secondLock.lock();
            try {
                synchronized (STORAGE_LOCK) {
                    this.accounts = FileStorageManager.loadAccounts();
                    Account sender = accounts.get(fromAccNum);
                    Account receiver = accounts.get(toAccNum);

                    if (sender == null) throw new IllegalArgumentException("Tài khoản gửi không tồn tại!");
                    if (receiver == null) {
                        throw new InvalidCredentialsException("Tài khoản thụ hưởng [" + toAccNum + "] không tồn tại trên hệ thống!");
                    }

                    if (amount <= 0) {
                        throw new InvalidAmountException("Số tiền chuyển phải lớn hơn 0 VNĐ!");
                    }

                    if (sender.getBalance() - amount < MIN_BALANCE) {
                        throw new InsufficientFundsException(String.format(
                                "Số dư không đủ chuyển khoản! Số dư: %,.0f VNĐ (cần giữ lại tối thiểu %,.0f VNĐ).",
                                sender.getBalance(), MIN_BALANCE));
                    }

                    // Trừ tiền người gửi
                    sender.setBalance(sender.getBalance() - amount);
                    String txIdSender = "CK" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
                    sender.addTransaction(new Transaction(txIdSender, "Chuyển đi tới " + receiver.getOwnerName(), amount, sender.getBalance()));

                    // Cộng tiền người nhận
                    receiver.setBalance(receiver.getBalance() + amount);
                    String txIdReceiver = "NT" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
                    receiver.addTransaction(new Transaction(txIdReceiver, "Nhận từ " + sender.getOwnerName() + " (" + note + ")", amount, receiver.getBalance()));

                    FileStorageManager.saveAccounts(accounts);
                    return sender.getBalance();
                }
            } finally {
                secondLock.unlock();
            }
        } finally {
            firstLock.unlock();
        }
    }

    /**
     * 4b. Chuyển khoản có kiểm tra bảo mật: Session Token + Velocity giữa 2 trạm + OTP Email (khi bất thường / >= 2 triệu)
     */
    public double transferWithSecurity(String fromAccNum, String toAccNum, double amount, String note,
                                       String stationId, String sessionToken, String otpCode)
            throws InvalidAmountException, InsufficientFundsException, InvalidCredentialsException, OtpRequiredException {
        if (fromAccNum == null || toAccNum == null || fromAccNum.equals(toAccNum)) {
            throw new InvalidCredentialsException("Không thể tự chuyển khoản cho chính mình!");
        }

        String firstKey = fromAccNum.compareTo(toAccNum) <= 0 ? fromAccNum : toAccNum;
        String secondKey = fromAccNum.compareTo(toAccNum) <= 0 ? toAccNum : fromAccNum;
        ReentrantLock firstLock = getAccountLock(firstKey);
        ReentrantLock secondLock = getAccountLock(secondKey);

        firstLock.lock();
        try {
            secondLock.lock();
            try {
                validateSession(fromAccNum, sessionToken);
                synchronized (STORAGE_LOCK) {
                    this.accounts = FileStorageManager.loadAccounts();
                    Account sender = accounts.get(fromAccNum);
                    Account receiver = accounts.get(toAccNum);

                    if (sender == null) throw new IllegalArgumentException("Tài khoản gửi không tồn tại!");
                    if (sender.isLocked()) {
                        throw new IllegalStateException("Tài khoản gửi đang bị khóa, không thể chuyển khoản!");
                    }
                    if (receiver == null) {
                        throw new InvalidCredentialsException("Tài khoản thụ hưởng [" + toAccNum + "] không tồn tại trên hệ thống!");
                    }
                    if (amount <= 0) {
                        throw new InvalidAmountException("Số tiền chuyển phải lớn hơn 0 VNĐ!");
                    }
                    if (sender.getBalance() - amount < MIN_BALANCE) {
                        throw new InsufficientFundsException(String.format(
                                "Số dư không đủ chuyển khoản! Số dư: %,.0f VNĐ (cần giữ lại tối thiểu %,.0f VNĐ).",
                                sender.getBalance(), MIN_BALANCE));
                    }

                    enforceEmailOtp(sender, stationId, "Chuyển khoản 24/7", amount, otpCode);

                    sender.setBalance(sender.getBalance() - amount);
                    if (stationId != null && !stationId.trim().isEmpty()) {
                        sender.setLastStationId(stationId.trim());
                        sender.setLastTxEpochMs(System.currentTimeMillis());
                    }
                    String txIdSender = "CK" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
                    sender.addTransaction(new Transaction(txIdSender, "Chuyển đi tới " + receiver.getOwnerName(), amount, sender.getBalance()));

                    receiver.setBalance(receiver.getBalance() + amount);
                    String txIdReceiver = "NT" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
                    receiver.addTransaction(new Transaction(txIdReceiver, "Nhận từ " + sender.getOwnerName() + " (" + note + ")", amount, receiver.getBalance()));

                    FileStorageManager.saveAccounts(accounts);
                    return sender.getBalance();
                }
            } finally {
                secondLock.unlock();
            }
        } finally {
            firstLock.unlock();
        }
    }

    /**
     * 5. Đổi mã PIN thẻ (Tự động băm SHA-256 lưu trữ, lock riêng theo tài khoản)
     */
    public boolean changePin(String accountNumber, String oldPin, String newPin)
            throws InvalidCredentialsException, InvalidAmountException {
        ReentrantLock lock = getAccountLock(accountNumber);
        lock.lock();
        try {
            synchronized (STORAGE_LOCK) {
                this.accounts = FileStorageManager.loadAccounts();
                Account acc = accounts.get(accountNumber);
                if (acc == null) throw new IllegalArgumentException("Không tìm thấy tài khoản!");

                String hashedOld = hashSha256(oldPin);
                if (!acc.getPin().equals(hashedOld) && !acc.getPin().equals(oldPin)) {
                    throw new InvalidCredentialsException("Mã PIN hiện tại không chính xác!");
                }

                if (newPin.length() != 6 || !newPin.matches("\\d{6}")) {
                    throw new InvalidAmountException("Mã PIN mới phải gồm đúng 6 ký tự số!");
                }

                if (oldPin.equals(newPin)) {
                    throw new InvalidAmountException("Mã PIN mới không được trùng với mã PIN hiện tại!");
                }

                acc.setPin(hashSha256(newPin));
                String txId = "PIN" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
                acc.addTransaction(new Transaction(txId, "Đổi mã PIN", 0, acc.getBalance()));

                FileStorageManager.saveAccounts(accounts);
                return true;
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * 5b. Đổi mã PIN có kiểm tra Session Token + xác thực Email OTP 2 lớp
     */
    public boolean changePinWithSecurity(String accountNumber, String oldPin, String newPin,
                                         String stationId, String sessionToken, String otpCode)
            throws InvalidCredentialsException, InvalidAmountException, OtpRequiredException {
        ReentrantLock lock = getAccountLock(accountNumber);
        lock.lock();
        try {
            validateSession(accountNumber, sessionToken);
            synchronized (STORAGE_LOCK) {
                this.accounts = FileStorageManager.loadAccounts();
                Account acc = accounts.get(accountNumber);
                if (acc == null) throw new IllegalArgumentException("Không tìm thấy tài khoản!");
                if (acc.isLocked()) {
                    throw new IllegalStateException("Tài khoản đang bị khóa, không thể đổi mã PIN!");
                }

                String hashedOld = hashSha256(oldPin);
                if (!acc.getPin().equals(hashedOld) && !acc.getPin().equals(oldPin)) {
                    throw new InvalidCredentialsException("Mã PIN hiện tại không chính xác!");
                }
                if (newPin.length() != 6 || !newPin.matches("\\d{6}")) {
                    throw new InvalidAmountException("Mã PIN mới phải gồm đúng 6 ký tự số!");
                }
                if (oldPin.equals(newPin)) {
                    throw new InvalidAmountException("Mã PIN mới không được trùng với mã PIN hiện tại!");
                }

                enforceEmailOtp(acc, stationId, "Đổi mã PIN bảo mật", 0, otpCode);

                acc.setPin(hashSha256(newPin));
                if (stationId != null && !stationId.trim().isEmpty()) {
                    acc.setLastStationId(stationId.trim());
                    acc.setLastTxEpochMs(System.currentTimeMillis());
                }
                String txId = "PIN" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
                acc.addTransaction(new Transaction(txId, "Đổi mã PIN", 0, acc.getBalance()));

                FileStorageManager.saveAccounts(accounts);
                return true;
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * 6a. Xác thực Email OTP trước khi xem Lịch sử & Sao kê giao dịch
     */
    public Account verifyOtpForHistory(String accountNumber, String stationId, String sessionToken, String otpCode)
            throws OtpRequiredException {
        ReentrantLock lock = getAccountLock(accountNumber);
        lock.lock();
        try {
            validateSession(accountNumber, sessionToken);
            synchronized (STORAGE_LOCK) {
                this.accounts = FileStorageManager.loadAccounts();
                Account acc = accounts.get(accountNumber);
                if (acc == null) throw new IllegalArgumentException("Không tìm thấy tài khoản!");
                if (acc.isLocked()) {
                    throw new IllegalStateException("Tài khoản đang bị khóa!");
                }
                enforceEmailOtp(acc, stationId, "Xem Lịch sử & Sao kê giao dịch", 0, otpCode);
                return acc;
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * 6. Lấy 5 giao dịch gần nhất
     */
    public List<Transaction> getRecentTransactions(String accountNumber, int count) {
        ReentrantLock lock = getAccountLock(accountNumber);
        lock.lock();
        try {
            synchronized (STORAGE_LOCK) {
                this.accounts = FileStorageManager.loadAccounts();
                Account acc = accounts.get(accountNumber);
                if (acc == null) return null;
                return acc.getRecentTransactions(count);
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * Lấy toàn bộ danh sách giao dịch (mới nhất lên đầu)
     */
    public List<Transaction> getAllTransactions(String accountNumber) {
        ReentrantLock lock = getAccountLock(accountNumber);
        lock.lock();
        try {
            synchronized (STORAGE_LOCK) {
                this.accounts = FileStorageManager.loadAccounts();
                Account acc = accounts.get(accountNumber);
                if (acc == null) return new ArrayList<>();
                return acc.getAllTransactionsReversed();
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * Lấy thông tin tài khoản
     */
    public Account getAccount(String accountNumber) {
        ReentrantLock lock = getAccountLock(accountNumber);
        lock.lock();
        try {
            synchronized (STORAGE_LOCK) {
                this.accounts = FileStorageManager.loadAccounts();
                return accounts.get(accountNumber);
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * Lấy danh sách toàn bộ tài khoản chủ thẻ hiện có (để Admin NOC kiểm tra/mở khóa)
     */
    public List<Account> getAllAccounts() {
        synchronized (STORAGE_LOCK) {
            this.accounts = FileStorageManager.loadAccounts();
            return new ArrayList<>(this.accounts.values());
        }
    }

    /**
     * Mở khóa tài khoản / thẻ chủ thẻ (Lock riêng theo từng STK, reset bộ đếm sai PIN về 0)
     */
    public boolean unlockAccount(String accountNumber) {
        if (accountNumber == null || accountNumber.trim().isEmpty()) {
            return false;
        }
        String key = accountNumber.trim();
        ReentrantLock lock = getAccountLock(key);
        lock.lock();
        try {
            synchronized (STORAGE_LOCK) {
                this.accounts = FileStorageManager.loadAccounts();
                Account acc = this.accounts.get(key);
                if (acc == null) {
                    return false;
                }
                boolean wasLockedOrFailed = acc.isLocked() || acc.getFailedAttempts() > 0;
                acc.setLocked(false);
                acc.setFailedAttempts(0);
                FileStorageManager.saveAccounts(this.accounts);
                return wasLockedOrFailed;
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * Khóa cứng thẻ / tài khoản khẩn cấp từ Admin NOC và thu hồi ngay phiên đang hoạt động
     */
    public boolean lockAccountEmergency(String accountNumber) {
        if (accountNumber == null || accountNumber.trim().isEmpty()) {
            return false;
        }
        String key = accountNumber.trim();
        ReentrantLock lock = getAccountLock(key);
        lock.lock();
        try {
            synchronized (STORAGE_LOCK) {
                this.accounts = FileStorageManager.loadAccounts();
                Account acc = this.accounts.get(key);
                if (acc == null) {
                    return false;
                }
                boolean changed = !acc.isLocked();
                acc.setLocked(true);
                ACTIVE_SESSIONS.remove(key);
                EmailOtpService.clearChallenge(key);
                FileStorageManager.saveAccounts(this.accounts);
                return changed;
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * Cập nhật địa chỉ Email nhận mã OTP của chủ tài khoản
     */
    public boolean updateAccountEmail(String accountNumber, String newEmail) {
        if (accountNumber == null || newEmail == null) return false;
        String cleanEmail = newEmail.trim();
        if (!cleanEmail.contains("@") || !cleanEmail.contains(".")) {
            throw new IllegalArgumentException("Địa chỉ Email không hợp lệ (ví dụ: tenban@gmail.com)!");
        }
        String key = accountNumber.trim();
        ReentrantLock lock = getAccountLock(key);
        lock.lock();
        try {
            synchronized (STORAGE_LOCK) {
                this.accounts = FileStorageManager.loadAccounts();
                Account acc = this.accounts.get(key);
                if (acc == null) return false;
                acc.setEmail(cleanEmail);
                FileStorageManager.saveAccounts(this.accounts);
                return true;
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * Lấy danh sách mã quản trị viên đang bị khóa
     */
    public List<String> getLockedAdminIds() {
        ADMIN_LOCK.lock();
        try {
            List<String> lockedIds = new ArrayList<>();
            for (AdminProfile p : ADMIN_ACCOUNTS.values()) {
                if (p.locked) {
                    lockedIds.add(p.adminId);
                }
            }
            return lockedIds;
        } finally {
            ADMIN_LOCK.unlock();
        }
    }

    /**
     * Mở khóa tài khoản quản trị viên NOC bị khóa do sai mật khẩu 3 lần
     */
    public boolean unlockAdmin(String adminId) {
        if (adminId == null || adminId.trim().isEmpty()) {
            return false;
        }
        ADMIN_LOCK.lock();
        try {
            AdminProfile profile = ADMIN_ACCOUNTS.get(adminId.trim());
            if (profile == null) {
                return false;
            }
            boolean changed = profile.locked || profile.failedAttempts > 0;
            profile.locked = false;
            profile.failedAttempts = 0;
            return changed;
        } finally {
            ADMIN_LOCK.unlock();
        }
    }

    /**
     * Xác thực Quản trị viên NOC trước khi mở Trung tâm giám sát (Lock riêng phân hệ Admin)
     */
    public String loginAdmin(String adminId, String password)
            throws InvalidCredentialsException, AccountLockedException {
        ADMIN_LOCK.lock();
        try {
            if (adminId == null || adminId.trim().isEmpty() || password == null || password.isEmpty()) {
                throw new InvalidCredentialsException("Vui lòng nhập đầy đủ mã nhân viên và mật khẩu quản trị!");
            }

            String exactId = adminId.trim();
            AdminProfile profile = ADMIN_ACCOUNTS.get(exactId);
            if (profile == null) {
                throw new InvalidCredentialsException("Tài khoản quản trị '" + exactId + "' không tồn tại (lưu ý phân biệt chữ hoa/thường)!");
            }

            if (profile.locked) {
                throw new AccountLockedException("Tài khoản quản trị " + profile.adminId
                        + " đã bị khóa do nhập sai mật khẩu quá " + MAX_ADMIN_LOGIN_ATTEMPTS + " lần!");
            }

            String inputHash = hashSha256(password);
            if (!profile.passwordHash.equals(inputHash)) {
                profile.failedAttempts++;
                if (profile.failedAttempts >= MAX_ADMIN_LOGIN_ATTEMPTS) {
                    profile.locked = true;
                    throw new AccountLockedException("Nhập sai mật khẩu quá " + MAX_ADMIN_LOGIN_ATTEMPTS
                            + " lần! Tài khoản quản trị " + profile.adminId + " đã bị khóa.");
                }
                int remaining = MAX_ADMIN_LOGIN_ATTEMPTS - profile.failedAttempts;
                throw new InvalidCredentialsException("Sai mật khẩu quản trị! Còn " + remaining + " lần thử.");
            }

            profile.failedAttempts = 0;
            return profile.displayName;
        } finally {
            ADMIN_LOCK.unlock();
        }
    }
}
