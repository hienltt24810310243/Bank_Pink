package com.epu.bank.ui;

import com.epu.bank.models.Account;
import com.epu.bank.models.Transaction;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Hộp thoại xem trước và xuất Hóa đơn Biên lai ATM.
 * Hỗ trợ chọn giao dịch cần in và tùy chọn bật/tắt từng trường thông tin trước khi xuất tệp .txt.
 */
public class ReceiptDialog extends JDialog {
    private final Account account;
    private final List<Transaction> candidateTransactions;
    private final String atmStationName;
    private final ATMMainFrame.ThemePalette palette;
    private final DecimalFormat df = new DecimalFormat("#,### VNĐ");
    private final String txnCode;
    private final String printTime;

    // Checkbox tùy chọn thông tin chung
    private JCheckBox chkShowReceiptMeta;
    private JCheckBox chkShowAccountInfo;
    private JCheckBox chkShowBalance;

    // Checkbox tùy chọn các trường của từng giao dịch
    private JCheckBox chkFieldTxId;
    private JCheckBox chkFieldTime;
    private JCheckBox chkFieldType;
    private JCheckBox chkFieldAmount;
    private JCheckBox chkFieldBalanceAfter;
    private JCheckBox chkFieldStatus;

    // Checkbox chọn từng giao dịch in / không in
    private final List<JCheckBox> txCheckBoxes = new ArrayList<>();
    private JPanel pnlPaperContent;
    private JLabel lblSelectedSummary;

    public ReceiptDialog(Frame parent, Account account, List<Transaction> transactions, String atmStationName) {
        this(parent, account, transactions, atmStationName,
                (parent instanceof ATMMainFrame)
                        ? ((ATMMainFrame) parent).getCurrentTheme()
                        : ATMMainFrame.ThemeMode.NEUTRAL_GRAY);
    }

    public ReceiptDialog(Frame parent, Account account, List<Transaction> transactions,
                         String atmStationName, ATMMainFrame.ThemeMode themeMode) {
        super(parent, "TÙY CHỌN & IN BIÊN LAI SAO KÊ ATM - EPU BANK", true);
        this.account = account;
        this.candidateTransactions = transactions != null ? new ArrayList<>(transactions) : new ArrayList<>();
        this.atmStationName = atmStationName != null ? atmStationName : "ATM01";
        this.palette = ATMMainFrame.resolveThemePalette(themeMode);

        SimpleDateFormat sdfDate = new SimpleDateFormat("yyyyMMdd");
        SimpleDateFormat sdfTime = new SimpleDateFormat("dd/MM/yyyy HH:mm:ss");
        Date now = new Date();
        this.txnCode = "TXN-" + sdfDate.format(now) + "-" + String.format("%04d", (int) (Math.random() * 9000 + 1000));
        this.printTime = sdfTime.format(now);

        setSize(980, 700);
        setMinimumSize(new Dimension(860, 580));
        setResizable(true);
        setLocationRelativeTo(parent);
        getContentPane().setBackground(palette.bezel);

        initUI();
        rebuildPaperPreview();
    }

    private void initUI() {
        setLayout(new BorderLayout(0, 0));
        JPanel pnlOuter = new JPanel(new BorderLayout(14, 12));
        pnlOuter.setBackground(palette.bezel);
        pnlOuter.setBorder(new EmptyBorder(14, 16, 14, 16));

        // 1. CỘT TRÁI: TÙY CHỌN TRƯỜNG THÔNG TIN & GIAO DỊCH MUỐN IN
        ATMMainFrame.RoundedPanel pnlOptions = new ATMMainFrame.RoundedPanel(16, palette.cardBg, palette.border);
        pnlOptions.setLayout(new BorderLayout(0, 10));
        pnlOptions.setBorder(new EmptyBorder(16, 16, 16, 16));
        pnlOptions.setPreferredSize(new Dimension(315, 500));

        JLabel lblOptTitle = new JLabel("Tùy chọn nội dung in biên lai");
        lblOptTitle.setFont(new Font("Segoe UI", Font.BOLD, 15));
        lblOptTitle.setForeground(palette.accentDark);
        pnlOptions.add(lblOptTitle, BorderLayout.NORTH);

        JPanel pnlOptBody = new JPanel();
        pnlOptBody.setLayout(new BoxLayout(pnlOptBody, BoxLayout.Y_AXIS));
        pnlOptBody.setOpaque(false);

        pnlOptBody.add(createSectionHeader("1. Thông tin chung"));
        chkShowReceiptMeta = createOptCheckBox("Mã biên lai, thời gian & trạm ATM", true);
        chkShowAccountInfo = createOptCheckBox("Chủ tài khoản & số tài khoản", true);
        chkShowBalance = createOptCheckBox("Số dư khả dụng & phí dịch vụ", true);
        pnlOptBody.add(chkShowReceiptMeta);
        pnlOptBody.add(chkShowAccountInfo);
        pnlOptBody.add(chkShowBalance);

        pnlOptBody.add(Box.createVerticalStrut(10));
        pnlOptBody.add(createSectionHeader("2. Trường chi tiết giao dịch"));
        chkFieldTxId = createOptCheckBox("Mã giao dịch", true);
        chkFieldTime = createOptCheckBox("Thời gian giao dịch", true);
        chkFieldType = createOptCheckBox("Loại giao dịch", true);
        chkFieldAmount = createOptCheckBox("Số tiền (+/-)", true);
        chkFieldBalanceAfter = createOptCheckBox("Số dư sau giao dịch", true);
        chkFieldStatus = createOptCheckBox("Trạng thái", false);
        pnlOptBody.add(chkFieldTxId);
        pnlOptBody.add(chkFieldTime);
        pnlOptBody.add(chkFieldType);
        pnlOptBody.add(chkFieldAmount);
        pnlOptBody.add(chkFieldBalanceAfter);
        pnlOptBody.add(chkFieldStatus);

        pnlOptBody.add(Box.createVerticalStrut(10));
        pnlOptBody.add(createSectionHeader("3. Giao dịch được chọn in (" + candidateTransactions.size() + ")"));

        JPanel pnlTxBtns = new JPanel(new GridLayout(1, 2, 8, 0));
        pnlTxBtns.setOpaque(false);
        pnlTxBtns.setMaximumSize(new Dimension(268, 28));
        pnlTxBtns.setAlignmentX(Component.LEFT_ALIGNMENT);

        JButton btnAllTx = ATMMainFrame.createRoundedButton("Chọn hết", palette.tileBg, palette.bezel, palette.darkText, palette.border, palette.selectedBg, 8);
        btnAllTx.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnAllTx.addActionListener(e -> setAllTxChecked(true));

        JButton btnNoneTx = ATMMainFrame.createRoundedButton("Bỏ hết", palette.cardBg, palette.tileBg, palette.grayText, palette.border, palette.selectedBg, 8);
        btnNoneTx.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnNoneTx.addActionListener(e -> setAllTxChecked(false));

        pnlTxBtns.add(btnAllTx);
        pnlTxBtns.add(btnNoneTx);
        pnlOptBody.add(pnlTxBtns);
        pnlOptBody.add(Box.createVerticalStrut(6));

        JPanel pnlTxList = new JPanel();
        pnlTxList.setLayout(new BoxLayout(pnlTxList, BoxLayout.Y_AXIS));
        pnlTxList.setBackground(palette.screenBg);
        pnlTxList.setBorder(new EmptyBorder(6, 6, 6, 6));

        txCheckBoxes.clear();
        if (candidateTransactions.isEmpty()) {
            JLabel lblEmpty = new JLabel("Không có giao dịch nào được chọn.");
            lblEmpty.setFont(new Font("Segoe UI", Font.ITALIC, 11));
            lblEmpty.setForeground(palette.grayText);
            pnlTxList.add(lblEmpty);
        } else {
            for (Transaction tx : candidateTransactions) {
                String label = tx.getTimestamp() + " | " + tx.getFormattedAmount();
                JCheckBox chkTx = createOptCheckBox(label, true);
                chkTx.setToolTipText(tx.getTransactionId() + " - " + tx.getType() + " (" + tx.getFormattedBalanceAfter() + ")");
                txCheckBoxes.add(chkTx);
                pnlTxList.add(chkTx);
            }
        }

        JScrollPane scrTx = new JScrollPane(pnlTxList, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrTx.setBorder(new ATMMainFrame.RoundedBorder(10, palette.border, 2, 2));
        scrTx.setPreferredSize(new Dimension(280, 175));
        scrTx.setMaximumSize(new Dimension(280, 260));
        scrTx.setAlignmentX(Component.LEFT_ALIGNMENT);
        pnlOptBody.add(scrTx);

        JScrollPane scrOpt = new JScrollPane(pnlOptBody, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrOpt.setBorder(null);
        scrOpt.getViewport().setOpaque(false);
        scrOpt.setOpaque(false);
        pnlOptions.add(scrOpt, BorderLayout.CENTER);

        lblSelectedSummary = new JLabel("Đang chọn " + candidateTransactions.size() + " giao dịch");
        lblSelectedSummary.setFont(new Font("Segoe UI", Font.BOLD, 11));
        lblSelectedSummary.setForeground(palette.accentDark);
        pnlOptions.add(lblSelectedSummary, BorderLayout.SOUTH);

        // 2. CỘT PHẢI: XEM TRƯỚC GIẤY IN BIÊN LAI
        ATMMainFrame.RoundedPanel pnlPreviewWrap = new ATMMainFrame.RoundedPanel(16, palette.screenBg, palette.border);
        pnlPreviewWrap.setLayout(new BorderLayout(0, 8));
        pnlPreviewWrap.setBorder(new EmptyBorder(14, 16, 14, 16));

        JLabel lblPreviewTitle = new JLabel("Xem trước nội dung biên lai sẽ in");
        lblPreviewTitle.setFont(new Font("Segoe UI", Font.BOLD, 14));
        lblPreviewTitle.setForeground(palette.darkText);
        pnlPreviewWrap.add(lblPreviewTitle, BorderLayout.NORTH);

        pnlPaperContent = new JPanel();
        pnlPaperContent.setLayout(new BoxLayout(pnlPaperContent, BoxLayout.Y_AXIS));
        pnlPaperContent.setBackground(Color.WHITE);
        pnlPaperContent.setBorder(new EmptyBorder(18, 22, 18, 22));

        JScrollPane scrPaper = new JScrollPane(pnlPaperContent);
        scrPaper.setBorder(new ATMMainFrame.RoundedBorder(12, palette.border, 2, 2));
        scrPaper.getViewport().setBackground(Color.WHITE);
        pnlPreviewWrap.add(scrPaper, BorderLayout.CENTER);

        // 3. THANH NÚT DƯỚI CÙNG
        JPanel pnlActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        pnlActions.setOpaque(false);

        JButton btnClose = ATMMainFrame.createRoundedButton(
                "Đóng",
                palette.cardBg,
                palette.tileBg,
                palette.darkText,
                palette.border,
                palette.selectedBg,
                12
        );
        btnClose.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btnClose.setBorder(new EmptyBorder(10, 24, 10, 24));
        btnClose.addActionListener(e -> dispose());

        JButton btnExport = ATMMainFrame.createRoundedButton(
                "In biên lai / Xuất Notepad (.txt)",
                palette.primaryBtn,
                palette.accentDark,
                Color.WHITE,
                null,
                palette.selectedBg,
                12
        );
        btnExport.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btnExport.setBorder(new EmptyBorder(10, 22, 10, 22));
        btnExport.addActionListener(e -> exportToNotepad());

        pnlActions.add(btnClose);
        pnlActions.add(btnExport);

        pnlOuter.add(pnlOptions, BorderLayout.WEST);
        pnlOuter.add(pnlPreviewWrap, BorderLayout.CENTER);
        pnlOuter.add(pnlActions, BorderLayout.SOUTH);
        add(pnlOuter, BorderLayout.CENTER);
    }

    private JLabel createSectionHeader(String title) {
        JLabel lbl = new JLabel(title);
        lbl.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lbl.setForeground(palette.darkText);
        lbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        lbl.setBorder(new EmptyBorder(2, 0, 4, 0));
        return lbl;
    }

    private JCheckBox createOptCheckBox(String text, boolean checked) {
        JCheckBox chk = new JCheckBox(text, checked);
        chk.setOpaque(false);
        chk.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        chk.setForeground(palette.darkText);
        chk.setFocusPainted(false);
        chk.setAlignmentX(Component.LEFT_ALIGNMENT);
        chk.addActionListener(e -> rebuildPaperPreview());
        return chk;
    }

    private void setAllTxChecked(boolean checked) {
        for (JCheckBox chk : txCheckBoxes) {
            chk.setSelected(checked);
        }
        rebuildPaperPreview();
    }

    private List<Transaction> getChosenTransactions() {
        List<Transaction> chosen = new ArrayList<>();
        for (int i = 0; i < txCheckBoxes.size() && i < candidateTransactions.size(); i++) {
            if (txCheckBoxes.get(i).isSelected()) {
                chosen.add(candidateTransactions.get(i));
            }
        }
        return chosen;
    }

    private List<String> getChosenColumnHeaders() {
        List<String> cols = new ArrayList<>();
        if (chkFieldTxId.isSelected()) cols.add("Mã GD");
        if (chkFieldTime.isSelected()) cols.add("Thời gian");
        if (chkFieldType.isSelected()) cols.add("Loại giao dịch");
        if (chkFieldAmount.isSelected()) cols.add("Số tiền");
        if (chkFieldBalanceAfter.isSelected()) cols.add("Số dư sau GD");
        if (chkFieldStatus.isSelected()) cols.add("Trạng thái");
        return cols;
    }

    private List<String> extractChosenCells(Transaction tx) {
        List<String> cells = new ArrayList<>();
        if (chkFieldTxId.isSelected()) cells.add(tx.getTransactionId());
        if (chkFieldTime.isSelected()) cells.add(tx.getTimestamp());
        if (chkFieldType.isSelected()) cells.add(tx.getType());
        if (chkFieldAmount.isSelected()) cells.add(tx.getFormattedAmount());
        if (chkFieldBalanceAfter.isSelected()) cells.add(tx.getFormattedBalanceAfter());
        if (chkFieldStatus.isSelected()) cells.add(tx.getStatus());
        return cells;
    }

    public void rebuildPaperPreview() {
        if (pnlPaperContent == null) return;
        pnlPaperContent.removeAll();

        List<Transaction> chosenTx = getChosenTransactions();
        List<String> cols = getChosenColumnHeaders();
        lblSelectedSummary.setText("Đang chọn " + chosenTx.size() + " / " + candidateTransactions.size()
                + " giao dịch • " + cols.size() + " cột");

        JLabel lblBank = new JLabel("NGÂN HÀNG ĐIỆN LỰC — EPU BANK", SwingConstants.CENTER);
        lblBank.setFont(new Font("Segoe UI", Font.BOLD, 16));
        lblBank.setForeground(palette.accentDark);
        lblBank.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel lblType = new JLabel("BIÊN LAI SAO KÊ GIAO DỊCH ATM", SwingConstants.CENTER);
        lblType.setFont(new Font("Segoe UI", Font.BOLD, 11));
        lblType.setForeground(palette.grayText);
        lblType.setAlignmentX(Component.CENTER_ALIGNMENT);

        pnlPaperContent.add(lblBank);
        pnlPaperContent.add(Box.createVerticalStrut(3));
        pnlPaperContent.add(lblType);
        pnlPaperContent.add(Box.createVerticalStrut(8));
        pnlPaperContent.add(createDottedLine());
        pnlPaperContent.add(Box.createVerticalStrut(8));

        if (chkShowReceiptMeta.isSelected() || chkShowAccountInfo.isSelected()) {
            JPanel pnlMeta = new JPanel(new GridLayout(0, 2, 10, 4));
            pnlMeta.setBackground(Color.WHITE);
            pnlMeta.setAlignmentX(Component.CENTER_ALIGNMENT);
            pnlMeta.setMaximumSize(new Dimension(520, 140));
            if (chkShowReceiptMeta.isSelected()) {
                addMetaRow(pnlMeta, "Mã biên lai:", txnCode);
                addMetaRow(pnlMeta, "Thời gian in:", printTime);
                addMetaRow(pnlMeta, "Trạm ATM:", atmStationName);
            }
            if (chkShowAccountInfo.isSelected()) {
                addMetaRow(pnlMeta, "Chủ tài khoản:", account.getOwnerName().toUpperCase());
                addMetaRow(pnlMeta, "Số tài khoản:", account.getAccountNumber());
            }
            pnlPaperContent.add(pnlMeta);
            pnlPaperContent.add(Box.createVerticalStrut(8));
            pnlPaperContent.add(createDottedLine());
            pnlPaperContent.add(Box.createVerticalStrut(8));
        }

        if (cols.isEmpty()) {
            JLabel lblNoCol = new JLabel("(Chưa chọn trường giao dịch nào để hiển thị)", SwingConstants.CENTER);
            lblNoCol.setFont(new Font("Segoe UI", Font.ITALIC, 11));
            lblNoCol.setForeground(palette.grayText);
            lblNoCol.setAlignmentX(Component.CENTER_ALIGNMENT);
            pnlPaperContent.add(lblNoCol);
        } else if (chosenTx.isEmpty()) {
            JLabel lblNoTx = new JLabel("(Chưa chọn giao dịch nào để in)", SwingConstants.CENTER);
            lblNoTx.setFont(new Font("Segoe UI", Font.ITALIC, 11));
            lblNoTx.setForeground(palette.grayText);
            lblNoTx.setAlignmentX(Component.CENTER_ALIGNMENT);
            pnlPaperContent.add(lblNoTx);
        } else {
            // Dùng GridBagLayout để mỗi cột co giãn đúng theo độ rộng dữ liệu, không cắt chữ hay tràn ngang
            JPanel pnlTable = new JPanel(new GridBagLayout());
            pnlTable.setBackground(Color.WHITE);
            pnlTable.setAlignmentX(Component.CENTER_ALIGNMENT);
            pnlTable.setMaximumSize(new Dimension(600, Integer.MAX_VALUE));

            GridBagConstraints gbc = new GridBagConstraints();
            gbc.gridy = 0;
            gbc.fill = GridBagConstraints.HORIZONTAL;
            gbc.anchor = GridBagConstraints.WEST;

            for (int c = 0; c < cols.size(); c++) {
                String h = cols.get(c);
                boolean right = "Số tiền".equals(h) || "Số dư sau GD".equals(h);
                JLabel lh = new JLabel(h, right ? SwingConstants.RIGHT : SwingConstants.LEFT);
                lh.setFont(new Font("Segoe UI", Font.BOLD, 10));
                lh.setForeground(palette.darkText);
                gbc.gridx = c;
                gbc.weightx = getPreviewColumnWeight(h);
                gbc.insets = new Insets(2, c == 0 ? 0 : 8, 4, 0);
                pnlTable.add(lh, gbc);
            }

            for (int r = 0; r < chosenTx.size(); r++) {
                Transaction tx = chosenTx.get(r);
                List<String> cells = extractChosenCells(tx);
                gbc.gridy = r + 1;
                for (int c = 0; c < cols.size(); c++) {
                    String h = cols.get(c);
                    String val = cells.get(c);
                    boolean right = "Số tiền".equals(h) || "Số dư sau GD".equals(h);
                    JLabel lv = new JLabel(val, right ? SwingConstants.RIGHT : SwingConstants.LEFT);
                    if ("Số tiền".equals(h)) {
                        lv.setFont(new Font("Consolas", Font.BOLD, 10));
                        lv.setForeground(val.startsWith("+") ? new Color(5, 150, 105) : palette.redBtn);
                    } else if ("Mã GD".equals(h) || "Thời gian".equals(h) || "Số dư sau GD".equals(h)) {
                        lv.setFont(new Font("Consolas", Font.PLAIN, 10));
                        lv.setForeground(palette.darkText);
                    } else {
                        lv.setFont(new Font("Segoe UI", Font.PLAIN, 10));
                        lv.setForeground(palette.darkText);
                    }
                    gbc.gridx = c;
                    gbc.weightx = getPreviewColumnWeight(h);
                    gbc.insets = new Insets(2, c == 0 ? 0 : 8, 2, 0);
                    pnlTable.add(lv, gbc);
                }
            }
            pnlPaperContent.add(pnlTable);
        }

        pnlPaperContent.add(Box.createVerticalStrut(10));
        pnlPaperContent.add(createDottedLine());
        pnlPaperContent.add(Box.createVerticalStrut(8));

        if (chkShowBalance.isSelected()) {
            JLabel lblBal = new JLabel("SỐ DƯ KHẢ DỤNG: " + df.format(account.getBalance()), SwingConstants.CENTER);
            lblBal.setFont(new Font("Segoe UI", Font.BOLD, 13));
            lblBal.setForeground(new Color(5, 150, 105));
            lblBal.setAlignmentX(Component.CENTER_ALIGNMENT);

            JLabel lblFee = new JLabel("PHÍ DỊCH VỤ: 0 VNĐ (MIỄN PHÍ)", SwingConstants.CENTER);
            lblFee.setFont(new Font("Segoe UI", Font.PLAIN, 11));
            lblFee.setForeground(palette.grayText);
            lblFee.setAlignmentX(Component.CENTER_ALIGNMENT);

            pnlPaperContent.add(lblBal);
            pnlPaperContent.add(Box.createVerticalStrut(3));
            pnlPaperContent.add(lblFee);
            pnlPaperContent.add(Box.createVerticalStrut(8));
        }

        JLabel lblBarcode = new JLabel("||| | |||| || |||| ||| ||||| || |||", SwingConstants.CENTER);
        lblBarcode.setFont(new Font("Consolas", Font.BOLD, 17));
        lblBarcode.setForeground(Color.BLACK);
        lblBarcode.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel lblFoot1 = new JLabel("CẢM ƠN QUÝ KHÁCH ĐÃ SỬ DỤNG DỊCH VỤ EPU BANK!", SwingConstants.CENTER);
        lblFoot1.setFont(new Font("Segoe UI", Font.ITALIC, 9));
        lblFoot1.setForeground(palette.grayText);
        lblFoot1.setAlignmentX(Component.CENTER_ALIGNMENT);

        pnlPaperContent.add(lblBarcode);
        pnlPaperContent.add(Box.createVerticalStrut(6));
        pnlPaperContent.add(lblFoot1);

        pnlPaperContent.revalidate();
        pnlPaperContent.repaint();
    }

    private double getPreviewColumnWeight(String header) {
        switch (header) {
            case "Loại giao dịch": return 1.6;
            case "Thời gian": return 1.3;
            case "Số tiền":
            case "Số dư sau GD": return 1.1;
            default: return 0.8;
        }
    }

    private JLabel createDottedLine() {
        JLabel lbl = new JLabel("--------------------------------------------------------------------------------", SwingConstants.CENTER);
        lbl.setFont(new Font("Consolas", Font.PLAIN, 8));
        lbl.setForeground(palette.grayText);
        lbl.setAlignmentX(Component.CENTER_ALIGNMENT);
        return lbl;
    }

    private void addMetaRow(JPanel panel, String title, String value) {
        JLabel lTitle = new JLabel(title);
        lTitle.setFont(new Font("Segoe UI", Font.BOLD, 10));
        lTitle.setForeground(palette.grayText);

        JLabel lVal = new JLabel(value);
        lVal.setFont(new Font("Segoe UI", Font.BOLD, 10));
        lVal.setForeground(palette.darkText);

        panel.add(lTitle);
        panel.add(lVal);
    }

    /**
     * Tạo chuỗi văn bản biên lai theo đúng các trường & giao dịch người dùng đã chọn
     */
    public String buildReceiptText() {
        List<Transaction> chosenTx = getChosenTransactions();
        List<String> cols = getChosenColumnHeaders();

        StringBuilder sb = new StringBuilder();
        sb.append("================================================================================\n");
        sb.append("                   NGAN HANG DIEN LUC - EPU BANK (ATM KIOSK)                    \n");
        sb.append("                        BIEN LAI SAO KÊ GIAO DICH ATM                           \n");
        sb.append("================================================================================\n");
        if (chkShowReceiptMeta.isSelected()) {
            sb.append("Ma bien lai:    ").append(txnCode).append("\n");
            sb.append("Thoi gian in:   ").append(printTime).append("\n");
            sb.append("Tram ATM:       ").append(atmStationName).append("\n");
        }
        if (chkShowAccountInfo.isSelected()) {
            sb.append("Chu tai khoan:  ").append(account.getOwnerName().toUpperCase()).append("\n");
            sb.append("So tai khoan:   ").append(account.getAccountNumber()).append("\n");
        }
        if (chkShowReceiptMeta.isSelected() || chkShowAccountInfo.isSelected()) {
            sb.append("--------------------------------------------------------------------------------\n");
        }

        if (!cols.isEmpty() && !chosenTx.isEmpty()) {
            int[] widths = new int[cols.size()];
            for (int c = 0; c < cols.size(); c++) {
                widths[c] = cols.get(c).length();
            }
            List<List<String>> rows = new ArrayList<>();
            for (Transaction tx : chosenTx) {
                List<String> r = extractChosenCells(tx);
                rows.add(r);
                for (int c = 0; c < cols.size(); c++) {
                    widths[c] = Math.max(widths[c], r.get(c).length());
                }
            }

            appendPaddedRow(sb, cols, widths, cols);
            sb.append("--------------------------------------------------------------------------------\n");
            for (List<String> r : rows) {
                appendPaddedRow(sb, cols, widths, r);
            }
            sb.append("--------------------------------------------------------------------------------\n");
        }

        if (chkShowBalance.isSelected()) {
            sb.append("SO DU KHA DUNG: ").append(df.format(account.getBalance())).append("\n");
            sb.append("PHI DICH VU:    0 VND (MIEN PHI)\n");
            sb.append("--------------------------------------------------------------------------------\n");
        }
        sb.append("CAM ON QUY KHACH DA SU DUNG DICH VU EPU BANK! Tong dai 24/7: 1900 123 456\n");
        sb.append("================================================================================\n");
        return sb.toString();
    }

    private void appendPaddedRow(StringBuilder sb, List<String> cols, int[] widths, List<String> vals) {
        for (int c = 0; c < cols.size(); c++) {
            if (c > 0) sb.append(" | ");
            String h = cols.get(c);
            String v = vals.get(c);
            boolean right = "Số tiền".equals(h) || "Số dư sau GD".equals(h);
            sb.append(String.format("%" + (right ? "" : "-") + widths[c] + "s", v));
        }
        sb.append("\n");
    }

    // Phương thức hỗ trợ kiểm thử tự động các tùy chọn trường/giao dịch
    public void setFieldSelections(boolean meta, boolean accInfo, boolean balance,
                                   boolean txId, boolean time, boolean type,
                                   boolean amount, boolean balAfter, boolean status) {
        chkShowReceiptMeta.setSelected(meta);
        chkShowAccountInfo.setSelected(accInfo);
        chkShowBalance.setSelected(balance);
        chkFieldTxId.setSelected(txId);
        chkFieldTime.setSelected(time);
        chkFieldType.setSelected(type);
        chkFieldAmount.setSelected(amount);
        chkFieldBalanceAfter.setSelected(balAfter);
        chkFieldStatus.setSelected(status);
        rebuildPaperPreview();
    }

    public void setTransactionSelected(int index, boolean selected) {
        if (index >= 0 && index < txCheckBoxes.size()) {
            txCheckBoxes.get(index).setSelected(selected);
            rebuildPaperPreview();
        }
    }

    private void exportToNotepad() {
        List<Transaction> chosenTx = getChosenTransactions();
        List<String> cols = getChosenColumnHeaders();
        if (chosenTx.isEmpty() && !chkShowAccountInfo.isSelected() && !chkShowBalance.isSelected()) {
            JOptionPane.showMessageDialog(this,
                    "Vui lòng chọn ít nhất một giao dịch hoặc thông tin để in biên lai!",
                    "Chưa có nội dung in", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (!chosenTx.isEmpty() && cols.isEmpty() && !chkShowAccountInfo.isSelected() && !chkShowBalance.isSelected()) {
            JOptionPane.showMessageDialog(this,
                    "Vui lòng tích chọn ít nhất một trường thông tin cần in!",
                    "Chưa chọn trường thông tin", JOptionPane.WARNING_MESSAGE);
            return;
        }

        String fileName = "BienLai_ATM_" + account.getAccountNumber() + ".txt";
        File f = new File(fileName);
        try (BufferedWriter bw = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8))) {
            bw.write('\uFEFF'); // UTF-8 BOM để Notepad Windows hiển thị chuẩn tiếng Việt
            bw.write(buildReceiptText());
            JOptionPane.showMessageDialog(this,
                    "Đã xuất " + chosenTx.size() + " giao dịch ra tệp: " + f.getAbsolutePath() + "\nĐang mở Notepad...",
                    "Xuất biên lai thành công", JOptionPane.INFORMATION_MESSAGE);
            new ProcessBuilder("notepad.exe", f.getAbsolutePath()).start();
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this,
                    "Lỗi ghi file: " + ex.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
        }
    }
}
