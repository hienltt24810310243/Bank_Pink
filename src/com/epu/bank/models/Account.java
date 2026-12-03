package com.epu.bank.models;

import java.io.Serializable;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public class Account implements Serializable {
    private static final long serialVersionUID = 1L;
    public static final double DAILY_WITHDRAW_LIMIT = 10000000.0; // Hạn mức rút tối đa 10 triệu VNĐ/ngày

    private String accountNumber;
    private String pin;          // Lưu mã băm SHA-256 hoặc mã gốc
    private String ownerName;
    private double balance;
    private boolean isLocked;
    private int failedAttempts;
    private List<Transaction> transactions;

    // Trường bảo mật & định danh mở rộng (giữ serialVersionUID = 1L tương thích atm_data.dat cũ)
    private String email;
    private double dailyWithdrawnAmount;
    private String lastWithdrawDate;
    private String lastStationId;
    private long lastTxEpochMs;

    public Account(String accountNumber, String pin, String ownerName, double balance) {
        this(accountNumber, pin, ownerName, balance, defaultEmailFor(accountNumber));
    }

    public Account(String accountNumber, String pin, String ownerName, double balance, String email) {
        this.accountNumber = accountNumber;
        this.pin = pin;
        this.ownerName = ownerName;
        this.balance = balance;
        this.isLocked = false;
        this.failedAttempts = 0;
        this.transactions = new ArrayList<>();
        this.email = (email != null && !email.trim().isEmpty()) ? email.trim() : defaultEmailFor(accountNumber);
    }

    public static String defaultEmailFor(String accountNumber) {
        if ("1001".equals(accountNumber)) return "nguyenvanan.epu@gmail.com";
        if ("1002".equals(accountNumber)) return "tranthibinh.epu@gmail.com";
        if ("1003".equals(accountNumber)) return "lehoanglong.epu@gmail.com";
        return "khachhang" + (accountNumber != null ? accountNumber : "") + "@epu.edu.vn";
    }

    public String getAccountNumber() { return accountNumber; }
    public String getPin() { return pin; }
    public void setPin(String pin) { this.pin = pin; }
    public String getOwnerName() { return ownerName; }
    public void setOwnerName(String ownerName) { this.ownerName = ownerName; }
    public double getBalance() { return balance; }
    public void setBalance(double balance) { this.balance = balance; }
    public boolean isLocked() { return isLocked; }
    public void setLocked(boolean locked) { isLocked = locked; }
    public int getFailedAttempts() { return failedAttempts; }
    public void setFailedAttempts(int failedAttempts) { this.failedAttempts = failedAttempts; }
    public List<Transaction> getTransactions() { return transactions; }

    public String getEmail() {
        if (email == null || email.trim().isEmpty()) {
            return defaultEmailFor(accountNumber);
        }
        return email;
    }

    public void setEmail(String email) {
        if (email != null && !email.trim().isEmpty()) {
            this.email = email.trim();
        }
    }

    public double getDailyWithdrawnToday() {
        String today = new SimpleDateFormat("yyyy-MM-dd").format(new Date());
        if (!today.equals(lastWithdrawDate)) {
            return 0.0;
        }
        return dailyWithdrawnAmount;
    }

    public double getRemainingDailyWithdrawLimit() {
        return Math.max(0.0, DAILY_WITHDRAW_LIMIT - getDailyWithdrawnToday());
    }

    public void recordDailyWithdrawal(double amount) {
        String today = new SimpleDateFormat("yyyy-MM-dd").format(new Date());
        if (!today.equals(lastWithdrawDate)) {
            this.lastWithdrawDate = today;
            this.dailyWithdrawnAmount = 0.0;
        }
        this.dailyWithdrawnAmount += amount;
    }

    public String getLastStationId() { return lastStationId; }
    public void setLastStationId(String lastStationId) { this.lastStationId = lastStationId; }
    public long getLastTxEpochMs() { return lastTxEpochMs; }
    public void setLastTxEpochMs(long lastTxEpochMs) { this.lastTxEpochMs = lastTxEpochMs; }

    public void addTransaction(Transaction tx) {
        if (transactions == null) {
            transactions = new ArrayList<>();
        }
        transactions.add(tx);
    }

    public List<Transaction> getRecentTransactions(int count) {
        if (transactions == null || transactions.isEmpty()) {
            return new ArrayList<>();
        }
        int size = transactions.size();
        int from = Math.max(0, size - count);
        List<Transaction> recent = new ArrayList<>();
        for (int i = size - 1; i >= from; i--) {
            recent.add(transactions.get(i));
        }
        return recent;
    }

    /**
     * Lấy toàn bộ lịch sử giao dịch (sắp xếp mới nhất lên đầu)
     */
    public List<Transaction> getAllTransactionsReversed() {
        if (transactions == null || transactions.isEmpty()) {
            return new ArrayList<>();
        }
        List<Transaction> all = new ArrayList<>(transactions.size());
        for (int i = transactions.size() - 1; i >= 0; i--) {
            all.add(transactions.get(i));
        }
        return all;
    }
}
