package com.epu.bank.net;

import com.epu.bank.models.Account;

import java.io.Serializable;

/**
 * Định nghĩa gói tin giao tiếp Socket TCP (Request / Response) giữa ATM Kiosk và Server NOC
 */
public final class BankSocketProtocol {
    public static final String CMD_LOGIN = "LOGIN";
    public static final String CMD_LOGOUT = "LOGOUT";
    public static final String CMD_WITHDRAW = "WITHDRAW";
    public static final String CMD_DEPOSIT = "DEPOSIT";
    public static final String CMD_TRANSFER = "TRANSFER";
    public static final String CMD_CHANGE_PIN = "CHANGE_PIN";
    public static final String CMD_GET_ACCOUNT = "GET_ACCOUNT";
    public static final String CMD_VERIFY_HISTORY_OTP = "VERIFY_HISTORY_OTP";
    public static final String CMD_REQUEST_OTP = "REQUEST_OTP";
    public static final String CMD_UPDATE_EMAIL = "UPDATE_EMAIL";
    public static final String CMD_HEARTBEAT = "HEARTBEAT";
    public static final String CMD_OFFLINE = "OFFLINE";

    public static final String ERR_NONE = "NONE";
    public static final String ERR_INVALID_CREDENTIALS = "INVALID_CREDENTIALS";
    public static final String ERR_ACCOUNT_LOCKED = "ACCOUNT_LOCKED";
    public static final String ERR_INSUFFICIENT_FUNDS = "INSUFFICIENT_FUNDS";
    public static final String ERR_INVALID_AMOUNT = "INVALID_AMOUNT";
    public static final String ERR_STATION_MAINTENANCE = "STATION_MAINTENANCE";
    public static final String ERR_STATION_LOW_CASH = "STATION_LOW_CASH";
    public static final String ERR_CONCURRENT_SESSION = "CONCURRENT_SESSION";
    public static final String ERR_SESSION_INVALID = "SESSION_INVALID";
    public static final String ERR_OTP_REQUIRED = "OTP_REQUIRED";
    public static final String ERR_SECURITY_REJECTED = "SECURITY_REJECTED";
    public static final String ERR_SERVER = "SERVER_ERROR";

    private BankSocketProtocol() {}

    public static class SocketRequest implements Serializable {
        private static final long serialVersionUID = 1L;

        private String command;
        private String stationId;
        private String clientIp;
        private String accountNumber;
        private String targetAccount;
        private String pin;
        private String newPin;
        private double amount;
        private String note;
        private String sessionToken;
        private String otpCode;
        private String email;
        private long timestamp;
        private String nonce;
        private String signature;

        public SocketRequest(String command) {
            this.command = command;
        }

        public String getCommand() { return command; }
        public String getStationId() { return stationId; }
        public void setStationId(String stationId) { this.stationId = stationId; }
        public String getClientIp() { return clientIp; }
        public void setClientIp(String clientIp) { this.clientIp = clientIp; }
        public String getAccountNumber() { return accountNumber; }
        public void setAccountNumber(String accountNumber) { this.accountNumber = accountNumber; }
        public String getTargetAccount() { return targetAccount; }
        public void setTargetAccount(String targetAccount) { this.targetAccount = targetAccount; }
        public String getPin() { return pin; }
        public void setPin(String pin) { this.pin = pin; }
        public String getNewPin() { return newPin; }
        public void setNewPin(String newPin) { this.newPin = newPin; }
        public double getAmount() { return amount; }
        public void setAmount(double amount) { this.amount = amount; }
        public String getNote() { return note; }
        public void setNote(String note) { this.note = note; }
        public String getSessionToken() { return sessionToken; }
        public void setSessionToken(String sessionToken) { this.sessionToken = sessionToken; }
        public String getOtpCode() { return otpCode; }
        public void setOtpCode(String otpCode) { this.otpCode = otpCode; }
        public String getEmail() { return email; }
        public void setEmail(String email) { this.email = email; }
        public long getTimestamp() { return timestamp; }
        public void setTimestamp(long timestamp) { this.timestamp = timestamp; }
        public String getNonce() { return nonce; }
        public void setNonce(String nonce) { this.nonce = nonce; }
        public String getSignature() { return signature; }
        public void setSignature(String signature) { this.signature = signature; }
    }

    public static class SocketResponse implements Serializable {
        private static final long serialVersionUID = 1L;

        private boolean success;
        private String errorType;
        private String message;
        private double balance;
        private Account account;
        private String sessionToken;

        public SocketResponse(boolean success, String errorType, String message) {
            this.success = success;
            this.errorType = errorType;
            this.message = message;
        }

        public boolean isSuccess() { return success; }
        public String getErrorType() { return errorType; }
        public String getMessage() { return message; }
        public double getBalance() { return balance; }
        public void setBalance(double balance) { this.balance = balance; }
        public Account getAccount() { return account; }
        public void setAccount(Account account) { this.account = account; }
        public String getSessionToken() { return sessionToken; }
        public void setSessionToken(String sessionToken) { this.sessionToken = sessionToken; }
    }
}
