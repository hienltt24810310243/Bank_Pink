package com.epu.bank.ui;

import com.epu.bank.models.ATMStation;
import com.epu.bank.models.Account;
import com.epu.bank.net.BankSocketServer;
import com.epu.bank.services.ATMNetworkManager;
import com.epu.bank.services.ATMService;
import com.epu.bank.services.EmailOtpService;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * Màn hình Trung tâm Giám sát Mạng lưới ATM
 * Tự động cập nhật thời gian thực trạng thái trực tuyến/ngoại tuyến của toàn bộ trạm ATM
 */
public class NOCServerDashboardFrame extends JFrame {
    private static NOCServerDashboardFrame instance;
    private static boolean adminAuthenticated = false;
    private static String currentAdminId = "";
    private static String currentAdminName = "";
    private static boolean standaloneMode = false;

    private final ATMService atmService = new ATMService();
    private JLabel lblSub;
    private JLabel lblOnlineCount;
    private JLabel lblOfflineCount;
    private JLabel lblMaintCount;
    private JLabel lblClock;
    private DefaultTableModel atmTableModel;
    private JTable tblAtms;
    private JTextArea txtEventLog;
    private Timer refreshTimer;
    private int lastPrintedLogCount = 0;

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            // Ép tất cả Button trong NOC Dashboard hiển thị đúng màu
            UIManager.put("ButtonUI", "javax.swing.plaf.basic.BasicButtonUI");
        } catch (Exception ignored) {}
        standaloneMode = true;
        SwingUtilities.invokeLater(() -> promptStandaloneLoginAndOpen());
    }

    private static void promptStandaloneLoginAndOpen() {
        AdminLoginDialog loginDlg = new AdminLoginDialog(null, new ATMService());
        loginDlg.setVisible(true);
        if (!loginDlg.isAuthenticated()) {
            System.exit(0);
            return;
        }
        setAuthenticatedAdmin(loginDlg.getAdminId(), loginDlg.getAdminDisplayName());
        NOCServerDashboardFrame frame = getInstance();
        frame.updateAdminSubtitle();
        frame.setVisible(true);
    }

    public static synchronized boolean isAdminAuthenticated() {
        return adminAuthenticated;
    }

    public static synchronized void setAuthenticatedAdmin(String adminId, String adminName) {
        adminAuthenticated = true;
        currentAdminId = adminId != null ? adminId : "";
        currentAdminName = adminName != null ? adminName : "";
    }

    public static synchronized void clearAdminSession() {
        adminAuthenticated = false;
        currentAdminId = "";
        currentAdminName = "";
    }

    public static synchronized NOCServerDashboardFrame getInstance() {
        if (instance == null || !instance.isDisplayable()) {
            instance = new NOCServerDashboardFrame();
        }
        return instance;
    }

    public NOCServerDashboardFrame() {
        setTitle("EPU BANK - HỆ THỐNG GIÁM SÁT MẠNG LƯỚI ATM TRUNG TÂM (CENTRAL MONITORING NOC)");
        setSize(1180, 720);
        setMinimumSize(new Dimension(1000, 650));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        getContentPane().setBackground(new Color(255, 247, 250)); // Trắng hồng pastel

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                logoutAdminSession(false);
            }
        });

        initUI();
        updateAdminSubtitle();
        BankSocketServer.startDefaultIfNeeded();
        refreshFromNetwork();
        startAutoRefreshTimer();
    }

    private void initUI() {
        setLayout(new BorderLayout(0, 10));
        ((JPanel)getContentPane()).setBorder(new EmptyBorder(12, 16, 12, 16));

        // 1. Header Top
        JPanel pnlHeader = new JPanel(new BorderLayout());
        pnlHeader.setBackground(new Color(255, 247, 250));

        JPanel pnlTitle = new JPanel(new GridLayout(2, 1, 0, 2));
        pnlTitle.setBackground(new Color(255, 247, 250));
        JLabel lblMain = new JLabel("EPU BANK NOC • TRUNG TÂM GIÁM SÁT MẠNG LƯỚI ATM");
        lblMain.setFont(new Font("Segoe UI", Font.BOLD, 17));
        lblMain.setForeground(new Color(219, 39, 119)); // Hồng đậm điểm nhấn
        lblSub = new JLabel("Hội sở chính Ngân hàng Điện Lực (EPU) • Socket TCP Port 8888 • Đa luồng Multithreading Row-Level Lock");
        lblSub.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblSub.setForeground(new Color(131, 88, 108));
        pnlTitle.add(lblMain);
        pnlTitle.add(lblSub);

        JPanel pnlRight = new JPanel(new GridLayout(2, 1, 0, 4));
        pnlRight.setBackground(new Color(255, 247, 250));
        JLabel lblBadge = new JLabel(" ● SERVER: LISTENING (PORT 8888) ", SwingConstants.RIGHT);
        lblBadge.setFont(new Font("Segoe UI", Font.BOLD, 11));
        lblBadge.setForeground(new Color(219, 39, 119));
        lblBadge.setOpaque(true);
        lblBadge.setBackground(Color.WHITE);
        lblBadge.setBorder(new LineBorder(new Color(249, 168, 212), 1));

        lblClock = new JLabel("", SwingConstants.RIGHT);
        lblClock.setFont(new Font("Consolas", Font.BOLD, 13));
        lblClock.setForeground(new Color(190, 24, 93));

        pnlRight.add(lblBadge);
        pnlRight.add(lblClock);

        pnlHeader.add(pnlTitle, BorderLayout.WEST);
        pnlHeader.add(pnlRight, BorderLayout.EAST);
        add(pnlHeader, BorderLayout.NORTH);

        // 2. Middle Content (Cards + Actions + Table + Log)
        JPanel pnlBody = new JPanel();
        pnlBody.setLayout(new BoxLayout(pnlBody, BoxLayout.Y_AXIS));
        pnlBody.setBackground(new Color(255, 247, 250));

        // 2.1. 4 Metric Cards
        JPanel pnlCards = new JPanel(new GridLayout(1, 4, 14, 0));
        pnlCards.setBackground(new Color(255, 247, 250));
        pnlCards.setMaximumSize(new Dimension(Integer.MAX_VALUE, 78));

        pnlCards.add(createCard("TỔNG SỐ TRẠM ATM", "3 TRẠM", Color.WHITE, new Color(219, 39, 119)));
        lblOnlineCount = new JLabel("0 ONLINE", SwingConstants.CENTER);
        pnlCards.add(createCardCustom("ĐANG HOẠT ĐỘNG (ONLINE)", lblOnlineCount, new Color(255, 232, 242), new Color(5, 150, 105)));
        lblOfflineCount = new JLabel("3 OFFLINE", SwingConstants.CENTER);
        pnlCards.add(createCardCustom("MẤT KẾT NỐI (OFFLINE)", lblOfflineCount, new Color(255, 240, 245), new Color(225, 29, 72)));
        lblMaintCount = new JLabel("0 BẢO TRÌ", SwingConstants.CENTER);
        pnlCards.add(createCardCustom("ĐANG BẢO TRÌ", lblMaintCount, Color.WHITE, new Color(217, 119, 6)));

        pnlBody.add(pnlCards);
        pnlBody.add(Box.createVerticalStrut(12));

        // Action Buttons (Sử dụng paintComponent + BasicButtonUI để luôn hiển thị màu chuẩn 100%)
        JPanel pnlActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        pnlActions.setBackground(new Color(255, 247, 250));
        pnlActions.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));

        JButton btnMaint = createActionButton("● Đặt Chế độ Bảo trì", new Color(244, 114, 182), new Color(236, 72, 153));
        btnMaint.addActionListener(e -> setAtmMaintenance());

        JButton btnOnline = createActionButton("● Kích hoạt Hoạt động", new Color(236, 72, 153), new Color(219, 39, 119));
        btnOnline.addActionListener(e -> setAtmOnline());

        JButton btnAddCash = createActionButton("+ Nạp quỹ tiền mặt", new Color(219, 39, 119), new Color(190, 24, 93));
        btnAddCash.addActionListener(e -> addCashToSelected());

        JButton btnUnlock = createActionButton("Bảo mật Thẻ / Email", new Color(190, 24, 93), new Color(157, 23, 77));
        btnUnlock.addActionListener(e -> openUnlockAccountDialog());

        JButton btnRefresh = createActionButton("► Làm mới danh sách", new Color(157, 23, 77), new Color(131, 24, 67));
        btnRefresh.addActionListener(e -> {
            ATMNetworkManager.logCustomEvent("[QUẢN TRỊ] Đã làm mới và đồng bộ dữ liệu mạng lưới các trạm ATM.");
            refreshFromNetwork();
        });

        JButton btnLogoutNoc = createActionButton("Đăng xuất NOC", new Color(244, 63, 94), new Color(225, 29, 72));
        btnLogoutNoc.addActionListener(e -> logoutAdminSession(true));

        pnlActions.add(btnMaint);
        pnlActions.add(btnOnline);
        pnlActions.add(btnAddCash);
        pnlActions.add(btnUnlock);
        pnlActions.add(btnRefresh);
        pnlActions.add(btnLogoutNoc);

        pnlBody.add(pnlActions);
        pnlBody.add(Box.createVerticalStrut(10));

        // 2.3. ATM Stations JTable
        String[] cols = {
                "Mã ATM", "Tên Trạm ATM", "Vị Trí Đặt Máy", "Trạng Thái Kết Nối",
                "Địa Chỉ IP", "Nhịp Tim (Heartbeat)", "Quỹ Tiền Mặt", "Số Lệnh GD"
        };
        atmTableModel = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
        };
        tblAtms = new JTable(atmTableModel);
        tblAtms.setRowHeight(32);
        tblAtms.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        tblAtms.setBackground(Color.WHITE);
        tblAtms.setForeground(new Color(80, 7, 36));
        tblAtms.setSelectionBackground(new Color(255, 224, 236));
        tblAtms.setSelectionForeground(new Color(80, 7, 36));
        tblAtms.setGridColor(new Color(252, 231, 243));
        tblAtms.setShowGrid(true);

        tblAtms.getTableHeader().setBackground(new Color(255, 232, 242));
        tblAtms.getTableHeader().setForeground(new Color(190, 24, 93));
        tblAtms.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 11));
        tblAtms.getTableHeader().setPreferredSize(new Dimension(100, 32));
        ((DefaultTableCellRenderer) tblAtms.getTableHeader().getDefaultRenderer()).setHorizontalAlignment(SwingConstants.CENTER);

        DefaultTableCellRenderer centerRender = new DefaultTableCellRenderer();
        centerRender.setHorizontalAlignment(SwingConstants.CENTER);
        tblAtms.getColumnModel().getColumn(0).setCellRenderer(centerRender);
        tblAtms.getColumnModel().getColumn(1).setCellRenderer(centerRender);
        tblAtms.getColumnModel().getColumn(2).setCellRenderer(centerRender);
        tblAtms.getColumnModel().getColumn(4).setCellRenderer(centerRender);
        tblAtms.getColumnModel().getColumn(5).setCellRenderer(centerRender);
        tblAtms.getColumnModel().getColumn(6).setCellRenderer(centerRender);
        tblAtms.getColumnModel().getColumn(7).setCellRenderer(centerRender);

        // Renderer đặc biệt cho Cột Trạng Thái (Màu xanh khi online, đỏ khi offline, cam khi bảo trì)
        tblAtms.getColumnModel().getColumn(3).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value,
                                                           boolean isSelected, boolean hasFocus, int row, int column) {
                JLabel c = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                c.setHorizontalAlignment(SwingConstants.CENTER);
                c.setFont(new Font("Segoe UI", Font.BOLD, 11));
                String val = value != null ? value.toString() : "";
                if (val.contains("hoạt động")) {
                    c.setForeground(new Color(5, 150, 105)); // Green
                } else if (val.contains("bảo trì")) {
                    c.setForeground(new Color(217, 119, 6)); // Amber
                } else {
                    c.setForeground(new Color(225, 29, 72)); // Rose Red
                }
                if (!isSelected) {
                    c.setBackground(Color.WHITE);
                }
                return c;
            }
        });

        JScrollPane scrollTable = new JScrollPane(tblAtms);
        scrollTable.getViewport().setBackground(Color.WHITE);
        scrollTable.setBorder(new LineBorder(new Color(249, 168, 212), 1));
        scrollTable.setPreferredSize(new Dimension(1100, 180));
        pnlBody.add(scrollTable);
        pnlBody.add(Box.createVerticalStrut(10));

        // 2.4. Live Event Log Box
        JLabel lblLogTitle = new JLabel("● NHẬT KÝ SỰ KIỆN MẠNG LƯỚI THỜI GIAN THỰC (LIVE NETWORK EVENT LOG)", SwingConstants.CENTER);
        lblLogTitle.setFont(new Font("Segoe UI", Font.BOLD, 11));
        lblLogTitle.setForeground(new Color(190, 24, 93));
        lblLogTitle.setAlignmentX(Component.CENTER_ALIGNMENT);
        pnlBody.add(lblLogTitle);
        pnlBody.add(Box.createVerticalStrut(4));

        txtEventLog = new JTextArea(8, 50);
        txtEventLog.setEditable(false);
        txtEventLog.setBackground(Color.WHITE);
        txtEventLog.setForeground(new Color(131, 24, 67)); // Dark Rose terminal text
        txtEventLog.setFont(new Font("Consolas", Font.PLAIN, 11));
        txtEventLog.setMargin(new Insets(6, 8, 6, 8));

        JScrollPane scrollLog = new JScrollPane(txtEventLog);
        scrollLog.setBorder(new LineBorder(new Color(249, 168, 212), 1));
        pnlBody.add(scrollLog);

        add(pnlBody, BorderLayout.CENTER);
    }

    private JPanel createCard(String title, String value, Color bg, Color fg) {
        JLabel valLabel = new JLabel(value, SwingConstants.CENTER);
        return createCardCustom(title, valLabel, bg, fg);
    }

    private JPanel createCardCustom(String title, JLabel valLabel, Color bg, Color fg) {
        JPanel card = new JPanel(new BorderLayout());
        card.setBackground(bg);
        card.setBorder(new LineBorder(new Color(249, 168, 212), 1));
        card.setPreferredSize(new Dimension(240, 70));

        JLabel lTitle = new JLabel(title, SwingConstants.CENTER);
        lTitle.setFont(new Font("Segoe UI", Font.BOLD, 10));
        lTitle.setForeground(new Color(131, 88, 108));
        lTitle.setBorder(new EmptyBorder(6, 4, 2, 4));

        valLabel.setFont(new Font("Segoe UI", Font.BOLD, 16));
        valLabel.setForeground(fg);

        card.add(lTitle, BorderLayout.NORTH);
        card.add(valLabel, BorderLayout.CENTER);
        return card;
    }

    private JButton createActionButton(String text, Color bg, Color hoverBg) {
        JButton btn = new JButton(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                if (getModel().isPressed()) {
                    g2.setColor(bg.darker());
                } else if (getModel().isRollover()) {
                    g2.setColor(hoverBg);
                } else {
                    g2.setColor(bg);
                }
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 6, 6);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        btn.setUI(new BasicButtonUI());
        btn.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btn.setBackground(bg);
        btn.setForeground(Color.WHITE);
        btn.setContentAreaFilled(false);
        btn.setFocusPainted(false);
        btn.setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 16));
        btn.setCursor(new Cursor(Cursor.HAND_CURSOR));
        return btn;
    }

    private void startAutoRefreshTimer() {
        refreshTimer = new Timer(1000, e -> {
            SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy HH:mm:ss");
            lblClock.setText(sdf.format(new Date()));
            refreshFromNetwork();
        });
        refreshTimer.start();
    }

    /**
     * Đồng bộ thời gian thực từ ATMNetworkManager
     */
    public synchronized void refreshFromNetwork() {
        Map<String, ATMStation> stations = ATMNetworkManager.getAllStations();
        int selectedRow = tblAtms.getSelectedRow();

        atmTableModel.setRowCount(0);
        int online = 0, offline = 0, maint = 0;
        long now = System.currentTimeMillis();

        for (ATMStation st : stations.values()) {
            String statusText;
            String hbText;
            String ip = st.getIpAddress();

            if ("MAINTENANCE".equalsIgnoreCase(st.getStatus())) {
                statusText = "● Đang bảo trì";
                hbText = "Bảo trì";
                maint++;
            } else if (st.isOnline(ATMNetworkManager.TIMEOUT_MS)) {
                statusText = "● Đang hoạt động";
                long age = (now - st.getLastHeartbeat()) / 1000;
                hbText = age <= 1 ? "Vừa xong" : age + "s trước";
                online++;
            } else {
                statusText = "● Mất kết nối";
                hbText = "Chưa kết nối";
                ip = "--";
                offline++;
            }

            atmTableModel.addRow(new Object[]{
                    st.getStationId(),
                    st.getName(),
                    st.getLocation(),
                    statusText,
                    ip,
                    hbText,
                    st.getFormattedCashVault(),
                    st.getTransactionCount()
            });
        }

        if (selectedRow >= 0 && selectedRow < atmTableModel.getRowCount()) {
            tblAtms.setRowSelectionInterval(selectedRow, selectedRow);
        }

        lblOnlineCount.setText(online + " ONLINE");
        lblOfflineCount.setText(offline + " OFFLINE");
        lblMaintCount.setText(maint + " BẢO TRÌ");

        // Đọc các dòng log mới
        List<String> logs = ATMNetworkManager.getAllLogs();
        if (logs.size() > lastPrintedLogCount) {
            for (int i = lastPrintedLogCount; i < logs.size(); i++) {
                txtEventLog.append(logs.get(i) + "\n");
            }
            lastPrintedLogCount = logs.size();
            txtEventLog.setCaretPosition(txtEventLog.getDocument().getLength());
        }
    }

    public void logEvent(String msg) {
        ATMNetworkManager.logCustomEvent(msg);
        refreshFromNetwork();
    }

    /**
     * Hộp thoại Đặt Chế độ Bảo trì cho cây ATM
     */
    /**
     * Hộp thoại Đặt Chế độ Bảo trì cho cây ATM
     */
    private void setAtmMaintenance() {
        JDialog dlg = new JDialog(this, "ĐẶT CHẾ ĐỘ BẢO TRÌ CÂY ATM", true);
        dlg.setSize(480, 260);
        dlg.setLocationRelativeTo(this);
        dlg.setResizable(false);
        dlg.getContentPane().setBackground(new Color(255, 247, 250));
        dlg.setLayout(new BorderLayout());

        JPanel pnlContent = new JPanel();
        pnlContent.setLayout(new BoxLayout(pnlContent, BoxLayout.Y_AXIS));
        pnlContent.setBackground(new Color(255, 247, 250));
        pnlContent.setBorder(BorderFactory.createEmptyBorder(25, 30, 20, 30));

        DefaultListCellRenderer centerComboRenderer = new DefaultListCellRenderer();
        centerComboRenderer.setHorizontalAlignment(SwingConstants.CENTER);

        JLabel lblAtm = new JLabel("Chọn Cây ATM muốn chuyển sang BẢO TRÌ:");
        lblAtm.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblAtm.setForeground(new Color(80, 7, 36));
        lblAtm.setAlignmentX(Component.CENTER_ALIGNMENT);

        String[] atmList = {
                "ATM01 - ATM ĐH Điện Lực (EPU)",
                "ATM02 - ATM Chi nhánh Đống Đa",
                "ATM03 - ATM Chi nhánh Hà Đông"
        };
        JComboBox<String> cboAtm = new JComboBox<>(atmList);
        cboAtm.setFont(new Font("Segoe UI", Font.BOLD, 12));
        cboAtm.setBackground(Color.WHITE);
        cboAtm.setForeground(new Color(251, 191, 36)); // Màu vàng hổ phách cảnh báo
        cboAtm.setRenderer(centerComboRenderer);
        cboAtm.setPreferredSize(new Dimension(380, 36));
        cboAtm.setMaximumSize(new Dimension(380, 36));
        cboAtm.setAlignmentX(Component.CENTER_ALIGNMENT);

        int curRow = tblAtms.getSelectedRow();
        if (curRow >= 0 && curRow < cboAtm.getItemCount()) {
            cboAtm.setSelectedIndex(curRow);
        }

        JPanel pnlBtns = new JPanel(new FlowLayout(FlowLayout.CENTER, 16, 0));
        pnlBtns.setBackground(new Color(255, 247, 250));
        pnlBtns.setAlignmentX(Component.CENTER_ALIGNMENT);

        JButton btnConfirm = new JButton("● Xác nhận Bảo trì");
        btnConfirm.setUI(new javax.swing.plaf.basic.BasicButtonUI());
        btnConfirm.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnConfirm.setBackground(new Color(217, 119, 6)); // Màu cam bảo trì
        btnConfirm.setForeground(Color.WHITE);
        btnConfirm.setFocusPainted(false);
        btnConfirm.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnConfirm.setPreferredSize(new Dimension(175, 38));
        btnConfirm.addActionListener(e -> {
            String selectedAtm = (String) cboAtm.getSelectedItem();
            String atmId = "ATM01";
            if (selectedAtm != null && selectedAtm.contains("ATM02")) atmId = "ATM02";
            else if (selectedAtm != null && selectedAtm.contains("ATM03")) atmId = "ATM03";

            // KIỂM TRA TRẠNG THÁI TRƯỚC KHI BẢO TRÌ
            com.epu.bank.models.ATMStation st = ATMNetworkManager.getAllStations().get(atmId);
            if (st != null && "MAINTENANCE".equalsIgnoreCase(st.getStatus())) {
                JOptionPane.showMessageDialog(dlg,
                        "Trạm [" + atmId + "] hiện ĐÃ ĐANG Ở CHẾ ĐỘ BẢO TRÌ rồi!\nKhông cần thực hiện lại thao tác này.",
                        "Thông báo Đang bảo trì", JOptionPane.INFORMATION_MESSAGE);
                return;
            }

            ATMNetworkManager.setStationMaintenance(atmId);
            refreshFromNetwork();
            dlg.dispose();
            JOptionPane.showMessageDialog(this,
                    "Đã chuyển trạm [" + atmId + "] sang chế độ BẢO TRÌ thành công!\nCây ATM sẽ tạm dừng phục vụ các giao dịch.",
                    "Thông báo Bảo trì", JOptionPane.INFORMATION_MESSAGE);
        });

        JButton btnCancel = new JButton("Hủy bỏ");
        btnCancel.setUI(new javax.swing.plaf.basic.BasicButtonUI());
        btnCancel.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnCancel.setBackground(new Color(244, 114, 182));
        btnCancel.setForeground(Color.WHITE);
        btnCancel.setFocusPainted(false);
        btnCancel.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnCancel.setPreferredSize(new Dimension(130, 38));
        btnCancel.addActionListener(e -> dlg.dispose());

        pnlBtns.add(btnConfirm);
        pnlBtns.add(btnCancel);

        pnlContent.add(lblAtm);
        pnlContent.add(Box.createVerticalStrut(10));
        pnlContent.add(cboAtm);
        pnlContent.add(Box.createVerticalStrut(24));
        pnlContent.add(pnlBtns);

        dlg.add(pnlContent, BorderLayout.CENTER);
        dlg.setVisible(true);
    }

    /**
     * Hộp thoại Kích hoạt Hoạt động lại cho cây ATM
     */
    private void setAtmOnline() {
        JDialog dlg = new JDialog(this, "KÍCH HOẠT HOẠT ĐỘNG CÂY ATM", true);
        dlg.setSize(480, 260);
        dlg.setLocationRelativeTo(this);
        dlg.setResizable(false);
        dlg.getContentPane().setBackground(new Color(255, 247, 250));
        dlg.setLayout(new BorderLayout());

        JPanel pnlContent = new JPanel();
        pnlContent.setLayout(new BoxLayout(pnlContent, BoxLayout.Y_AXIS));
        pnlContent.setBackground(new Color(255, 247, 250));
        pnlContent.setBorder(BorderFactory.createEmptyBorder(25, 30, 20, 30));

        DefaultListCellRenderer centerComboRenderer = new DefaultListCellRenderer();
        centerComboRenderer.setHorizontalAlignment(SwingConstants.CENTER);

        JLabel lblAtm = new JLabel("Chọn Cây ATM muốn kích hoạt HOẠT ĐỘNG:");
        lblAtm.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblAtm.setForeground(new Color(80, 7, 36));
        lblAtm.setAlignmentX(Component.CENTER_ALIGNMENT);

        String[] atmList = {
                "ATM01 - ATM ĐH Điện Lực (EPU)",
                "ATM02 - ATM Chi nhánh Đống Đa",
                "ATM03 - ATM Chi nhánh Hà Đông"
        };
        JComboBox<String> cboAtm = new JComboBox<>(atmList);
        cboAtm.setFont(new Font("Segoe UI", Font.BOLD, 12));
        cboAtm.setBackground(Color.WHITE);
        cboAtm.setForeground(new Color(52, 211, 153)); // Màu xanh lục hoạt động
        cboAtm.setRenderer(centerComboRenderer);
        cboAtm.setPreferredSize(new Dimension(380, 36));
        cboAtm.setMaximumSize(new Dimension(380, 36));
        cboAtm.setAlignmentX(Component.CENTER_ALIGNMENT);

        int curRow = tblAtms.getSelectedRow();
        if (curRow >= 0 && curRow < cboAtm.getItemCount()) {
            cboAtm.setSelectedIndex(curRow);
        }

        JPanel pnlBtns = new JPanel(new FlowLayout(FlowLayout.CENTER, 16, 0));
        pnlBtns.setBackground(new Color(255, 247, 250));
        pnlBtns.setAlignmentX(Component.CENTER_ALIGNMENT);

        JButton btnConfirm = new JButton("● Kích hoạt Online");
        btnConfirm.setUI(new javax.swing.plaf.basic.BasicButtonUI());
        btnConfirm.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnConfirm.setBackground(new Color(5, 150, 105)); // Màu xanh lá online
        btnConfirm.setForeground(Color.WHITE);
        btnConfirm.setFocusPainted(false);
        btnConfirm.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnConfirm.setPreferredSize(new Dimension(175, 38));
        btnConfirm.addActionListener(e -> {
            String selectedAtm = (String) cboAtm.getSelectedItem();
            String atmId = "ATM01";
            if (selectedAtm != null && selectedAtm.contains("ATM02")) atmId = "ATM02";
            else if (selectedAtm != null && selectedAtm.contains("ATM03")) atmId = "ATM03";

            // KIỂM TRA TRẠNG THÁI HIỆN TẠI CỦA CÂY ATM
            com.epu.bank.models.ATMStation st = ATMNetworkManager.getAllStations().get(atmId);
            if (st != null) {
                // Nếu cây ATM KHÔNG ở chế độ bảo trì:
                if (!"MAINTENANCE".equalsIgnoreCase(st.getStatus())) {
                    if (st.isOnline(ATMNetworkManager.TIMEOUT_MS)) {
                        JOptionPane.showMessageDialog(dlg,
                                "Trạm [" + atmId + "] hiện ĐÃ ĐANG HOẠT ĐỘNG bình thường (ONLINE)!\nCây máy không bị bảo trì nên không cần kích hoạt lại.",
                                "Thông báo Trạm đang Online", JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        JOptionPane.showMessageDialog(dlg,
                                "Trạm [" + atmId + "] hiện đang MẤT KẾT NỐI (OFFLINE) do chưa bật máy.\nVui lòng khởi động cây ATM từ MainApp để kết nối vào hệ thống!",
                                "Thông báo Trạm Offline", JOptionPane.WARNING_MESSAGE);
                    }
                    return; // Dừng lại, không thực hiện kích hoạt
                }
            }

            // Nếu đúng là đang bảo trì -> Mở khóa và đưa về ONLINE
            ATMNetworkManager.setStationOnline(atmId);
            refreshFromNetwork();
            dlg.dispose();
            JOptionPane.showMessageDialog(this,
                    "Đã mở khóa bảo trì! Kích hoạt trạm [" + atmId + "] trở lại trạng thái HOẠT ĐỘNG (ONLINE) thành công!",
                    "Kích hoạt thành công", JOptionPane.INFORMATION_MESSAGE);
        });

        JButton btnCancel = new JButton("Hủy bỏ");
        btnCancel.setUI(new javax.swing.plaf.basic.BasicButtonUI());
        btnCancel.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnCancel.setBackground(new Color(244, 114, 182));
        btnCancel.setForeground(Color.WHITE);
        btnCancel.setFocusPainted(false);
        btnCancel.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnCancel.setPreferredSize(new Dimension(130, 38));
        btnCancel.addActionListener(e -> dlg.dispose());

        pnlBtns.add(btnConfirm);
        pnlBtns.add(btnCancel);

        pnlContent.add(lblAtm);
        pnlContent.add(Box.createVerticalStrut(10));
        pnlContent.add(cboAtm);
        pnlContent.add(Box.createVerticalStrut(24));
        pnlContent.add(pnlBtns);

        dlg.add(pnlContent, BorderLayout.CENTER);
        dlg.setVisible(true);
    }

    private void addCashToSelected() {
        // Tạo hộp thoại chọn trạm và số tiền nạp quỹ
        JDialog dlg = new JDialog(this, "NẠP TIỀN QUỸ VÀO KHAY MÁY ATM", true);
        dlg.setSize(480, 320);
        dlg.setLocationRelativeTo(this);
        dlg.setResizable(false);
        dlg.getContentPane().setBackground(new Color(255, 247, 250)); // Nền màu tối Dark Blue
        dlg.setLayout(new BorderLayout());

        JPanel pnlContent = new JPanel();
        pnlContent.setLayout(new BoxLayout(pnlContent, BoxLayout.Y_AXIS));
        pnlContent.setBackground(new Color(255, 247, 250));
        pnlContent.setBorder(BorderFactory.createEmptyBorder(20, 30, 20, 30));

        // Renderer để căn giữa chữ bên trong các ComboBox
        DefaultListCellRenderer centerComboRenderer = new DefaultListCellRenderer();
        centerComboRenderer.setHorizontalAlignment(SwingConstants.CENTER);

        // 1. Nhãn & Hộp chọn cây ATM xổ xuống (Căn giữa)
        JLabel lblAtm = new JLabel("Chọn Cây ATM cần nạp tiền:");
        lblAtm.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblAtm.setForeground(new Color(80, 7, 36));
        lblAtm.setAlignmentX(Component.CENTER_ALIGNMENT);

        String[] atmList = {
                "ATM01 - ATM ĐH Điện Lực (EPU)",
                "ATM02 - ATM Chi nhánh Đống Đa",
                "ATM03 - ATM Chi nhánh Hà Đông"
        };
        JComboBox<String> cboAtm = new JComboBox<>(atmList);
        cboAtm.setFont(new Font("Segoe UI", Font.BOLD, 12));
        cboAtm.setBackground(Color.WHITE);
        cboAtm.setForeground(new Color(103, 232, 249));
        cboAtm.setRenderer(centerComboRenderer);
        cboAtm.setPreferredSize(new Dimension(380, 36));
        cboAtm.setMaximumSize(new Dimension(380, 36));
        cboAtm.setAlignmentX(Component.CENTER_ALIGNMENT);

        // Mặc định chọn theo dòng bạn đang chọn trên bảng (nếu có)
        int curRow = tblAtms.getSelectedRow();
        if (curRow >= 0 && curRow < cboAtm.getItemCount()) {
            cboAtm.setSelectedIndex(curRow);
        }

        // 2. Nhãn & Hộp chọn số tiền nạp (Căn giữa)
        JLabel lblAmount = new JLabel("Chọn Số tiền nạp vào khay máy:");
        lblAmount.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblAmount.setForeground(new Color(80, 7, 36));
        lblAmount.setAlignmentX(Component.CENTER_ALIGNMENT);

        String[] amountList = {
                "20,000,000 VNĐ  (+20 Triệu)",
                "50,000,000 VNĐ  (+50 Triệu)",
                "100,000,000 VNĐ  (+100 Triệu)",
                "200,000,000 VNĐ  (+200 Triệu)"
        };
        JComboBox<String> cboAmount = new JComboBox<>(amountList);
        cboAmount.setFont(new Font("Segoe UI", Font.BOLD, 12));
        cboAmount.setBackground(Color.WHITE);
        cboAmount.setForeground(new Color(52, 211, 153));
        cboAmount.setRenderer(centerComboRenderer);
        cboAmount.setPreferredSize(new Dimension(380, 36));
        cboAmount.setMaximumSize(new Dimension(380, 36));
        cboAmount.setAlignmentX(Component.CENTER_ALIGNMENT);
        cboAmount.setSelectedIndex(1); // Mặc định chọn 50 Triệu

        pnlContent.add(lblAtm);
        pnlContent.add(Box.createVerticalStrut(8));
        pnlContent.add(cboAtm);
        pnlContent.add(Box.createVerticalStrut(16));
        pnlContent.add(lblAmount);
        pnlContent.add(Box.createVerticalStrut(8));
        pnlContent.add(cboAmount);

        // 3. Hai nút bấm: Xác nhận nạp & Hủy bỏ (Thêm BasicButtonUI để hiện màu chuẩn)
        JPanel pnlBtns = new JPanel(new FlowLayout(FlowLayout.CENTER, 16, 0));
        pnlBtns.setBackground(new Color(255, 247, 250));
        pnlBtns.setAlignmentX(Component.CENTER_ALIGNMENT);

        JButton btnConfirm = new JButton("+ Xác nhận Nạp tiền");
        btnConfirm.setUI(new javax.swing.plaf.basic.BasicButtonUI());
        btnConfirm.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnConfirm.setBackground(new Color(16, 185, 129)); // Màu xanh lục Emerald
        btnConfirm.setForeground(Color.WHITE);
        btnConfirm.setFocusPainted(false);
        btnConfirm.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnConfirm.setPreferredSize(new Dimension(175, 38));
        btnConfirm.addActionListener(e -> {
            String selectedAtm = (String) cboAtm.getSelectedItem();
            String atmId = "ATM01";
            if (selectedAtm != null && selectedAtm.contains("ATM02")) atmId = "ATM02";
            else if (selectedAtm != null && selectedAtm.contains("ATM03")) atmId = "ATM03";

            int amtIdx = cboAmount.getSelectedIndex();
            double amount = 50000000.0;
            if (amtIdx == 0) amount = 20000000.0;
            else if (amtIdx == 1) amount = 50000000.0;
            else if (amtIdx == 2) amount = 100000000.0;
            else if (amtIdx == 3) amount = 200000000.0;

            // Thực hiện nạp tiền và cập nhật bảng
            ATMNetworkManager.addCash(atmId, amount);
            refreshFromNetwork();
            dlg.dispose(); // Đóng hộp thoại
            JOptionPane.showMessageDialog(this,
                    "Đã tiếp quỹ thành công cho trạm [" + atmId + "]!\nSố tiền: +" + String.format("%,.0f", amount) + " VNĐ",
                    "Tiếp quỹ thành công", JOptionPane.INFORMATION_MESSAGE);
        });

        JButton btnCancel = new JButton("Hủy bỏ");
        btnCancel.setUI(new javax.swing.plaf.basic.BasicButtonUI());
        btnCancel.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnCancel.setBackground(new Color(244, 114, 182)); // Màu xám Slate
        btnCancel.setForeground(Color.WHITE);
        btnCancel.setFocusPainted(false);
        btnCancel.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnCancel.setPreferredSize(new Dimension(130, 38));
        btnCancel.addActionListener(e -> dlg.dispose()); // Đóng hộp thoại khi hủy

        pnlBtns.add(btnConfirm);
        pnlBtns.add(btnCancel);

        pnlContent.add(Box.createVerticalStrut(22));
        pnlContent.add(pnlBtns);

        dlg.add(pnlContent, BorderLayout.CENTER);
        dlg.setVisible(true);
    }

    /**
     * Hộp thoại Quản lý Bảo mật Thẻ (Khóa khẩn cấp / Mở khóa / Đổi Email OTP) & Cấu hình Gmail SMTP
     */
    private void openUnlockAccountDialog() {
        List<Account> allAccounts = atmService.getAllAccounts();
        List<String> lockedAdmins = atmService.getLockedAdminIds();

        java.util.List<String> items = new java.util.ArrayList<>();
        java.util.List<String> keys = new java.util.ArrayList<>();
        java.util.List<String> emails = new java.util.ArrayList<>();
        java.util.List<Boolean> isAdminFlags = new java.util.ArrayList<>();

        for (Account acc : allAccounts) {
            String status = acc.isLocked()
                    ? "ĐANG BỊ KHÓA"
                    : (acc.getFailedAttempts() > 0 ? "Hoạt động (sai " + acc.getFailedAttempts() + " lần)" : "Hoạt động");
            items.add("STK " + acc.getAccountNumber() + " - " + acc.getOwnerName() + " [" + status + "]");
            keys.add(acc.getAccountNumber());
            emails.add(acc.getEmail());
            isAdminFlags.add(false);
        }
        for (String adm : lockedAdmins) {
            items.add("ADMIN " + adm + " [ĐANG BỊ KHÓA]");
            keys.add(adm);
            emails.add("");
            isAdminFlags.add(true);
        }

        if (items.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Không có tài khoản nào trong hệ thống.", "Thông báo", JOptionPane.INFORMATION_MESSAGE);
            return;
        }

        JDialog dlg = new JDialog(this, "QUẢN LÝ BẢO MẬT THẺ & EMAIL OTP", true);
        dlg.setSize(610, 420);
        dlg.setLocationRelativeTo(this);
        dlg.setResizable(false);
        dlg.getContentPane().setBackground(new Color(255, 247, 250));
        dlg.setLayout(new BorderLayout());

        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(new Font("Segoe UI", Font.BOLD, 12));

        // Tab 1: Khóa khẩn cấp / Mở khóa thẻ & Cập nhật Email OTP
        JPanel pnlAccTab = new JPanel();
        pnlAccTab.setLayout(new BoxLayout(pnlAccTab, BoxLayout.Y_AXIS));
        pnlAccTab.setBackground(new Color(255, 247, 250));
        pnlAccTab.setBorder(BorderFactory.createEmptyBorder(16, 24, 16, 24));

        JLabel lbl = new JLabel("Chọn thẻ chủ thẻ hoặc tài khoản quản trị:");
        lbl.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lbl.setForeground(new Color(80, 7, 36));
        lbl.setAlignmentX(Component.LEFT_ALIGNMENT);

        JComboBox<String> cbo = new JComboBox<>(items.toArray(new String[0]));
        cbo.setFont(new Font("Segoe UI", Font.BOLD, 12));
        cbo.setBackground(Color.WHITE);
        cbo.setForeground(new Color(80, 7, 36));
        cbo.setMaximumSize(new Dimension(520, 36));
        cbo.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel lblEmail = new JLabel("Email nhận mã OTP (2FA) của chủ thẻ:");
        lblEmail.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblEmail.setForeground(new Color(80, 7, 36));
        lblEmail.setAlignmentX(Component.LEFT_ALIGNMENT);

        JTextField txtEmail = new JTextField(emails.get(0));
        txtEmail.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        txtEmail.setMaximumSize(new Dimension(520, 34));
        txtEmail.setAlignmentX(Component.LEFT_ALIGNMENT);

        cbo.addActionListener(e -> {
            int i = cbo.getSelectedIndex();
            if (i >= 0) {
                boolean adm = isAdminFlags.get(i);
                txtEmail.setEnabled(!adm);
                txtEmail.setText(adm ? "(Tài khoản Admin NOC)" : emails.get(i));
            }
        });

        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).contains("ĐANG BỊ KHÓA")) {
                cbo.setSelectedIndex(i);
                break;
            }
        }

        JPanel pnlBtns = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0));
        pnlBtns.setBackground(new Color(255, 247, 250));
        pnlBtns.setAlignmentX(Component.LEFT_ALIGNMENT);

        JButton btnUnlock = createActionButton("Mở khóa thẻ", new Color(5, 150, 105), new Color(4, 120, 87));
        btnUnlock.addActionListener(e -> {
            int idx = cbo.getSelectedIndex();
            if (idx < 0) return;
            String targetKey = keys.get(idx);
            boolean isAdmin = isAdminFlags.get(idx);
            boolean unlocked = isAdmin ? atmService.unlockAdmin(targetKey) : atmService.unlockAccount(targetKey);
            if (!unlocked) {
                JOptionPane.showMessageDialog(dlg, "Tài khoản [" + targetKey + "] đang hoạt động bình thường.", "Thông báo", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            String actor = adminAuthenticated && !currentAdminId.isEmpty() ? currentAdminId : "NOC_ADMIN";
            ATMNetworkManager.logCustomEvent("[QUẢN TRỊ] " + actor + " đã mở khóa [" + targetKey + "], đặt lại số lần sai về 0.");
            refreshFromNetwork();
            dlg.dispose();
            JOptionPane.showMessageDialog(this, "Đã mở khóa thành công [" + targetKey + "]!", "Thành công", JOptionPane.INFORMATION_MESSAGE);
        });

        JButton btnFreeze = createActionButton("Khóa khẩn cấp", new Color(225, 29, 72), new Color(190, 18, 60));
        btnFreeze.addActionListener(e -> {
            int idx = cbo.getSelectedIndex();
            if (idx < 0 || isAdminFlags.get(idx)) {
                JOptionPane.showMessageDialog(dlg, "Chỉ áp dụng khóa khẩn cấp cho thẻ chủ thẻ!", "Thông báo", JOptionPane.WARNING_MESSAGE);
                return;
            }
            String targetKey = keys.get(idx);
            atmService.lockAccountEmergency(targetKey);
            String actor = adminAuthenticated && !currentAdminId.isEmpty() ? currentAdminId : "NOC_ADMIN";
            ATMNetworkManager.logCustomEvent("[KHÓA KHẨN CẤP] " + actor + " đã khóa thẻ [" + targetKey + "] và thu hồi toàn bộ phiên đang chạy!");
            refreshFromNetwork();
            dlg.dispose();
            JOptionPane.showMessageDialog(this, "Đã KHÓA KHẨN CẤP thẻ [" + targetKey + "] và thu hồi phiên đăng nhập!", "Đã khóa thẻ", JOptionPane.WARNING_MESSAGE);
        });

        JButton btnSaveEmail = createActionButton("Lưu Email OTP", new Color(219, 39, 119), new Color(190, 24, 93));
        btnSaveEmail.addActionListener(e -> {
            int idx = cbo.getSelectedIndex();
            if (idx < 0 || isAdminFlags.get(idx)) return;
            try {
                String targetKey = keys.get(idx);
                atmService.updateAccountEmail(targetKey, txtEmail.getText().trim());
                ATMNetworkManager.logCustomEvent("[BẢO MẬT] Đã cập nhật Email OTP cho STK [" + targetKey + "]: " + txtEmail.getText().trim());
                JOptionPane.showMessageDialog(dlg, "Đã lưu Email OTP cho STK [" + targetKey + "]!", "Thành công", JOptionPane.INFORMATION_MESSAGE);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(dlg, ex.getMessage(), "Lỗi Email", JOptionPane.ERROR_MESSAGE);
            }
        });

        pnlBtns.add(btnUnlock);
        pnlBtns.add(btnFreeze);
        pnlBtns.add(btnSaveEmail);

        pnlAccTab.add(lbl);
        pnlAccTab.add(Box.createVerticalStrut(6));
        pnlAccTab.add(cbo);
        pnlAccTab.add(Box.createVerticalStrut(12));
        pnlAccTab.add(lblEmail);
        pnlAccTab.add(Box.createVerticalStrut(6));
        pnlAccTab.add(txtEmail);
        pnlAccTab.add(Box.createVerticalStrut(18));
        pnlAccTab.add(pnlBtns);

        // Tab 2: Cấu hình Gmail SMTP gửi Email OTP thật
        java.util.Properties smtp = EmailOtpService.loadSmtpConfig();
        JPanel pnlSmtpTab = new JPanel();
        pnlSmtpTab.setLayout(new BoxLayout(pnlSmtpTab, BoxLayout.Y_AXIS));
        pnlSmtpTab.setBackground(new Color(255, 247, 250));
        pnlSmtpTab.setBorder(BorderFactory.createEmptyBorder(14, 24, 14, 24));

        JTextField txtHost = new JTextField(smtp.getProperty("smtp.host", "smtp.gmail.com"));
        JTextField txtPort = new JTextField(smtp.getProperty("smtp.port", "587"));
        JTextField txtSmtpUser = new JTextField(smtp.getProperty("smtp.username", ""));
        JPasswordField txtSmtpPass = new JPasswordField(smtp.getProperty("smtp.password", ""));
        String defaultTestEmail = (!emails.isEmpty() && emails.get(0) != null && emails.get(0).contains("@")) ? emails.get(0) : "";
        JTextField txtTestTo = new JTextField(defaultTestEmail);

        JPanel pnlGridSmtp = new JPanel(new GridLayout(5, 2, 10, 7));
        pnlGridSmtp.setOpaque(false);
        pnlGridSmtp.setMaximumSize(new Dimension(540, 180));
        pnlGridSmtp.setAlignmentX(Component.LEFT_ALIGNMENT);
        pnlGridSmtp.add(new JLabel("SMTP Host (Gmail: smtp.gmail.com):"));
        pnlGridSmtp.add(txtHost);
        pnlGridSmtp.add(new JLabel("Cổng SMTP (587 STARTTLS / 465 SSL):"));
        pnlGridSmtp.add(txtPort);
        pnlGridSmtp.add(new JLabel("Gmail người gửi:"));
        pnlGridSmtp.add(txtSmtpUser);
        pnlGridSmtp.add(new JLabel("Mật khẩu ứng dụng (16 ký tự):"));
        pnlGridSmtp.add(txtSmtpPass);
        pnlGridSmtp.add(new JLabel("Email nhận thử nghiệm (Test):"));
        pnlGridSmtp.add(txtTestTo);

        JLabel lblHint = new JLabel(
                "<html>Cách lấy App Password: Mở <b>myaccount.google.com/apppasswords</b> (cần bật Xác minh 2 bước) "
                        + "để tạo mật khẩu 16 ký tự. Để trống nếu chỉ chạy mô phỏng offline.</html>"
        );
        lblHint.setFont(new Font("Segoe UI", Font.ITALIC, 11));
        lblHint.setForeground(new Color(131, 88, 108));
        lblHint.setAlignmentX(Component.LEFT_ALIGNMENT);
        lblHint.setMaximumSize(new Dimension(540, 36));

        JPanel pnlSmtpBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        pnlSmtpBtns.setOpaque(false);
        pnlSmtpBtns.setAlignmentX(Component.LEFT_ALIGNMENT);

        JButton btnSaveSmtp = createActionButton("Lưu cấu hình SMTP", new Color(219, 39, 119), new Color(190, 24, 93));
        btnSaveSmtp.addActionListener(e -> {
            try {
                EmailOtpService.saveSmtpConfig(
                        txtHost.getText(), txtPort.getText(), !"465".equals(txtPort.getText().trim()),
                        txtSmtpUser.getText(), new String(txtSmtpPass.getPassword())
                );
                ATMNetworkManager.logCustomEvent("[EMAIL SMTP] Đã lưu cấu hình máy chủ gửi OTP (" + txtHost.getText().trim() + ").");
                JOptionPane.showMessageDialog(dlg,
                        "Đã lưu cấu hình SMTP vào:\n" + EmailOtpService.resolveConfigFile(true).getAbsolutePath(),
                        "Thành công", JOptionPane.INFORMATION_MESSAGE);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(dlg, "Lỗi lưu cấu hình: " + ex.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
            }
        });

        JButton btnTestSmtp = createActionButton("Lưu & Gửi Email Test thử", new Color(5, 150, 105), new Color(4, 120, 87));
        btnTestSmtp.addActionListener(e -> {
            try {
                EmailOtpService.saveSmtpConfig(
                        txtHost.getText(), txtPort.getText(), !"465".equals(txtPort.getText().trim()),
                        txtSmtpUser.getText(), new String(txtSmtpPass.getPassword())
                );
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(dlg, "Lỗi lưu cấu hình: " + ex.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                return;
            }
            String testTarget = txtTestTo.getText().trim();
            btnSaveSmtp.setEnabled(false);
            btnTestSmtp.setEnabled(false);
            dlg.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
            new SwingWorker<Void, Void>() {
                @Override
                protected Void doInBackground() throws Exception {
                    EmailOtpService.sendTestEmail(testTarget);
                    return null;
                }

                @Override
                protected void done() {
                    btnSaveSmtp.setEnabled(true);
                    btnTestSmtp.setEnabled(true);
                    dlg.setCursor(Cursor.getDefaultCursor());
                    try {
                        get();
                        JOptionPane.showMessageDialog(dlg,
                                "THÀNH CÔNG! Đã gửi Email thật tới:\n" + testTarget + "\nHãy kiểm tra Hộp thư đến (hoặc Spam).",
                                "Gửi Email Test thành công", JOptionPane.INFORMATION_MESSAGE);
                    } catch (Exception ex) {
                        Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                        JOptionPane.showMessageDialog(dlg,
                                "Không gửi được Email test:\n" + cause.getMessage(),
                                "Lỗi SMTP Gmail", JOptionPane.ERROR_MESSAGE);
                    }
                }
            }.execute();
        });

        pnlSmtpBtns.add(btnSaveSmtp);
        pnlSmtpBtns.add(btnTestSmtp);

        pnlSmtpTab.add(pnlGridSmtp);
        pnlSmtpTab.add(Box.createVerticalStrut(10));
        pnlSmtpTab.add(lblHint);
        pnlSmtpTab.add(Box.createVerticalStrut(14));
        pnlSmtpTab.add(pnlSmtpBtns);

        tabs.addTab("Thẻ & Email OTP", pnlAccTab);
        tabs.addTab("Cấu hình Gmail SMTP", pnlSmtpTab);
        dlg.add(tabs, BorderLayout.CENTER);
        dlg.setVisible(true);
    }

    public void updateAdminSubtitle() {
        if (lblSub == null) {
            return;
        }
        if (adminAuthenticated && !currentAdminName.isEmpty()) {
            lblSub.setText("Hội sở chính Ngân hàng Điện Lực (EPU) • Quản trị viên: "
                    + currentAdminName + " (" + currentAdminId + ") • Socket TCP Port 8888");
        } else {
            lblSub.setText("Hội sở chính Ngân hàng Điện Lực (EPU) • Socket TCP Port 8888 • Đa luồng Multithreading Row-Level Lock");
        }
    }

    private void logoutAdminSession(boolean initiatedByButton) {
        if (refreshTimer != null) {
            refreshTimer.stop();
        }
        if (adminAuthenticated) {
            ATMNetworkManager.logCustomEvent(
                    "[ADMIN] Đã đăng xuất khỏi Trung tâm Giám sát NOC: " + currentAdminName + " (" + currentAdminId + ").");
        }
        clearAdminSession();
        if (initiatedByButton) {
            dispose();
            if (standaloneMode) {
                SwingUtilities.invokeLater(NOCServerDashboardFrame::promptStandaloneLoginAndOpen);
            }
        }
    }
}
