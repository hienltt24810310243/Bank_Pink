package com.epu.bank.models;

import java.io.Serializable;
import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.Date;

public class Transaction implements Serializable {
    private static final long serialVersionUID = 1L;

    private String transactionId;
    private String type;         // Rút tiền, Nạp tiền, Chuyển khoản, Đổi mã PIN
    private double amount;
    private double balanceAfter;
    private String timestamp;
    private String status;

    public Transaction(String transactionId, String type, double amount, double balanceAfter) {
        this.transactionId = transactionId;
        this.type = type;
        this.amount = amount;
        this.balanceAfter = balanceAfter;
        SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy HH:mm:ss");
        this.timestamp = sdf.format(new Date());
        this.status = "Thành công";
    }

    public Transaction(String transactionId, String type, double amount, double balanceAfter, String timestamp) {
        this.transactionId = transactionId;
        this.type = type;
        this.amount = amount;
        this.balanceAfter = balanceAfter;
        this.timestamp = timestamp;
        this.status = "Thành công";
    }

    public String getTransactionId() { return transactionId; }
    public String getType() { return type; }
    public double getAmount() { return amount; }
    public double getBalanceAfter() { return balanceAfter; }
    public String getTimestamp() { return timestamp; }
    public String getStatus() { return status; }

    public String getFormattedAmount() {
        DecimalFormat df = new DecimalFormat("#,### VNĐ");
        if (type.contains("Rút") || type.contains("Chuyển đi")) {
            return "-" + df.format(amount);
        } else {
            return "+" + df.format(amount);
        }
    }

    public String getFormattedBalanceAfter() {
        DecimalFormat df = new DecimalFormat("#,### VNĐ");
        return df.format(balanceAfter);
    }

    @Override
    public String toString() {
        return String.format("[%s] %-15s | Số tiền: %12s | Số dư sau GD: %14s | Trạng thái: %s",
                timestamp, type, getFormattedAmount(), getFormattedBalanceAfter(), status);
    }
}
