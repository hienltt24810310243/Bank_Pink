package com.epu.bank.ui;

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

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.io.IOException;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Giao diện ATM Kiosk mô phỏng chuẩn 100% giao diện Form1 (.NET)
 */
public class ATMMainFrame extends JFrame {
    private final ATMService atmService;
    private final BankSocketClient socketClient = new BankSocketClient("127.0.0.1", 8888);
    private final ExecutorService netExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ATM-Socket-Worker");
        t.setDaemon(true);
        return t;
    });
    private Account currentAccount;
    private String currentSessionToken;

    private static ATMMainFrame instance;

    public enum ThemeMode {
        NEUTRAL_GRAY, SKY_BLUE, PASTEL_PINK
    }

    static class ThemePalette {
        final Color bezel;
        final Color screenBg;
        final Color cardBg = Color.WHITE;
        final Color accent;
        final Color accentDark;
        final Color grayText;
        final Color primaryBtn;
        final Color redBtn;
        final Color tileBg;
        final Color selectedBg;
        final Color darkText;
        final Color border;

        ThemePalette(Color bezel, Color screenBg, Color accent, Color accentDark,
                     Color grayText, Color primaryBtn, Color redBtn, Color tileBg,
                     Color selectedBg, Color darkText, Color border) {
            this.bezel = bezel;
            this.screenBg = screenBg;
            this.accent = accent;
            this.accentDark = accentDark;
            this.grayText = grayText;
            this.primaryBtn = primaryBtn;
            this.redBtn = redBtn;
            this.tileBg = tileBg;
            this.selectedBg = selectedBg;
            this.darkText = darkText;
            this.border = border;
        }
    }

    public ThemeMode getCurrentTheme() {
        return currentTheme;
    }

    static ThemePalette resolveThemePalette(ThemeMode mode) {
        switch (mode == null ? ThemeMode.NEUTRAL_GRAY : mode) {
            case SKY_BLUE:
                return new ThemePalette(
                        new Color(232, 241, 253), // #E8F1FD
                        new Color(244, 248, 255), // #F4F8FF
                        new Color(37, 99, 235),   // #2563EB
                        new Color(29, 78, 216),   // #1D4ED8
                        new Color(71, 85, 105),   // #475569
                        new Color(37, 99, 235),   // #2563EB
                        new Color(239, 68, 68),   // #EF4444
                        new Color(239, 246, 255), // #EFF6FF
                        new Color(37, 99, 235),   // #2563EB
                        new Color(15, 41, 87),    // #0F2957
                        new Color(191, 219, 254)  // #BFDBFE
                );
            case PASTEL_PINK:
                return new ThemePalette(
                        new Color(252, 235, 242), // #FCEBF2
                        new Color(255, 247, 250), // #FFF7FA
                        new Color(219, 39, 119),  // #DB2777
                        new Color(190, 24, 93),   // #BE185D
                        new Color(131, 88, 108),  // #83586C
                        new Color(219, 39, 119),  // #DB2777
                        new Color(244, 63, 94),   // #F43F5E
                        new Color(253, 242, 248), // #FDF2F8
                        new Color(219, 39, 119),  // #DB2777
                        new Color(80, 7, 36),     // #500724
                        new Color(244, 191, 213)  // #F4BFD5
                );
            case NEUTRAL_GRAY:
            default:
                return new ThemePalette(
                        new Color(238, 242, 246), // #EEF2F6
                        new Color(247, 249, 252), // #F7F9FC
                        new Color(51, 65, 85),    // #334155
                        new Color(30, 41, 59),    // #1E293B
                        new Color(100, 116, 139), // #64748B
                        new Color(30, 41, 59),    // #1E293B
                        new Color(225, 29, 72),   // #E11D48
                        new Color(241, 245, 249), // #F1F5F9
                        new Color(30, 41, 59),    // #1E293B
                        new Color(15, 23, 42),    // #0F172A
                        new Color(203, 213, 225)  // #CBD5E1
                );
        }
    }

    // Quản lý kết nối mạng lưới và đồng bộ đa máy ATM
    private String currentAtmId = "ATM01";
    private Timer heartbeatTimer;
    private Timer autoSyncTimer;
    private String currentCardName = "LOGIN";
    private ThemeMode currentTheme = ThemeMode.NEUTRAL_GRAY; // Mặc định màu xám trung tính
    private boolean lastTcpConnected = false;
    private boolean isRebuildingUI = false;

    // Bảng màu động (Xám trung tính / Xanh dương / Hồng pastel)
    private Color COLOR_BEZEL;
    private Color COLOR_SCREEN_BG;
    private final Color COLOR_CARD_BG = Color.WHITE;
    private Color COLOR_CYAN;
    private Color COLOR_CYAN_LIGHT;
    private Color COLOR_GRAY_TEXT;
    private Color COLOR_GREEN_BTN;
    private Color COLOR_RED_BTN;
    private final Color COLOR_YELLOW_BTN = new Color(253, 224, 71);
    private final Color COLOR_KEYPAD_BTN = Color.WHITE;
    private Color COLOR_TILE_BG;
    private Color COLOR_SELECTED_CYAN;
    private Color COLOR_DARK_TEXT;
    private Color COLOR_BORDER_PINK;

    {
        loadThemePalette(ThemeMode.NEUTRAL_GRAY);
    }

    private final DecimalFormat df = new DecimalFormat("#,### VNĐ");

    // Container điều hướng CardLayout
    private CardLayout cardLayout;
    private JPanel pnlScreenContainer;
    private JPanel pnlHardwareKeypad;
    private JPanel pnlKeypadGrid;
    private JPanel pnlCardSlot;
    private JPanel pnlCashTray;
    private JLabel lblCashTray;
    private JComboBox<String> cboAtmTerminal;
    private JLabel lblStatusBadge;

    // Component trỏ vào ô nhập liệu đang focus để Bàn phím số PINPad gõ được
    private JTextField activeInputField;

    // Login Components
    private JTextField txtLoginCardNumber;
    private JPasswordField txtLoginPin;
    private JLabel lblLoginWarning;

    // Menu Components
    private JLabel lblMenuUserAccount;
    private JLabel lblMenuUserBalance;
    private JLabel lblMenuStationInfo;

    // Withdraw Components
    private JLabel lblWithdrawBalance;
    private double selectedWithdrawAmount = 500000.0;
    private JButton btnSel100k, btnSel200k, btnSel500k, btnSel1m, btnSel2m, btnSelCustom;

    // Transfer Components
    private JTextField txtTransferDestAcc;
    private JLabel lblTransferReceiverBadge;
    private JTextField txtTransferAmount;
    private JTextField txtTransferDesc;

    // Change PIN Components
    private JPasswordField txtChangePinOld;
    private JPasswordField txtChangePinNew;
    private JPasswordField txtChangePinConfirm;

    // History Components
    private JLabel lblHistoryAcc;
    private JLabel lblHistorySelectCount;
    private DefaultTableModel historyTableModel;
    private JTable tblHistory;
    private List<Transaction> displayedHistoryTransactions = new ArrayList<>();

    // Tên các màn hình
    private static final String CARD_LOGIN = "LOGIN";
    private static final String CARD_MENU = "MENU";
    private static final String CARD_WITHDRAW = "WITHDRAW";
    private static final String CARD_TRANSFER = "TRANSFER";
    private static final String CARD_CHANGE_PIN = "CHANGE_PIN";
    private static final String CARD_HISTORY = "HISTORY";

    public static ATMMainFrame getInstance() {
        return instance;
    }

    public ATMMainFrame() {
        this(0, -1, -1);
    }

    public ATMMainFrame(int atmIndex, int posX, int posY) {
        this.atmService = new ATMService();
        if (atmIndex == 1) currentAtmId = "ATM02";
        else if (atmIndex == 2) currentAtmId = "ATM03";
        else currentAtmId = "ATM01";

        setTitle("EPU BANK - HỆ THỐNG CÂY ATM GIAO DỊCH TỰ ĐỘNG - [" + currentAtmId + "]");
        Rectangle usableBounds = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        int initW = Math.min(1180, Math.max(1080, usableBounds.width - 40));
        int initH = Math.min(730, Math.max(660, usableBounds.height - 40));
        int minW = Math.min(1080, Math.max(980, usableBounds.width - 60));
        int minH = Math.min(660, Math.max(600, usableBounds.height - 60));
        setSize(initW, initH);
        setMinimumSize(new Dimension(minW, minH));
        if (posX >= 0 && posY >= 0) {
            int clampedX = Math.max(usableBounds.x, Math.min(posX, usableBounds.x + usableBounds.width - initW));
            int clampedY = Math.max(usableBounds.y, Math.min(posY, usableBounds.y + usableBounds.height - initH));
            setLocation(clampedX, clampedY);
        } else {
            setLocationRelativeTo(null);
        }
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        getContentPane().setBackground(COLOR_BEZEL);

        initUI();
        updateResponsiveLayout();
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                updateResponsiveLayout();
            }
        });
        if (cboAtmTerminal != null && atmIndex >= 0 && atmIndex < cboAtmTerminal.getItemCount()) {
            cboAtmTerminal.setSelectedIndex(atmIndex);
        }
        showScreen(CARD_LOGIN);

        // Khởi động nhịp tim Heartbeat gửi định kỳ qua TCP Socket Port 8888 (fallback local nếu Server chưa bật)
        sendHeartbeatAsync(currentAtmId);
        heartbeatTimer = new Timer(1500, e -> sendHeartbeatAsync(currentAtmId));
        heartbeatTimer.start();

        // Khởi động bộ đồng bộ số dư & lịch sử giao dịch tự động thời gian thực (giữa nhiều cây ATM qua Socket/Storage)
        autoSyncTimer = new Timer(1000, e -> {
            final Account snapshot = currentAccount;
            if (snapshot == null) return;
            netExecutor.submit(() -> {
                Account fresh = fetchAccountViaSocketOrLocal(snapshot.getAccountNumber());
                if (fresh != null) {
                    boolean balChanged = Math.abs(fresh.getBalance() - snapshot.getBalance()) > 0.001;
                    int oldTx = (snapshot.getTransactions() != null) ? snapshot.getTransactions().size() : 0;
                    int newTx = (fresh.getTransactions() != null) ? fresh.getTransactions().size() : 0;
                    if (balChanged || oldTx != newTx) {
                        SwingUtilities.invokeLater(() -> {
                            this.currentAccount = fresh;
                            loadUserDataToUI();
                            if (CARD_HISTORY.equals(currentCardName)) {
                                loadHistoryTable();
                            }
                        });
                    }
                }
            });
        });
        autoSyncTimer.start();

        // Xử lý sự kiện khi đóng cửa sổ ATM -> Ngắt kết nối & thu hồi phiên trên NOC Server
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent e) {
                if (heartbeatTimer != null) heartbeatTimer.stop();
                if (autoSyncTimer != null) autoSyncTimer.stop();
                performSessionLogout();
                sendOfflineSignal(currentAtmId);
            }
        });

        // Shutdown hook cho trường hợp đóng bằng Ctrl+C / kill process
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                performSessionLogout();
                sendOfflineSignal(currentAtmId);
            } catch (Exception ignored) {}
        }));
    }

    private JPanel initBezelWrapper;

    private void initUI() {
        setLayout(new BorderLayout());

        // Bezel Wrapper
        initBezelWrapper = new JPanel(new BorderLayout(0, 10));
        initBezelWrapper.setBackground(COLOR_BEZEL);
        initBezelWrapper.setBorder(new EmptyBorder(12, 16, 14, 16));

        // 1. Header Bar Kiosk
        JPanel pnlHeader = buildKioskHeader();
        initBezelWrapper.add(pnlHeader, BorderLayout.NORTH);

        // 2. Body: Screen Container (trái) + Hardware Keypad (phải)
        JPanel pnlBody = new JPanel(new BorderLayout(12, 0));
        pnlBody.setBackground(COLOR_BEZEL);

        // 2.1. Screen Container (bo góc mềm)
        cardLayout = new CardLayout();
        pnlScreenContainer = new RoundedPanel(16, COLOR_SCREEN_BG, COLOR_BORDER_PINK);
        pnlScreenContainer.setLayout(cardLayout);
        pnlScreenContainer.setBorder(new EmptyBorder(4, 4, 4, 4));

        pnlScreenContainer.add(buildLoginPanel(), CARD_LOGIN);
        pnlScreenContainer.add(buildMenuPanel(), CARD_MENU);
        pnlScreenContainer.add(buildWithdrawPanel(), CARD_WITHDRAW);
        pnlScreenContainer.add(buildTransferPanel(), CARD_TRANSFER);
        pnlScreenContainer.add(buildChangePinPanel(), CARD_CHANGE_PIN);
        pnlScreenContainer.add(buildHistoryPanel(), CARD_HISTORY);

        pnlBody.add(pnlScreenContainer, BorderLayout.CENTER);

        // 2.2. Hardware Keypad (Bàn phím số cây ATM)
        pnlHardwareKeypad = buildHardwareKeypadPanel();
        pnlBody.add(pnlHardwareKeypad, BorderLayout.EAST);

        initBezelWrapper.add(pnlBody, BorderLayout.CENTER);
        add(initBezelWrapper, BorderLayout.CENTER);
    }

    /**
     * 1. Thanh tiêu đề phía trên Kiosk (macOS dots, ComboBox trạm ATM, Server Host, Connected badge)
     */
    private JPanel buildKioskHeader() {
        JPanel header = new JPanel(new GridBagLayout());
        header.setBackground(COLOR_BEZEL);
        header.setBorder(new EmptyBorder(2, 0, 2, 0));

        // Left: Brand Badge + ComboBox + Action buttons
        JPanel pnlLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        pnlLeft.setBackground(COLOR_BEZEL);

        JLabel lblBrandBadge = new RoundedLabel("EPU BANK", COLOR_CYAN, Color.WHITE, 10);
        lblBrandBadge.setFont(new Font("Segoe UI", Font.BOLD, 11));
        lblBrandBadge.setBorder(new EmptyBorder(5, 10, 5, 10));
        pnlLeft.add(lblBrandBadge);

        String[] terminals = {
                "ATM01 - Cầu Giấy",
                "ATM02 - Đống Đa",
                "ATM03 - Hà Đông"
        };
        cboAtmTerminal = new JComboBox<>(terminals);
        cboAtmTerminal.setFont(new Font("Segoe UI", Font.BOLD, 11));
        cboAtmTerminal.setBackground(Color.WHITE);
        cboAtmTerminal.setForeground(COLOR_DARK_TEXT);
        cboAtmTerminal.setBorder(new RoundedBorder(10, COLOR_BORDER_PINK, 2, 6));
        cboAtmTerminal.setFocusable(false);
        cboAtmTerminal.setPreferredSize(new Dimension(156, 28));
        cboAtmTerminal.addActionListener(e -> {
            if (isRebuildingUI) return;
            String sel = (String) cboAtmTerminal.getSelectedItem();
            String newId = "ATM01";
            if (sel != null && sel.contains("ATM02")) newId = "ATM02";
            else if (sel != null && sel.contains("ATM03")) newId = "ATM03";

            if (!newId.equals(currentAtmId)) {
                final String oldId = currentAtmId;
                currentAtmId = newId;
                netExecutor.submit(() -> {
                    sendOfflineSignal(oldId);
                    sendHeartbeatSync(currentAtmId);
                });
                setTitle("EPU Bank — ATM Giao dịch Tự động (" + currentAtmId + ")");
            }

            if (lblMenuStationInfo != null) {
                if (sel != null && sel.contains("Đống Đa")) {
                    lblMenuStationInfo.setText("Trạm giao dịch: ATM02 (Đống Đa)");
                } else if (sel != null && sel.contains("Hà Đông")) {
                    lblMenuStationInfo.setText("Trạm giao dịch: ATM03 (Hà Đông)");
                } else {
                    lblMenuStationInfo.setText("Trạm giao dịch: ATM01 (Cầu Giấy)");
                }
            }
        });
        pnlLeft.add(cboAtmTerminal);

        // Button mở NOC Dashboard
        JButton btnOpenNoc = createRoundedButton("Trung tâm NOC", Color.WHITE, COLOR_TILE_BG, COLOR_CYAN_LIGHT, COLOR_BORDER_PINK, 10);
        btnOpenNoc.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnOpenNoc.setBorder(new EmptyBorder(5, 11, 5, 11));
        btnOpenNoc.addActionListener(e -> {
            if (!NOCServerDashboardFrame.isAdminAuthenticated()) {
                AdminLoginDialog loginDlg = new AdminLoginDialog(this, atmService);
                loginDlg.setVisible(true);
                if (!loginDlg.isAuthenticated()) {
                    return;
                }
                NOCServerDashboardFrame.setAuthenticatedAdmin(
                        loginDlg.getAdminId(), loginDlg.getAdminDisplayName());
            }
            NOCServerDashboardFrame noc = NOCServerDashboardFrame.getInstance();
            noc.updateAdminSubtitle();
            noc.setVisible(true);
            noc.toFront();
        });
        pnlLeft.add(btnOpenNoc);

        // Nút mở thêm một cây ATM mới độc lập tức thì
        JButton btnSpawnAtm = createRoundedButton("+ Thêm máy ATM", Color.WHITE, COLOR_TILE_BG, COLOR_CYAN, COLOR_BORDER_PINK, 10);
        btnSpawnAtm.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnSpawnAtm.setBorder(new EmptyBorder(5, 11, 5, 11));
        btnSpawnAtm.addActionListener(e -> {
            int curIdx = cboAtmTerminal.getSelectedIndex();
            int nextIdx = (curIdx + 1) % cboAtmTerminal.getItemCount();
            Point loc = getLocation();
            ATMMainFrame newFrame = new ATMMainFrame(nextIdx, loc.x + 35, loc.y + 35);
            newFrame.setVisible(true);
        });
        pnlLeft.add(btnSpawnAtm);

        // Right: Bộ chuyển Giao diện (Xám / Xanh / Hồng) + Host + Trạng thái kết nối
        JPanel pnlRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 4));
        pnlRight.setBackground(COLOR_BEZEL);

        JPanel pnlThemeSwitch = buildThemeSwitcherPill();
        pnlRight.add(pnlThemeSwitch);

        JTextField txtIp = new JTextField("127.0.0.1", 10);
        txtIp.setEditable(false);
        txtIp.setFocusable(false);
        txtIp.setOpaque(false);
        txtIp.setForeground(COLOR_CYAN_LIGHT);
        txtIp.setFont(new Font("Consolas", Font.BOLD, 11));
        txtIp.setHorizontalAlignment(JTextField.CENTER);
        txtIp.setPreferredSize(new Dimension(88, 26));
        txtIp.setBorder(new RoundedBorder(8, COLOR_BORDER_PINK, 2, 5));
        pnlRight.add(txtIp);

        JTextField txtPort = new JTextField("8888", 5);
        txtPort.setEditable(false);
        txtPort.setFocusable(false);
        txtPort.setOpaque(false);
        txtPort.setForeground(COLOR_CYAN_LIGHT);
        txtPort.setFont(new Font("Consolas", Font.BOLD, 11));
        txtPort.setHorizontalAlignment(JTextField.CENTER);
        txtPort.setPreferredSize(new Dimension(50, 26));
        txtPort.setBorder(new RoundedBorder(8, COLOR_BORDER_PINK, 2, 5));
        pnlRight.add(txtPort);

        lblStatusBadge = new RoundedLabel("● Chế độ cục bộ", Color.WHITE, COLOR_GRAY_TEXT, 10);
        lblStatusBadge.setFont(new Font("Segoe UI", Font.BOLD, 11));
        lblStatusBadge.setHorizontalAlignment(SwingConstants.CENTER);
        lblStatusBadge.setPreferredSize(new Dimension(146, 26));
        lblStatusBadge.setBorder(new RoundedBorder(8, COLOR_BORDER_PINK, 2, 8));
        pnlRight.add(lblStatusBadge);

        pnlLeft.setMinimumSize(pnlLeft.getPreferredSize());
        pnlRight.setMinimumSize(pnlRight.getPreferredSize());

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = 0;
        gbc.gridx = 0;
        gbc.weightx = 1.0;
        gbc.anchor = GridBagConstraints.WEST;
        header.add(pnlLeft, gbc);

        gbc.gridx = 1;
        gbc.weightx = 0.0;
        gbc.anchor = GridBagConstraints.EAST;
        header.add(pnlRight, gbc);

        return header;
    }

    /**
     * 2. Bàn phím số cây ATM (Hardware Keypad) bên phải Kiosk
     */
    private JPanel buildHardwareKeypadPanel() {
        RoundedPanel keypad = new RoundedPanel(16, COLOR_CARD_BG, COLOR_BORDER_PINK);
        keypad.setLayout(new BoxLayout(keypad, BoxLayout.Y_AXIS));
        keypad.setPreferredSize(new Dimension(340, 560));
        keypad.setBorder(new EmptyBorder(14, 16, 14, 16));

        keypad.add(Box.createVerticalGlue());

        JLabel lblTitle = new JLabel("Bàn phím số ATM", SwingConstants.CENTER);
        lblTitle.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lblTitle.setForeground(COLOR_GRAY_TEXT);
        lblTitle.setAlignmentX(Component.CENTER_ALIGNMENT);
        keypad.add(lblTitle);
        keypad.add(Box.createVerticalStrut(12));

        // 3x4 Grid of Buttons
        pnlKeypadGrid = new JPanel(new GridLayout(4, 3, 10, 10));
        pnlKeypadGrid.setOpaque(false);
        pnlKeypadGrid.setPreferredSize(new Dimension(304, 316));
        pnlKeypadGrid.setMaximumSize(new Dimension(304, 316));

        // Row 1: 1, 2, 3
        pnlKeypadGrid.add(createKeypadButton("1", COLOR_TILE_BG, COLOR_DARK_TEXT, 16));
        pnlKeypadGrid.add(createKeypadButton("2", COLOR_TILE_BG, COLOR_DARK_TEXT, 16));
        pnlKeypadGrid.add(createKeypadButton("3", COLOR_TILE_BG, COLOR_DARK_TEXT, 16));

        // Row 2: 4, 5, 6
        pnlKeypadGrid.add(createKeypadButton("4", COLOR_TILE_BG, COLOR_DARK_TEXT, 16));
        pnlKeypadGrid.add(createKeypadButton("5", COLOR_TILE_BG, COLOR_DARK_TEXT, 16));
        pnlKeypadGrid.add(createKeypadButton("6", COLOR_TILE_BG, COLOR_DARK_TEXT, 16));

        // Row 3: 7, 8, 9
        pnlKeypadGrid.add(createKeypadButton("7", COLOR_TILE_BG, COLOR_DARK_TEXT, 16));
        pnlKeypadGrid.add(createKeypadButton("8", COLOR_TILE_BG, COLOR_DARK_TEXT, 16));
        pnlKeypadGrid.add(createKeypadButton("9", COLOR_TILE_BG, COLOR_DARK_TEXT, 16));

        // Row 4: Xóa, 0, Xác nhận
        JButton btnClear = createRoundedButton("Xóa", new Color(254, 240, 138), new Color(253, 224, 71), COLOR_DARK_TEXT, new Color(250, 204, 21), 12);
        btnClear.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnClear.addActionListener(e -> {
            if (activeInputField != null) {
                String text = activeInputField.getText();
                if (text.length() > 0) {
                    activeInputField.setText(text.substring(0, text.length() - 1));
                }
            }
        });

        JButton btn0 = createKeypadButton("0", COLOR_TILE_BG, COLOR_DARK_TEXT, 16);

        JButton btnEnter = createRoundedButton("Xác nhận", COLOR_GREEN_BTN, COLOR_CYAN_LIGHT, Color.WHITE, null, 12);
        btnEnter.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnEnter.addActionListener(e -> handleLogin());

        pnlKeypadGrid.add(btnClear);
        pnlKeypadGrid.add(btn0);
        pnlKeypadGrid.add(btnEnter);

        keypad.add(pnlKeypadGrid);
        keypad.add(Box.createVerticalStrut(14));

        // Khe cắm thẻ ATM
        pnlCardSlot = new RoundedPanel(12, COLOR_SCREEN_BG, COLOR_BORDER_PINK);
        pnlCardSlot.setLayout(new BorderLayout());
        pnlCardSlot.setPreferredSize(new Dimension(304, 44));
        pnlCardSlot.setMaximumSize(new Dimension(304, 44));
        pnlCardSlot.setCursor(new Cursor(Cursor.HAND_CURSOR));

        JLabel lblCardSlot = new JLabel("Khe nhận thẻ (bấm đổi thẻ mẫu)", SwingConstants.CENTER);
        lblCardSlot.setFont(new Font("Segoe UI", Font.BOLD, 11));
        lblCardSlot.setForeground(COLOR_GRAY_TEXT);
        pnlCardSlot.add(lblCardSlot, BorderLayout.CENTER);

        // Click vào khe cắm thẻ để nạp nhanh thẻ mẫu
        pnlCardSlot.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (txtLoginCardNumber != null) {
                    if (txtLoginCardNumber.getText().contains("1001")) {
                        txtLoginCardNumber.setText("9704000000001002");
                        txtLoginPin.setText("111111");
                    } else {
                        txtLoginCardNumber.setText("9704000000001001");
                        txtLoginPin.setText("123456");
                    }
                }
            }
        });
        keypad.add(pnlCardSlot);
        keypad.add(Box.createVerticalStrut(10));

        // Khay nhả tiền mặt
        pnlCashTray = new RoundedPanel(12, COLOR_SCREEN_BG, COLOR_BORDER_PINK);
        pnlCashTray.setLayout(new BorderLayout());
        pnlCashTray.setPreferredSize(new Dimension(304, 48));
        pnlCashTray.setMaximumSize(new Dimension(304, 48));

        lblCashTray = new JLabel("Khay nhận tiền mặt", SwingConstants.CENTER);
        lblCashTray.setFont(new Font("Segoe UI", Font.BOLD, 11));
        lblCashTray.setForeground(COLOR_CYAN_LIGHT);
        pnlCashTray.add(lblCashTray, BorderLayout.CENTER);

        keypad.add(pnlCashTray);
        keypad.add(Box.createVerticalGlue());
        return keypad;
    }

    private void updateResponsiveLayout() {
        if (pnlHardwareKeypad == null) {
            return;
        }
        int contentW = getContentPane().getWidth();
        int contentH = getContentPane().getHeight();
        if (contentW <= 0) contentW = getWidth();
        if (contentH <= 0) contentH = getHeight();

        int kpW = Math.max(310, Math.min(430, (int) Math.round(contentW * 0.28)));
        int kpInnerW = kpW - 32;
        int bodyH = Math.max(520, contentH - 72);
        int gridH = Math.max(265, Math.min(380, (int) Math.round((bodyH - 80) * 0.54)));

        pnlHardwareKeypad.setPreferredSize(new Dimension(kpW, bodyH));
        if (pnlKeypadGrid != null) {
            pnlKeypadGrid.setPreferredSize(new Dimension(kpInnerW, gridH));
            pnlKeypadGrid.setMaximumSize(new Dimension(kpInnerW, gridH));
        }
        if (pnlCardSlot != null) {
            pnlCardSlot.setPreferredSize(new Dimension(kpInnerW, 44));
            pnlCardSlot.setMaximumSize(new Dimension(kpInnerW, 44));
        }
        if (pnlCashTray != null) {
            pnlCashTray.setPreferredSize(new Dimension(kpInnerW, 48));
            pnlCashTray.setMaximumSize(new Dimension(kpInnerW, 48));
        }
        pnlHardwareKeypad.revalidate();
    }

    private JButton createKeypadButton(String text, Color bg, Color fg, int fontSize) {
        JButton btn = createRoundedButton(text, bg, COLOR_BEZEL, fg, COLOR_BORDER_PINK, 12);
        btn.setFont(new Font("Segoe UI", Font.BOLD, fontSize));
        btn.addActionListener(e -> {
            if (activeInputField != null && text.matches("\\d")) {
                activeInputField.setText(activeInputField.getText() + text);
            }
        });
        return btn;
    }

    // =========================================================================
    // MÀN HÌNH 1: ĐĂNG NHẬP (UcScreenLogin)
    // =========================================================================
    private JPanel buildLoginPanel() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);

        JPanel pnlWrapper = new JPanel(new GridBagLayout());
        pnlWrapper.setOpaque(false);

        RoundedPanel pnlCenter = new RoundedPanel(18, COLOR_CARD_BG, COLOR_BORDER_PINK);
        pnlCenter.setLayout(new BoxLayout(pnlCenter, BoxLayout.Y_AXIS));
        pnlCenter.setBorder(new EmptyBorder(26, 38, 24, 38));

        JLabel lblTitle = new JLabel("Ngân hàng Điện lực — EPU Bank", SwingConstants.CENTER);
        lblTitle.setFont(new Font("Segoe UI", Font.BOLD, 26));
        lblTitle.setForeground(COLOR_CYAN_LIGHT);
        lblTitle.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel lblSubtitle = new JLabel("Đăng nhập bằng số thẻ hoặc số tài khoản để bắt đầu giao dịch", SwingConstants.CENTER);
        lblSubtitle.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        lblSubtitle.setForeground(COLOR_GRAY_TEXT);
        lblSubtitle.setAlignmentX(Component.CENTER_ALIGNMENT);

        pnlCenter.add(lblTitle);
        pnlCenter.add(Box.createVerticalStrut(6));
        pnlCenter.add(lblSubtitle);
        pnlCenter.add(Box.createVerticalStrut(20));

        // Form fields
        JPanel pnlForm = new JPanel();
        pnlForm.setLayout(new BoxLayout(pnlForm, BoxLayout.Y_AXIS));
        pnlForm.setOpaque(false);
        pnlForm.setPreferredSize(new Dimension(480, 290));
        pnlForm.setMaximumSize(new Dimension(480, 290));
        pnlForm.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel lblCardNum = new JLabel("Số thẻ hoặc Số tài khoản");
        lblCardNum.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblCardNum.setForeground(COLOR_DARK_TEXT);
        lblCardNum.setAlignmentX(Component.LEFT_ALIGNMENT);

        txtLoginCardNumber = new JTextField("9704000000001001");
        txtLoginCardNumber.setHorizontalAlignment(JTextField.CENTER);
        txtLoginCardNumber.setOpaque(false);
        txtLoginCardNumber.setForeground(COLOR_DARK_TEXT);
        txtLoginCardNumber.setFont(new Font("Consolas", Font.BOLD, 15));
        txtLoginCardNumber.setBorder(new RoundedBorder(10, COLOR_BORDER_PINK, 10, 14));
        txtLoginCardNumber.setPreferredSize(new Dimension(480, 44));
        txtLoginCardNumber.setMaximumSize(new Dimension(480, 44));
        txtLoginCardNumber.setAlignmentX(Component.LEFT_ALIGNMENT);
        txtLoginCardNumber.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) { activeInputField = txtLoginCardNumber; }
        });

        JLabel lblPin = new JLabel("Mã PIN (6 chữ số)");
        lblPin.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblPin.setForeground(COLOR_DARK_TEXT);
        lblPin.setAlignmentX(Component.LEFT_ALIGNMENT);

        // Pin Wrapper with Eye Button
        RoundedPanel pnlPinWrapper = new RoundedPanel(10, COLOR_CARD_BG, COLOR_BORDER_PINK);
        pnlPinWrapper.setLayout(new BorderLayout());
        pnlPinWrapper.setPreferredSize(new Dimension(480, 44));
        pnlPinWrapper.setMaximumSize(new Dimension(480, 44));
        pnlPinWrapper.setAlignmentX(Component.LEFT_ALIGNMENT);

        txtLoginPin = new JPasswordField("123456");
        txtLoginPin.setHorizontalAlignment(JPasswordField.CENTER);
        txtLoginPin.setOpaque(false);
        txtLoginPin.setForeground(COLOR_CYAN_LIGHT);
        txtLoginPin.setFont(new Font("Consolas", Font.BOLD, 17));
        txtLoginPin.setBorder(new EmptyBorder(8, 44, 8, 8));
        txtLoginPin.setEchoChar('●');
        txtLoginPin.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) { activeInputField = txtLoginPin; }
        });

        JButton btnEye = createEyeToggleButton(txtLoginPin);
        pnlPinWrapper.add(txtLoginPin, BorderLayout.CENTER);
        pnlPinWrapper.add(btnEye, BorderLayout.EAST);

        lblLoginWarning = new JLabel("Nhập sai mã PIN 3 lần liên tiếp thẻ sẽ tự động khóa", SwingConstants.CENTER);
        lblLoginWarning.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblLoginWarning.setForeground(COLOR_GRAY_TEXT);
        lblLoginWarning.setPreferredSize(new Dimension(480, 24));
        lblLoginWarning.setMaximumSize(new Dimension(480, 24));
        lblLoginWarning.setAlignmentX(Component.LEFT_ALIGNMENT);

        pnlForm.add(lblCardNum);
        pnlForm.add(Box.createVerticalStrut(6));
        pnlForm.add(txtLoginCardNumber);
        pnlForm.add(Box.createVerticalStrut(16));
        pnlForm.add(lblPin);
        pnlForm.add(Box.createVerticalStrut(6));
        pnlForm.add(pnlPinWrapper);
        pnlForm.add(Box.createVerticalStrut(12));
        pnlForm.add(lblLoginWarning);
        pnlForm.add(Box.createVerticalStrut(16));

        // Buttons Login & Cancel
        JPanel pnlBtns = new JPanel(new GridLayout(1, 2, 14, 0));
        pnlBtns.setOpaque(false);
        pnlBtns.setPreferredSize(new Dimension(480, 46));
        pnlBtns.setMaximumSize(new Dimension(480, 46));
        pnlBtns.setAlignmentX(Component.LEFT_ALIGNMENT);

        JButton btnLogin = createRoundedButton("Đăng nhập", COLOR_GREEN_BTN, COLOR_CYAN_LIGHT, Color.WHITE, null, 12);
        btnLogin.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btnLogin.addActionListener(e -> handleLogin());

        JButton btnCancel = createRoundedButton("Làm lại", COLOR_TILE_BG, COLOR_BEZEL, COLOR_DARK_TEXT, COLOR_BORDER_PINK, 12);
        btnCancel.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btnCancel.addActionListener(e -> {
            txtLoginCardNumber.setText("");
            txtLoginPin.setText("");
            lblLoginWarning.setText("Đã xóa thông tin nhập.");
            lblLoginWarning.setForeground(COLOR_GRAY_TEXT);
        });

        pnlBtns.add(btnLogin);
        pnlBtns.add(btnCancel);
        pnlForm.add(pnlBtns);

        pnlCenter.add(pnlForm);
        pnlWrapper.add(pnlCenter);
        panel.add(pnlWrapper, BorderLayout.CENTER);

        // Footer Hotline & Version
        JPanel pnlFooter = new JPanel(new BorderLayout());
        pnlFooter.setOpaque(false);
        pnlFooter.setBorder(new EmptyBorder(6, 18, 10, 18));

        JLabel lblHotline = new JLabel("Hỗ trợ 24/7: 1900 123 456");
        lblHotline.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblHotline.setForeground(COLOR_GRAY_TEXT);

        JLabel lblVer = new JLabel("EPU Bank Kiosk v2.5");
        lblVer.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblVer.setForeground(COLOR_GRAY_TEXT);

        pnlFooter.add(lblHotline, BorderLayout.WEST);
        pnlFooter.add(lblVer, BorderLayout.EAST);
        panel.add(pnlFooter, BorderLayout.SOUTH);

        activeInputField = txtLoginCardNumber;
        return panel;
    }

    private void updateConnectionBadge(boolean tcpConnected) {
        this.lastTcpConnected = tcpConnected;
        if (lblStatusBadge == null) return;
        if (tcpConnected) {
            lblStatusBadge.setText("● Đã kết nối TCP");
            lblStatusBadge.setForeground(new Color(5, 150, 105));
        } else {
            lblStatusBadge.setText("● Chế độ cục bộ");
            lblStatusBadge.setForeground(COLOR_GRAY_TEXT);
        }
    }

    private void sendHeartbeatAsync(String stationId) {
        netExecutor.submit(() -> sendHeartbeatSync(stationId));
    }

    private void sendHeartbeatSync(String stationId) {
        BankSocketProtocol.SocketRequest req = new BankSocketProtocol.SocketRequest(BankSocketProtocol.CMD_HEARTBEAT);
        req.setStationId(stationId);
        req.setClientIp("127.0.0.1");
        try {
            socketClient.send(req);
            SwingUtilities.invokeLater(() -> updateConnectionBadge(true));
        } catch (IOException ex) {
            ATMNetworkManager.sendHeartbeat(stationId, "127.0.0.1");
            SwingUtilities.invokeLater(() -> updateConnectionBadge(false));
        }
    }

    private void sendOfflineSignal(String stationId) {
        BankSocketProtocol.SocketRequest req = new BankSocketProtocol.SocketRequest(BankSocketProtocol.CMD_OFFLINE);
        req.setStationId(stationId);
        try {
            socketClient.send(req);
        } catch (IOException ex) {
            ATMNetworkManager.setStationOffline(stationId);
        }
    }

    private Account fetchAccountViaSocketOrLocal(String accountNumber) {
        BankSocketProtocol.SocketRequest req = new BankSocketProtocol.SocketRequest(BankSocketProtocol.CMD_GET_ACCOUNT);
        req.setStationId(currentAtmId);
        req.setAccountNumber(accountNumber);
        try {
            BankSocketProtocol.SocketResponse resp = socketClient.send(req);
            SwingUtilities.invokeLater(() -> updateConnectionBadge(true));
            return resp.isSuccess() ? resp.getAccount() : null;
        } catch (IOException ex) {
            SwingUtilities.invokeLater(() -> updateConnectionBadge(false));
            return atmService.getAccount(accountNumber);
        }
    }

    private void handleLogin() {
        String card = txtLoginCardNumber.getText().trim();
        String pin = new String(txtLoginPin.getPassword()).trim();

        // Chuẩn hóa: nếu nhập 9704000000001001 -> trích xuất 1001
        String accNum = card;
        if (accNum.length() > 4 && accNum.endsWith("1001")) accNum = "1001";
        else if (accNum.length() > 4 && accNum.endsWith("1002")) accNum = "1002";
        else if (accNum.length() > 4 && accNum.endsWith("1003")) accNum = "1003";

        try {
            Account acc = null;
            BankSocketProtocol.SocketRequest req = new BankSocketProtocol.SocketRequest(BankSocketProtocol.CMD_LOGIN);
            req.setStationId(currentAtmId);
            req.setAccountNumber(accNum);
            req.setPin(pin);
            try {
                BankSocketProtocol.SocketResponse resp = socketClient.send(req);
                updateConnectionBadge(true);
                if (resp.isSuccess()) {
                    acc = resp.getAccount();
                    this.currentSessionToken = resp.getSessionToken();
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
                updateConnectionBadge(false);
                ATMNetworkManager.ensureStationOperational(currentAtmId);
                try {
                    ATMService.SessionLoginResult sessionRes = atmService.loginSession(accNum, pin, currentAtmId);
                    acc = sessionRes.account;
                    this.currentSessionToken = sessionRes.sessionToken;
                } catch (ATMService.ConcurrentSessionException concEx) {
                    ATMNetworkManager.logCustomEvent("[CẢNH BÁO ĐA PHIÊN] Trạm " + currentAtmId + " - STK [" + accNum + "]: " + concEx.getMessage());
                    throw concEx;
                } catch (AccountLockedException lockedEx) {
                    ATMNetworkManager.logCustomEvent("[CẢNH BÁO BẢO MẬT] Khóa thẻ [" + accNum + "] tại trạm " + currentAtmId + ": " + lockedEx.getMessage());
                    throw lockedEx;
                } catch (InvalidCredentialsException credEx) {
                    ATMNetworkManager.logCustomEvent("[CẢNH BÁO PIN] Trạm " + currentAtmId + " - STK [" + accNum + "]: " + credEx.getMessage());
                    throw credEx;
                }
            }
            this.currentAccount = acc;
            loadUserDataToUI();
            showScreen(CARD_MENU);
        } catch (ATMService.ConcurrentSessionException ex) {
            lblLoginWarning.setText(ex.getMessage());
            lblLoginWarning.setForeground(COLOR_RED_BTN);
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Phát hiện đăng nhập đồng thời", JOptionPane.WARNING_MESSAGE);
        } catch (IllegalStateException ex) {
            lblLoginWarning.setText(ex.getMessage());
            lblLoginWarning.setForeground(COLOR_RED_BTN);
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Trạm ATM đang bảo trì", JOptionPane.WARNING_MESSAGE);
        } catch (InvalidCredentialsException ex) {
            lblLoginWarning.setText(ex.getMessage());
            lblLoginWarning.setForeground(COLOR_RED_BTN);
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Lỗi xác thực", JOptionPane.ERROR_MESSAGE);
        } catch (AccountLockedException ex) {
            lblLoginWarning.setText(ex.getMessage());
            lblLoginWarning.setForeground(COLOR_RED_BTN);
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Thẻ bị khóa", JOptionPane.ERROR_MESSAGE);
        }
    }

    public void refreshCurrentAccount() {
        if (currentAccount != null) {
            Account fresh = fetchAccountViaSocketOrLocal(currentAccount.getAccountNumber());
            if (fresh != null) {
                this.currentAccount = fresh;
            }
        }
    }

    private void loadUserDataToUI() {
        refreshCurrentAccount();
        if (currentAccount != null) {
            lblMenuUserAccount.setText(currentAccount.getOwnerName() + " • STK: " + currentAccount.getAccountNumber());
            lblMenuUserBalance.setText(df.format(currentAccount.getBalance()));
            if (lblMenuStationInfo != null) {
                lblMenuStationInfo.setText("Trạm: " + currentAtmId + " • Email OTP: " + currentAccount.getEmail());
            }
            if (lblWithdrawBalance != null) {
                lblWithdrawBalance.setText("Số dư hiện tại: " + df.format(currentAccount.getBalance())
                        + " (Hạn mức ngày còn: " + df.format(currentAccount.getRemainingDailyWithdrawLimit()) + ")");
            }
        }
    }

    // =========================================================================
    // MÀN HÌNH 2: MENU CHỨC NĂNG CHÍNH (UcScreenMenu)
    // =========================================================================
    private JPanel buildMenuPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 14));
        panel.setOpaque(false);
        panel.setBorder(new EmptyBorder(16, 24, 14, 24));

        // Top Banner: Xin chào chủ thẻ + Số dư khả dụng (Bo góc mềm)
        RoundedPanel pnlBanner = new RoundedPanel(14, COLOR_CARD_BG, COLOR_BORDER_PINK);
        pnlBanner.setLayout(new BorderLayout());
        pnlBanner.setBorder(new EmptyBorder(16, 24, 16, 24));

        JPanel pnlUser = new JPanel(new GridLayout(2, 1, 0, 2));
        pnlUser.setOpaque(false);
        JLabel lblWelcome = new JLabel("Xin chào quý khách");
        lblWelcome.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        lblWelcome.setForeground(COLOR_GRAY_TEXT);
        lblMenuUserAccount = new JLabel("NGUYỄN VĂN AN (STK: 1001)");
        lblMenuUserAccount.setFont(new Font("Segoe UI", Font.BOLD, 20));
        lblMenuUserAccount.setForeground(COLOR_DARK_TEXT);
        pnlUser.add(lblWelcome);
        pnlUser.add(lblMenuUserAccount);

        JPanel pnlBal = new JPanel(new GridLayout(2, 1, 0, 2));
        pnlBal.setOpaque(false);
        JLabel lblBalTitle = new JLabel("Số dư khả dụng", SwingConstants.RIGHT);
        lblBalTitle.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        lblBalTitle.setForeground(COLOR_GRAY_TEXT);
        lblMenuUserBalance = new JLabel("8,500,000 VNĐ", SwingConstants.RIGHT);
        lblMenuUserBalance.setFont(new Font("Segoe UI", Font.BOLD, 24));
        lblMenuUserBalance.setForeground(COLOR_CYAN_LIGHT);
        pnlBal.add(lblBalTitle);
        pnlBal.add(lblMenuUserBalance);

        pnlBanner.add(pnlUser, BorderLayout.WEST);
        pnlBanner.add(pnlBal, BorderLayout.EAST);
        panel.add(pnlBanner, BorderLayout.NORTH);

        // Middle: 4 Big Rounded Cards (2x2)
        JPanel pnlGrid = new JPanel(new GridLayout(2, 2, 16, 16));
        pnlGrid.setOpaque(false);
        pnlGrid.setBorder(new EmptyBorder(6, 0, 6, 0));

        pnlGrid.add(createMenuTile("Rút tiền mặt", "Chọn nhanh mệnh giá hoặc nhập số khác", e -> {
            loadUserDataToUI();
            showScreen(CARD_WITHDRAW);
        }));

        pnlGrid.add(createMenuTile("Chuyển khoản 24/7", "Chuyển tiền nhanh giữa các tài khoản", e -> {
            loadUserDataToUI();
            showScreen(CARD_TRANSFER);
        }));

        pnlGrid.add(createMenuTile("Đổi mã PIN", "Cập nhật mã bảo mật 6 chữ số", e -> {
            showScreen(CARD_CHANGE_PIN);
        }));

        pnlGrid.add(createMenuTile("Lịch sử & Sao kê", "Xem tất cả giao dịch & tùy chọn xuất biên lai", e -> {
            openHistoryWithOtp();
        }));

        panel.add(pnlGrid, BorderLayout.CENTER);

        // Footer: Trạm ATM + Đăng xuất
        JPanel pnlFooter = new JPanel(new BorderLayout());
        pnlFooter.setOpaque(false);
        pnlFooter.setBorder(new EmptyBorder(4, 2, 2, 2));

        lblMenuStationInfo = new JLabel("Trạm giao dịch: ATM01 (Cầu Giấy)");
        lblMenuStationInfo.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblMenuStationInfo.setForeground(COLOR_GRAY_TEXT);

        JButton btnEmailOtp = createRoundedButton("Cập nhật Email OTP", COLOR_CARD_BG, COLOR_TILE_BG, COLOR_DARK_TEXT, COLOR_BORDER_PINK, 12);
        btnEmailOtp.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnEmailOtp.setBorder(new EmptyBorder(10, 16, 10, 16));
        btnEmailOtp.addActionListener(e -> handleUpdateEmailOtp());

        JButton btnLogout = createRoundedButton("Đăng xuất", COLOR_RED_BTN, new Color(225, 29, 72), Color.WHITE, null, 12);
        btnLogout.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnLogout.setBorder(new EmptyBorder(10, 22, 10, 22));
        btnLogout.addActionListener(e -> {
            int ret = JOptionPane.showConfirmDialog(this,
                    "Quý khách có chắc muốn kết thúc phiên giao dịch và nhận lại thẻ?",
                    "Xác nhận đăng xuất", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (ret == JOptionPane.YES_OPTION) {
                performSessionLogout();
                txtLoginPin.setText("");
                lblLoginWarning.setText("Đã đăng xuất an toàn. Mời nhận lại thẻ.");
                lblLoginWarning.setForeground(new Color(5, 150, 105));
                showScreen(CARD_LOGIN);
            }
        });

        JPanel pnlFooterRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        pnlFooterRight.setOpaque(false);
        pnlFooterRight.add(btnEmailOtp);
        pnlFooterRight.add(btnLogout);

        pnlFooter.add(lblMenuStationInfo, BorderLayout.WEST);
        pnlFooter.add(pnlFooterRight, BorderLayout.EAST);
        panel.add(pnlFooter, BorderLayout.SOUTH);

        return panel;
    }

    private JButton createMenuTile(String title, String subtitle, java.awt.event.ActionListener al) {
        JButton btn = createRoundedButton("<html><div style='text-align:left; padding-left:10px;'>"
                + "<b style='font-size:17px; color:" + toHex(COLOR_DARK_TEXT) + ";'>" + title + "</b><br>"
                + "<span style='font-size:12px; color:" + toHex(COLOR_GRAY_TEXT) + "; font-weight:normal;'>" + subtitle + "</span>"
                + "</div></html>",
                COLOR_CARD_BG, COLOR_TILE_BG, COLOR_DARK_TEXT, COLOR_BORDER_PINK, 16);
        btn.setBorder(new EmptyBorder(16, 18, 16, 18));
        btn.setHorizontalAlignment(SwingConstants.LEFT);
        btn.addActionListener(al);
        return btn;
    }

    // =========================================================================
    // MÀN HÌNH 3: RÚT TIỀN (UcScreenWithdraw)
    // =========================================================================
    private JPanel buildWithdrawPanel() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);

        // Center Header Title + 6 Buttons Grid + Actions (grouped tightly in center)
        JPanel pnlWrapper = new JPanel(new GridBagLayout());
        pnlWrapper.setOpaque(false);

        JPanel pnlCenter = new JPanel();
        pnlCenter.setLayout(new BoxLayout(pnlCenter, BoxLayout.Y_AXIS));
        pnlCenter.setOpaque(false);
        pnlCenter.setBorder(new EmptyBorder(8, 30, 10, 30));

        JLabel lblTitle = new JLabel("Chọn số tiền cần rút", SwingConstants.CENTER);
        lblTitle.setFont(new Font("Segoe UI", Font.BOLD, 26));
        lblTitle.setForeground(COLOR_DARK_TEXT);
        lblTitle.setAlignmentX(Component.CENTER_ALIGNMENT);

        lblWithdrawBalance = new JLabel("Số dư hiện tại: 8,500,000 VNĐ", SwingConstants.CENTER);
        lblWithdrawBalance.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        lblWithdrawBalance.setForeground(COLOR_GRAY_TEXT);
        lblWithdrawBalance.setAlignmentX(Component.CENTER_ALIGNMENT);

        pnlCenter.add(lblTitle);
        pnlCenter.add(Box.createVerticalStrut(4));
        pnlCenter.add(lblWithdrawBalance);
        pnlCenter.add(Box.createVerticalStrut(16));

        JPanel pnlGrid = new JPanel(new GridLayout(3, 2, 16, 16));
        pnlGrid.setOpaque(false);
        pnlGrid.setPreferredSize(new Dimension(660, 282));
        pnlGrid.setMaximumSize(new Dimension(700, 300));
        pnlGrid.setAlignmentX(Component.CENTER_ALIGNMENT);

        btnSel100k = createWithdrawBtn("100.000 VNĐ", 100000);
        btnSel200k = createWithdrawBtn("200.000 VNĐ", 200000);
        btnSel500k = createWithdrawBtn("500.000 VNĐ", 500000);
        btnSel1m = createWithdrawBtn("1.000.000 VNĐ", 1000000);
        btnSel2m = createWithdrawBtn("2.000.000 VNĐ", 2000000);
        btnSelCustom = createWithdrawBtn("Nhập số khác...", -1);

        selectWithdrawBtn(btnSel500k, 500000);

        pnlGrid.add(btnSel100k);
        pnlGrid.add(btnSel200k);
        pnlGrid.add(btnSel500k);
        pnlGrid.add(btnSel1m);
        pnlGrid.add(btnSel2m);
        pnlGrid.add(btnSelCustom);
        pnlCenter.add(pnlGrid);

        // Note lock label
        RoundedPanel pnlNote = new RoundedPanel(10, COLOR_CARD_BG, COLOR_BORDER_PINK);
        pnlNote.setLayout(new BorderLayout());
        pnlNote.setBorder(new EmptyBorder(10, 16, 10, 16));
        pnlNote.setPreferredSize(new Dimension(660, 42));
        pnlNote.setMaximumSize(new Dimension(700, 42));
        pnlNote.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel lblNote = new JLabel("Số tiền rút là bội số của 50.000 VNĐ (tối đa 5.000.000 VNĐ/lần)", SwingConstants.CENTER);
        lblNote.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblNote.setForeground(COLOR_GRAY_TEXT);
        pnlNote.add(lblNote, BorderLayout.CENTER);

        pnlCenter.add(Box.createVerticalStrut(12));
        pnlCenter.add(pnlNote);
        pnlCenter.add(Box.createVerticalStrut(14));

        // Bottom Actions
        JPanel pnlBottom = new JPanel(new GridLayout(1, 2, 18, 0));
        pnlBottom.setOpaque(false);
        pnlBottom.setPreferredSize(new Dimension(660, 46));
        pnlBottom.setMaximumSize(new Dimension(700, 46));
        pnlBottom.setAlignmentX(Component.CENTER_ALIGNMENT);

        JButton btnBack = createRoundedButton("Quay lại", COLOR_CARD_BG, COLOR_TILE_BG, COLOR_DARK_TEXT, COLOR_BORDER_PINK, 12);
        btnBack.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btnBack.addActionListener(e -> showScreen(CARD_MENU));

        JButton btnConfirm = createRoundedButton("Xác nhận rút tiền", COLOR_GREEN_BTN, COLOR_CYAN_LIGHT, Color.WHITE, null, 12);
        btnConfirm.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btnConfirm.addActionListener(e -> handleWithdrawConfirm());

        pnlBottom.add(btnBack);
        pnlBottom.add(btnConfirm);
        pnlCenter.add(pnlBottom);

        pnlWrapper.add(pnlCenter);
        panel.add(pnlWrapper, BorderLayout.CENTER);

        return panel;
    }

    private JButton createWithdrawBtn(String text, double amount) {
        JButton btn = createRoundedButton(text, COLOR_CARD_BG, COLOR_TILE_BG, COLOR_DARK_TEXT, COLOR_BORDER_PINK, 14);
        btn.setFont(new Font("Segoe UI", Font.BOLD, 15));
        btn.addActionListener(e -> {
            if (amount > 0) {
                // Khi bấm vào các mệnh giá có sẵn (100k, 200k, 500k, 1M, 2M)
                selectWithdrawBtn(btn, amount);
            } else {
                // Khi bấm vào ô NHẬP SỐ KHÁC...
                String input = JOptionPane.showInputDialog(this,
                        "Nhập số tiền muốn rút (bội số của 50.000 VNĐ, tối đa 5.000.000 VNĐ):",
                        "Nhập số tiền", JOptionPane.QUESTION_MESSAGE);
                if (input != null && !input.trim().isEmpty()) {
                    try {
                        double customAmt = Double.parseDouble(input.replaceAll("[^0-9]", ""));

                        // 1. Kiểm tra bội số 50.000 VNĐ
                        if (customAmt <= 0 || customAmt % 50000 != 0) {
                            JOptionPane.showMessageDialog(this,
                                    "Số tiền rút phải là bội số của 50.000 VNĐ (ví dụ: 100.000, 250.000, 500.000 VNĐ)!",
                                    "Số tiền không hợp lệ", JOptionPane.WARNING_MESSAGE);
                            return;
                        }

                        // 2. Kiểm tra hạn mức 5.000.000 VNĐ
                        if (customAmt > 5000000.0) {
                            JOptionPane.showMessageDialog(this,
                                    "Hạn mức rút tiền tối đa cho một lần giao dịch là 5.000.000 VNĐ!",
                                    "Vượt quá hạn mức", JOptionPane.WARNING_MESSAGE);
                            return;
                        }

                        // 3. Cập nhật số tiền và hiển thị số tiền vừa nhập lên chính ô nút bấm
                        selectWithdrawBtn(btn, customAmt);
                        btn.setText(df.format(customAmt) + " VNĐ");

                        // 4. TỰ ĐỘNG THỰC HIỆN RÚT TIỀN LUÔN KHI BẤM OK
                        handleWithdrawConfirm();

                    } catch (NumberFormatException ex) {
                        JOptionPane.showMessageDialog(this, "Số tiền nhập vào không hợp lệ!", "Lỗi", JOptionPane.ERROR_MESSAGE);
                    }
                }
            }
        });
        return btn;
    }

    private void selectWithdrawBtn(JButton btn, double amt) {
        this.selectedWithdrawAmount = amt;
        JButton[] all = {btnSel100k, btnSel200k, btnSel500k, btnSel1m, btnSel2m, btnSelCustom};
        for (JButton b : all) {
            if (b != null) {
                b.setBackground(COLOR_CARD_BG);
                b.setForeground(COLOR_DARK_TEXT);
            }
        }
        btn.setBackground(COLOR_SELECTED_CYAN);
        btn.setForeground(Color.WHITE);
    }

    private void performSessionLogout() {
        if (currentAccount == null) return;
        String accNum = currentAccount.getAccountNumber();
        String tok = currentSessionToken;
        this.currentAccount = null;
        this.currentSessionToken = null;
        BankSocketProtocol.SocketRequest req = new BankSocketProtocol.SocketRequest(BankSocketProtocol.CMD_LOGOUT);
        req.setStationId(currentAtmId);
        req.setAccountNumber(accNum);
        req.setSessionToken(tok);
        try {
            socketClient.send(req);
        } catch (IOException ex) {
            atmService.logoutSession(accNum, tok);
        }
    }

    private void handleUpdateEmailOtp() {
        if (currentAccount == null) return;
        String input = JOptionPane.showInputDialog(this,
                "Nhập địa chỉ Email dùng để nhận mã bảo mật OTP (ví dụ: tenban@gmail.com):",
                currentAccount.getEmail());
        if (input == null || input.trim().isEmpty()) return;
        try {
            BankSocketProtocol.SocketRequest req = new BankSocketProtocol.SocketRequest(BankSocketProtocol.CMD_UPDATE_EMAIL);
            req.setStationId(currentAtmId);
            req.setAccountNumber(currentAccount.getAccountNumber());
            req.setEmail(input.trim());
            try {
                BankSocketProtocol.SocketResponse resp = socketClient.send(req);
                updateConnectionBadge(true);
                if (!resp.isSuccess()) {
                    throw new IllegalArgumentException(resp.getMessage());
                }
                if (resp.getAccount() != null) this.currentAccount = resp.getAccount();
            } catch (IOException ioEx) {
                updateConnectionBadge(false);
                atmService.updateAccountEmail(currentAccount.getAccountNumber(), input.trim());
                refreshCurrentAccount();
            }
            loadUserDataToUI();
            JOptionPane.showMessageDialog(this,
                    "Đã cập nhật Email nhận mã OTP thành: " + currentAccount.getEmail(),
                    "Cập nhật thành công", JOptionPane.INFORMATION_MESSAGE);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Lỗi cập nhật Email", JOptionPane.ERROR_MESSAGE);
        }
    }

    private String sendOtpRequest(String reason) {
        if (currentAccount == null) return "";
        BankSocketProtocol.SocketRequest otpReq = new BankSocketProtocol.SocketRequest(BankSocketProtocol.CMD_REQUEST_OTP);
        otpReq.setStationId(currentAtmId);
        otpReq.setAccountNumber(currentAccount.getAccountNumber());
        otpReq.setNote(reason);
        try {
            BankSocketProtocol.SocketResponse otpResp = socketClient.send(otpReq);
            updateConnectionBadge(true);
            return otpResp.getMessage();
        } catch (IOException ioEx) {
            updateConnectionBadge(false);
            EmailOtpService.OtpDeliveryResult res = EmailOtpService.issueAndSendOtp(
                    currentAccount.getAccountNumber(),
                    currentAccount.getOwnerName(),
                    currentAccount.getEmail(),
                    currentAtmId,
                    reason
            );
            return res.statusMessage;
        }
    }

    private String promptEmailOtpDialog(String reason) {
        if (currentAccount == null) return null;
        String initialStatus = sendOtpRequest(reason);
        final String[] result = new String[1];
        JDialog dlg = createEmailOtpDialog(reason, initialStatus, result);
        dlg.setVisible(true);
        return result[0];
    }

    public JDialog createEmailOtpDialog(String reason, String initialStatus, String[] resultOut) {
        boolean isAlert = reason != null && reason.contains("Cảnh báo");

        JDialog dlg = new JDialog(this, "XÁC THỰC MÃ OTP QUA EMAIL - EPU BANK", true);
        dlg.setSize(600, 505);
        dlg.setMinimumSize(new Dimension(580, 480));
        dlg.setLocationRelativeTo(this);
        dlg.getContentPane().setBackground(COLOR_BEZEL);
        dlg.setLayout(new BorderLayout());

        JPanel pnlOuter = new JPanel(new BorderLayout());
        pnlOuter.setBackground(COLOR_BEZEL);
        pnlOuter.setBorder(new EmptyBorder(14, 16, 14, 16));

        RoundedPanel pnlCard = new RoundedPanel(18, COLOR_CARD_BG, COLOR_BORDER_PINK);
        pnlCard.setLayout(new GridBagLayout());
        pnlCard.setBorder(new EmptyBorder(20, 26, 20, 26));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.CENTER;

        JLabel lblTitle = new JLabel("Xác thực bảo mật 2 lớp (Email OTP)", SwingConstants.CENTER);
        lblTitle.setFont(new Font("Segoe UI", Font.BOLD, 21));
        lblTitle.setForeground(COLOR_CYAN_LIGHT);
        gbc.insets = new Insets(0, 0, 6, 0);
        pnlCard.add(lblTitle, gbc);

        JLabel lblReason = new JLabel(
                "<html><body style='text-align:center;'>" + (reason != null ? reason : "Xác thực mã OTP qua Email") + "</body></html>",
                SwingConstants.CENTER
        );
        lblReason.setFont(new Font("Segoe UI", isAlert ? Font.BOLD : Font.PLAIN, 12));
        lblReason.setForeground(isAlert ? COLOR_RED_BTN : COLOR_GRAY_TEXT);
        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 12, 0);
        pnlCard.add(lblReason, gbc);

        RoundedPanel pnlStatus = new RoundedPanel(10, COLOR_TILE_BG, COLOR_BORDER_PINK);
        pnlStatus.setLayout(new BorderLayout());
        pnlStatus.setBorder(new EmptyBorder(10, 14, 10, 14));
        pnlStatus.setPreferredSize(new Dimension(480, 78));

        JTextArea txtInfo = new JTextArea(initialStatus != null ? initialStatus : "", 3, 44);
        txtInfo.setLineWrap(true);
        txtInfo.setWrapStyleWord(true);
        txtInfo.setEditable(false);
        txtInfo.setOpaque(false);
        txtInfo.setFocusable(false);
        txtInfo.setBorder(null);
        txtInfo.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        txtInfo.setForeground(COLOR_DARK_TEXT);
        pnlStatus.add(txtInfo, BorderLayout.CENTER);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 8, 0);
        pnlCard.add(pnlStatus, gbc);

        // Thanh trạng thái & nút cấu hình nhanh Gmail SMTP thật ngay trên popup OTP
        JPanel pnlSmtpBar = new JPanel(new BorderLayout(8, 0));
        pnlSmtpBar.setOpaque(false);
        pnlSmtpBar.setPreferredSize(new Dimension(480, 32));
        JLabel lblSmtpMode = new JLabel();
        lblSmtpMode.setFont(new Font("Segoe UI", Font.ITALIC, 11));
        JButton btnConfigSmtp = createRoundedButton("Cấu hình Gmail SMTP", COLOR_CARD_BG, COLOR_TILE_BG, COLOR_CYAN_LIGHT, COLOR_BORDER_PINK, 8);
        btnConfigSmtp.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnConfigSmtp.setPreferredSize(new Dimension(168, 30));

        Runnable refreshSmtpBar = () -> {
            Properties cfg = EmailOtpService.loadSmtpConfig();
            boolean configured = EmailOtpService.isSmtpConfigured();
            if (configured) {
                lblSmtpMode.setText("Gmail SMTP: " + cfg.getProperty("smtp.username", ""));
                lblSmtpMode.setForeground(COLOR_GREEN_BTN);
                btnConfigSmtp.setText("Đổi Gmail gửi OTP");
            } else {
                lblSmtpMode.setText("Chế độ mô phỏng (chưa cài Gmail SMTP)");
                lblSmtpMode.setForeground(COLOR_GRAY_TEXT);
                btnConfigSmtp.setText("Cấu hình Gmail SMTP");
            }
        };
        refreshSmtpBar.run();
        pnlSmtpBar.add(lblSmtpMode, BorderLayout.CENTER);
        pnlSmtpBar.add(btnConfigSmtp, BorderLayout.EAST);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 10, 0);
        pnlCard.add(pnlSmtpBar, gbc);

        JLabel lblPrompt = new JLabel("Nhập mã OTP gồm 6 chữ số:", SwingConstants.LEFT);
        lblPrompt.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblPrompt.setForeground(COLOR_DARK_TEXT);
        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 6, 0);
        pnlCard.add(lblPrompt, gbc);

        JTextField txtOtp = new JTextField();
        txtOtp.setOpaque(false);
        txtOtp.setFont(new Font("Consolas", Font.BOLD, 22));
        txtOtp.setForeground(COLOR_CYAN_LIGHT);
        txtOtp.setHorizontalAlignment(JTextField.CENTER);
        txtOtp.setBorder(new RoundedBorder(10, COLOR_BORDER_PINK, 8, 12));
        txtOtp.setPreferredSize(new Dimension(460, 48));
        txtOtp.addActionListener(e -> {
            if (resultOut != null) resultOut[0] = txtOtp.getText().trim();
            dlg.dispose();
        });
        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 14, 0);
        pnlCard.add(txtOtp, gbc);

        JPanel pnlBtns = new JPanel(new GridLayout(1, 3, 10, 0));
        pnlBtns.setOpaque(false);
        pnlBtns.setPreferredSize(new Dimension(460, 44));

        JButton btnResend = createRoundedButton("Gửi lại mã", COLOR_CARD_BG, COLOR_TILE_BG, COLOR_DARK_TEXT, COLOR_BORDER_PINK, 10);
        btnResend.setFont(new Font("Segoe UI", Font.BOLD, 12));

        JButton btnCancel = createRoundedButton("Hủy bỏ", COLOR_TILE_BG, COLOR_BEZEL, COLOR_DARK_TEXT, COLOR_BORDER_PINK, 10);
        btnCancel.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnCancel.addActionListener(e -> {
            if (resultOut != null) resultOut[0] = null;
            dlg.dispose();
        });

        JButton btnOk = createRoundedButton("Xác nhận OTP", COLOR_GREEN_BTN, COLOR_CYAN_LIGHT, Color.WHITE, null, 10);
        btnOk.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnOk.addActionListener(e -> {
            if (resultOut != null) resultOut[0] = txtOtp.getText().trim();
            dlg.dispose();
        });

        btnResend.addActionListener(e -> {
            String target = currentAccount != null ? currentAccount.getEmail() : "Email";
            txtInfo.setText("Đang gửi mã OTP tới " + target + "...");
            btnResend.setEnabled(false);
            btnConfigSmtp.setEnabled(false);
            btnOk.setEnabled(false);
            dlg.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
            new SwingWorker<String, Void>() {
                @Override
                protected String doInBackground() {
                    return sendOtpRequest(reason);
                }

                @Override
                protected void done() {
                    try {
                        String newStatus = get();
                        txtInfo.setText(newStatus != null ? newStatus : "");
                    } catch (Exception ex) {
                        txtInfo.setText("Lỗi gửi OTP: " + ex.getMessage());
                    } finally {
                        refreshSmtpBar.run();
                        btnResend.setEnabled(true);
                        btnConfigSmtp.setEnabled(true);
                        btnOk.setEnabled(true);
                        dlg.setCursor(Cursor.getDefaultCursor());
                        dlg.validate();
                        txtOtp.setText("");
                        txtOtp.requestFocusInWindow();
                    }
                }
            }.execute();
        });

        btnConfigSmtp.addActionListener(e -> openQuickSmtpConfigDialog(dlg, () -> {
            refreshSmtpBar.run();
            btnResend.doClick();
        }));

        pnlBtns.add(btnResend);
        pnlBtns.add(btnCancel);
        pnlBtns.add(btnOk);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 0, 0);
        pnlCard.add(pnlBtns, gbc);

        pnlOuter.add(pnlCard, BorderLayout.CENTER);
        dlg.add(pnlOuter, BorderLayout.CENTER);
        SwingUtilities.invokeLater(txtOtp::requestFocusInWindow);
        return dlg;
    }

    private void openQuickSmtpConfigDialog(JDialog owner, Runnable onSaved) {
        Properties cfg = EmailOtpService.loadSmtpConfig();
        String savedUser = cfg.getProperty("smtp.username", "").trim();
        String defaultUser = !savedUser.isEmpty() ? savedUser
                : (currentAccount != null && currentAccount.getEmail() != null && currentAccount.getEmail().contains("@")
                        ? currentAccount.getEmail().trim() : "");
        String savedPass = cfg.getProperty("smtp.password", "").trim();

        JDialog sub = new JDialog(owner, "CẤU HÌNH GMAIL SMTP GỬI OTP THẬT", true);
        sub.setSize(540, 415);
        sub.setLocationRelativeTo(owner);
        sub.getContentPane().setBackground(COLOR_BEZEL);
        sub.setLayout(new BorderLayout());

        JPanel pnlOuter = new JPanel(new BorderLayout());
        pnlOuter.setBackground(COLOR_BEZEL);
        pnlOuter.setBorder(new EmptyBorder(12, 14, 12, 14));

        RoundedPanel pnlCard = new RoundedPanel(16, COLOR_CARD_BG, COLOR_BORDER_PINK);
        pnlCard.setLayout(new BoxLayout(pnlCard, BoxLayout.Y_AXIS));
        pnlCard.setBorder(new EmptyBorder(16, 20, 16, 20));

        JLabel lblTitle = new JLabel("Thiết lập Gmail gửi mã OTP thật");
        lblTitle.setFont(new Font("Segoe UI", Font.BOLD, 16));
        lblTitle.setForeground(COLOR_CYAN_LIGHT);
        lblTitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        JTextArea txtGuide = new JTextArea(
                "1. Bấm nút bên dưới để mở trang Mật khẩu ứng dụng Google (yêu cầu bật Xác minh 2 bước)\n"
                + "2. Tạo App Password tên \"EPU Bank ATM\" rồi copy 16 ký tự\n"
                + "3. Dán 16 ký tự vào ô bên dưới và bấm Lưu & Gửi lại OTP thật:"
        );
        txtGuide.setEditable(false);
        txtGuide.setFocusable(false);
        txtGuide.setOpaque(false);
        txtGuide.setLineWrap(true);
        txtGuide.setWrapStyleWord(true);
        txtGuide.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        txtGuide.setForeground(COLOR_GRAY_TEXT);
        txtGuide.setAlignmentX(Component.LEFT_ALIGNMENT);
        txtGuide.setMaximumSize(new Dimension(480, 56));

        JButton btnOpenGoogle = createRoundedButton("Mở trang lấy App Password (myaccount.google.com)", COLOR_TILE_BG, COLOR_BEZEL, COLOR_CYAN_LIGHT, COLOR_BORDER_PINK, 8);
        btnOpenGoogle.setFont(new Font("Segoe UI", Font.BOLD, 11));
        btnOpenGoogle.setMaximumSize(new Dimension(480, 32));
        btnOpenGoogle.setAlignmentX(Component.LEFT_ALIGNMENT);
        btnOpenGoogle.addActionListener(e -> {
            String url = "https://myaccount.google.com/apppasswords";
            try {
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                    Desktop.getDesktop().browse(new java.net.URI(url));
                } else {
                    Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(url), null);
                    JOptionPane.showMessageDialog(sub, "Đã copy đường dẫn vào Clipboard:\n" + url, "Mở trình duyệt", JOptionPane.INFORMATION_MESSAGE);
                }
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(sub, "Vui lòng mở link sau trên trình duyệt:\n" + url, "Hướng dẫn", JOptionPane.INFORMATION_MESSAGE);
            }
        });

        JLabel lblUser = new JLabel("Gmail người gửi (smtp.gmail.com:587):");
        lblUser.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblUser.setForeground(COLOR_DARK_TEXT);
        lblUser.setAlignmentX(Component.LEFT_ALIGNMENT);

        JTextField txtUser = new JTextField(defaultUser);
        txtUser.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        txtUser.setBorder(new RoundedBorder(8, COLOR_BORDER_PINK, 6, 10));
        txtUser.setMaximumSize(new Dimension(480, 36));
        txtUser.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel lblPass = new JLabel("Mật khẩu ứng dụng Google (16 ký tự, KHÔNG phải mật khẩu Gmail):");
        lblPass.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblPass.setForeground(COLOR_DARK_TEXT);
        lblPass.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPasswordField txtPass = new JPasswordField(savedPass);
        txtPass.setFont(new Font("Consolas", Font.BOLD, 14));
        txtPass.setBorder(new RoundedBorder(8, COLOR_BORDER_PINK, 6, 10));
        txtPass.setMaximumSize(new Dimension(480, 36));
        txtPass.setAlignmentX(Component.LEFT_ALIGNMENT);
        char defaultEcho = txtPass.getEchoChar();

        JPanel pnlShowPaste = new JPanel(new BorderLayout(8, 0));
        pnlShowPaste.setOpaque(false);
        pnlShowPaste.setMaximumSize(new Dimension(480, 26));
        pnlShowPaste.setAlignmentX(Component.LEFT_ALIGNMENT);

        JCheckBox chkShow = new JCheckBox("Hiện mật khẩu ứng dụng");
        chkShow.setOpaque(false);
        chkShow.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        chkShow.setForeground(COLOR_GRAY_TEXT);
        chkShow.addActionListener(e -> txtPass.setEchoChar(chkShow.isSelected() ? (char) 0 : defaultEcho));

        JButton btnPaste = createRoundedButton("Dán từ Clipboard", COLOR_TILE_BG, COLOR_BEZEL, COLOR_DARK_TEXT, COLOR_BORDER_PINK, 6);
        btnPaste.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        btnPaste.setPreferredSize(new Dimension(126, 24));
        btnPaste.addActionListener(e -> {
            try {
                java.awt.datatransfer.Transferable t = Toolkit.getDefaultToolkit().getSystemClipboard().getContents(null);
                if (t != null && t.isDataFlavorSupported(java.awt.datatransfer.DataFlavor.stringFlavor)) {
                    String clip = ((String) t.getTransferData(java.awt.datatransfer.DataFlavor.stringFlavor)).replace(" ", "").trim();
                    txtPass.setText(clip);
                }
            } catch (Exception ignored) {}
        });
        pnlShowPaste.add(chkShow, BorderLayout.WEST);
        pnlShowPaste.add(btnPaste, BorderLayout.EAST);

        JPanel pnlBtns = new JPanel(new GridLayout(1, 2, 10, 0));
        pnlBtns.setOpaque(false);
        pnlBtns.setMaximumSize(new Dimension(480, 38));
        pnlBtns.setAlignmentX(Component.LEFT_ALIGNMENT);

        JButton btnCancel = createRoundedButton("Hủy", COLOR_TILE_BG, COLOR_BEZEL, COLOR_DARK_TEXT, COLOR_BORDER_PINK, 8);
        btnCancel.addActionListener(e -> sub.dispose());

        JButton btnSave = createRoundedButton("Lưu & Gửi lại OTP thật", COLOR_GREEN_BTN, COLOR_CYAN_LIGHT, Color.WHITE, null, 8);
        btnSave.addActionListener(e -> {
            String u = txtUser.getText().trim();
            String p = new String(txtPass.getPassword()).replace(" ", "").trim();
            if (u.isEmpty() || !u.contains("@") || p.isEmpty()) {
                JOptionPane.showMessageDialog(sub,
                        "Vui lòng nhập đầy đủ địa chỉ Gmail và Mật khẩu ứng dụng 16 ký tự!",
                        "Thiếu thông tin", JOptionPane.WARNING_MESSAGE);
                return;
            }
            try {
                EmailOtpService.saveSmtpConfig("smtp.gmail.com", "587", true, u, p);
                sub.dispose();
                if (onSaved != null) onSaved.run();
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(sub, "Lỗi lưu cấu hình SMTP: " + ex.getMessage(),
                        "Lỗi", JOptionPane.ERROR_MESSAGE);
            }
        });

        pnlBtns.add(btnCancel);
        pnlBtns.add(btnSave);

        pnlCard.add(lblTitle);
        pnlCard.add(Box.createVerticalStrut(6));
        pnlCard.add(txtGuide);
        pnlCard.add(Box.createVerticalStrut(6));
        pnlCard.add(btnOpenGoogle);
        pnlCard.add(Box.createVerticalStrut(10));
        pnlCard.add(lblUser);
        pnlCard.add(Box.createVerticalStrut(4));
        pnlCard.add(txtUser);
        pnlCard.add(Box.createVerticalStrut(8));
        pnlCard.add(lblPass);
        pnlCard.add(Box.createVerticalStrut(4));
        pnlCard.add(txtPass);
        pnlCard.add(Box.createVerticalStrut(4));
        pnlCard.add(pnlShowPaste);
        pnlCard.add(Box.createVerticalStrut(12));
        pnlCard.add(pnlBtns);

        pnlOuter.add(pnlCard, BorderLayout.CENTER);
        sub.add(pnlOuter, BorderLayout.CENTER);
        sub.setVisible(true);
    }

    private void openHistoryWithOtp() {
        if (currentAccount == null) return;
        String otpCode = null;
        while (true) {
            try {
                BankSocketProtocol.SocketRequest req = new BankSocketProtocol.SocketRequest(BankSocketProtocol.CMD_VERIFY_HISTORY_OTP);
                req.setStationId(currentAtmId);
                req.setAccountNumber(currentAccount.getAccountNumber());
                req.setSessionToken(currentSessionToken);
                req.setOtpCode(otpCode);
                try {
                    BankSocketProtocol.SocketResponse resp = socketClient.send(req);
                    updateConnectionBadge(true);
                    if (resp.isSuccess()) {
                        if (resp.getAccount() != null) this.currentAccount = resp.getAccount();
                        loadHistoryTable();
                        showScreen(CARD_HISTORY);
                        return;
                    } else if (BankSocketProtocol.ERR_OTP_REQUIRED.equals(resp.getErrorType())) {
                        otpCode = promptEmailOtpDialog(resp.getMessage());
                        if (otpCode == null) return;
                        continue;
                    } else {
                        throw new IllegalStateException(resp.getMessage());
                    }
                } catch (IOException ioEx) {
                    updateConnectionBadge(false);
                    ATMNetworkManager.ensureStationOperational(currentAtmId);
                    try {
                        Account acc = atmService.verifyOtpForHistory(
                                currentAccount.getAccountNumber(), currentAtmId, currentSessionToken, otpCode);
                        if (acc != null) this.currentAccount = acc;
                        loadHistoryTable();
                        showScreen(CARD_HISTORY);
                        return;
                    } catch (ATMService.OtpRequiredException otpEx) {
                        otpCode = promptEmailOtpDialog(otpEx.getMessage());
                        if (otpCode == null) return;
                    }
                }
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "Lỗi xác thực OTP", JOptionPane.ERROR_MESSAGE);
                return;
            }
        }
    }

    private void handleWithdrawConfirm() {
        if (currentAccount == null) return;
        String otpCode = null;
        while (true) {
            try {
                double newBal;
                BankSocketProtocol.SocketRequest req = new BankSocketProtocol.SocketRequest(BankSocketProtocol.CMD_WITHDRAW);
                req.setStationId(currentAtmId);
                req.setAccountNumber(currentAccount.getAccountNumber());
                req.setAmount(selectedWithdrawAmount);
                req.setSessionToken(currentSessionToken);
                req.setOtpCode(otpCode);
                try {
                    BankSocketProtocol.SocketResponse resp = socketClient.send(req);
                    updateConnectionBadge(true);
                    if (resp.isSuccess()) {
                        newBal = resp.getBalance();
                        if (resp.getAccount() != null) this.currentAccount = resp.getAccount();
                    } else if (BankSocketProtocol.ERR_OTP_REQUIRED.equals(resp.getErrorType())) {
                        otpCode = promptEmailOtpDialog(resp.getMessage());
                        if (otpCode == null) return;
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
                    updateConnectionBadge(false);
                    ATMNetworkManager.ensureSufficientCashVault(currentAtmId, selectedWithdrawAmount);
                    try {
                        newBal = atmService.withdrawWithSecurity(
                                currentAccount.getAccountNumber(), selectedWithdrawAmount, currentAtmId, currentSessionToken, otpCode);
                    } catch (ATMService.OtpRequiredException otpEx) {
                        otpCode = promptEmailOtpDialog(otpEx.getMessage());
                        if (otpCode == null) return;
                        continue;
                    }
                    ATMNetworkManager.recordTransaction(currentAtmId, -selectedWithdrawAmount, "Rút tiền " + df.format(selectedWithdrawAmount));
                }
                lblCashTray.setText("Đã nhả " + df.format(selectedWithdrawAmount));
                lblCashTray.setForeground(new Color(5, 150, 105));

                JOptionPane.showMessageDialog(this,
                        "Giao dịch rút tiền thành công!\nSố tiền rút: " + df.format(selectedWithdrawAmount)
                                + "\nSố dư mới: " + df.format(newBal) + "\nVui lòng nhận tiền tại khay tiền!",
                        "Giao dịch thành công", JOptionPane.INFORMATION_MESSAGE);

                loadUserDataToUI();
                showScreen(CARD_MENU);
                return;
            } catch (IllegalStateException | InvalidAmountException | InsufficientFundsException ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "Lỗi rút tiền", JOptionPane.ERROR_MESSAGE);
                return;
            }
        }
    }

    // =========================================================================
    // MÀN HÌNH 4: CHUYỂN KHOẢN 24/7 (UcScreenTransfer)
    // =========================================================================
    private JPanel buildTransferPanel() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);

        JPanel pnlCenter = new JPanel(new GridBagLayout());
        pnlCenter.setOpaque(false);
        pnlCenter.setBorder(new EmptyBorder(8, 32, 12, 32));

        JPanel pnlStack = new JPanel();
        pnlStack.setLayout(new BoxLayout(pnlStack, BoxLayout.Y_AXIS));
        pnlStack.setOpaque(false);

        JLabel lblTitle = new JLabel("Chuyển khoản liên tài khoản (24/7)", SwingConstants.CENTER);
        lblTitle.setFont(new Font("Segoe UI", Font.BOLD, 26));
        lblTitle.setForeground(COLOR_DARK_TEXT);
        lblTitle.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel lblSubtitle = new JLabel("Nhập số tài khoản thụ hưởng và số tiền cần chuyển", SwingConstants.CENTER);
        lblSubtitle.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        lblSubtitle.setForeground(COLOR_GRAY_TEXT);
        lblSubtitle.setAlignmentX(Component.CENTER_ALIGNMENT);

        pnlStack.add(lblTitle);
        pnlStack.add(Box.createVerticalStrut(4));
        pnlStack.add(lblSubtitle);
        pnlStack.add(Box.createVerticalStrut(16));

        RoundedPanel pnlCard = new RoundedPanel(18, COLOR_CARD_BG, COLOR_BORDER_PINK);
        pnlCard.setLayout(new BoxLayout(pnlCard, BoxLayout.Y_AXIS));
        pnlCard.setBorder(new EmptyBorder(22, 28, 22, 28));
        pnlCard.setAlignmentX(Component.CENTER_ALIGNMENT);

        // Field 1: STK Thụ hưởng + Nút Kiểm tra tên
        JLabel lblDest = new JLabel("Số tài khoản người nhận");
        lblDest.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblDest.setForeground(COLOR_DARK_TEXT);
        lblDest.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel pnlDestRow = new JPanel(new BorderLayout(10, 0));
        pnlDestRow.setOpaque(false);
        pnlDestRow.setPreferredSize(new Dimension(600, 42));
        pnlDestRow.setMaximumSize(new Dimension(600, 42));
        pnlDestRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        txtTransferDestAcc = new JTextField("1002");
        txtTransferDestAcc.setOpaque(false);
        txtTransferDestAcc.setForeground(COLOR_DARK_TEXT);
        txtTransferDestAcc.setFont(new Font("Consolas", Font.BOLD, 15));
        txtTransferDestAcc.setBorder(new RoundedBorder(10, COLOR_BORDER_PINK, 8, 12));

        JButton btnCheckName = createRoundedButton("Kiểm tra tên", COLOR_CYAN, COLOR_CYAN_LIGHT, Color.WHITE, null, 10);
        btnCheckName.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnCheckName.setPreferredSize(new Dimension(126, 42));
        btnCheckName.addActionListener(e -> checkReceiverName());

        pnlDestRow.add(txtTransferDestAcc, BorderLayout.CENTER);
        pnlDestRow.add(btnCheckName, BorderLayout.EAST);

        // Badge Tên người nhận
        RoundedPanel pnlRecv = new RoundedPanel(10, COLOR_TILE_BG, COLOR_BORDER_PINK);
        pnlRecv.setLayout(new BorderLayout());
        pnlRecv.setBorder(new EmptyBorder(10, 14, 10, 14));
        pnlRecv.setPreferredSize(new Dimension(600, 40));
        pnlRecv.setMaximumSize(new Dimension(600, 40));
        pnlRecv.setAlignmentX(Component.LEFT_ALIGNMENT);

        lblTransferReceiverBadge = new JLabel("Người nhận: Trần Thị Bình (EPU Bank)");
        lblTransferReceiverBadge.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblTransferReceiverBadge.setForeground(COLOR_CYAN_LIGHT);
        pnlRecv.add(lblTransferReceiverBadge, BorderLayout.CENTER);

        // Field 2: Số tiền chuyển
        JLabel lblAmt = new JLabel("Số tiền cần chuyển (VNĐ)");
        lblAmt.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblAmt.setForeground(COLOR_DARK_TEXT);
        lblAmt.setAlignmentX(Component.LEFT_ALIGNMENT);

        txtTransferAmount = new JTextField("500000");
        txtTransferAmount.setOpaque(false);
        txtTransferAmount.setForeground(COLOR_DARK_TEXT);
        txtTransferAmount.setFont(new Font("Consolas", Font.BOLD, 15));
        txtTransferAmount.setBorder(new RoundedBorder(10, COLOR_BORDER_PINK, 8, 12));
        txtTransferAmount.setPreferredSize(new Dimension(600, 40));
        txtTransferAmount.setMaximumSize(new Dimension(600, 40));
        txtTransferAmount.setAlignmentX(Component.LEFT_ALIGNMENT);

        // Field 3: Nội dung chuyển
        JLabel lblDesc = new JLabel("Nội dung chuyển khoản");
        lblDesc.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblDesc.setForeground(COLOR_DARK_TEXT);
        lblDesc.setAlignmentX(Component.LEFT_ALIGNMENT);

        txtTransferDesc = new JTextField("Nguyen Van An chuyen tien hoc phi");
        txtTransferDesc.setOpaque(false);
        txtTransferDesc.setForeground(COLOR_DARK_TEXT);
        txtTransferDesc.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        txtTransferDesc.setBorder(new RoundedBorder(10, COLOR_BORDER_PINK, 8, 12));
        txtTransferDesc.setPreferredSize(new Dimension(600, 40));
        txtTransferDesc.setMaximumSize(new Dimension(600, 40));
        txtTransferDesc.setAlignmentX(Component.LEFT_ALIGNMENT);

        pnlCard.add(lblDest);
        pnlCard.add(Box.createVerticalStrut(6));
        pnlCard.add(pnlDestRow);
        pnlCard.add(Box.createVerticalStrut(10));
        pnlCard.add(pnlRecv);
        pnlCard.add(Box.createVerticalStrut(12));
        pnlCard.add(lblAmt);
        pnlCard.add(Box.createVerticalStrut(6));
        pnlCard.add(txtTransferAmount);
        pnlCard.add(Box.createVerticalStrut(12));
        pnlCard.add(lblDesc);
        pnlCard.add(Box.createVerticalStrut(6));
        pnlCard.add(txtTransferDesc);
        pnlCard.add(Box.createVerticalStrut(18));

        // Bottom Actions
        JPanel pnlBtns = new JPanel(new GridLayout(1, 2, 16, 0));
        pnlBtns.setOpaque(false);
        pnlBtns.setPreferredSize(new Dimension(600, 46));
        pnlBtns.setMaximumSize(new Dimension(600, 46));
        pnlBtns.setAlignmentX(Component.LEFT_ALIGNMENT);

        JButton btnBack = createRoundedButton("Hủy bỏ", COLOR_TILE_BG, COLOR_BEZEL, COLOR_DARK_TEXT, COLOR_BORDER_PINK, 12);
        btnBack.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btnBack.addActionListener(e -> showScreen(CARD_MENU));

        JButton btnConfirm = createRoundedButton("Xác nhận chuyển tiền", COLOR_GREEN_BTN, COLOR_CYAN_LIGHT, Color.WHITE, null, 12);
        btnConfirm.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btnConfirm.addActionListener(e -> handleTransferConfirm());

        pnlBtns.add(btnBack);
        pnlBtns.add(btnConfirm);
        pnlCard.add(pnlBtns);

        pnlStack.add(pnlCard);
        pnlCenter.add(pnlStack);
        panel.add(pnlCenter, BorderLayout.CENTER);

        return panel;
    }

    private void checkReceiverName() {
        String toAcc = txtTransferDestAcc.getText().trim();
        Account target = fetchAccountViaSocketOrLocal(toAcc);
        if (target != null) {
            lblTransferReceiverBadge.setText("TÊN NGƯỜI NHẬN: " + target.getOwnerName().toUpperCase() + " (EPU BANK)");
            lblTransferReceiverBadge.setForeground(new Color(52, 211, 153));
        } else {
            lblTransferReceiverBadge.setText("KHÔNG TÌM THẤY TÀI KHOẢN THỤ HƯỞNG!");
            lblTransferReceiverBadge.setForeground(new Color(248, 113, 113));
        }
    }

    private void handleTransferConfirm() {
        if (currentAccount == null) return;
        String toAcc = txtTransferDestAcc.getText().trim();
        String amtStr = txtTransferAmount.getText().trim();
        String desc = txtTransferDesc.getText().trim();

        String otpCode = null;
        while (true) {
            try {
                double amt = Double.parseDouble(amtStr.replaceAll("[^0-9]", ""));
                double newBal;
                BankSocketProtocol.SocketRequest req = new BankSocketProtocol.SocketRequest(BankSocketProtocol.CMD_TRANSFER);
                req.setStationId(currentAtmId);
                req.setAccountNumber(currentAccount.getAccountNumber());
                req.setTargetAccount(toAcc);
                req.setAmount(amt);
                req.setNote(desc);
                req.setSessionToken(currentSessionToken);
                req.setOtpCode(otpCode);
                try {
                    BankSocketProtocol.SocketResponse resp = socketClient.send(req);
                    updateConnectionBadge(true);
                    if (resp.isSuccess()) {
                        newBal = resp.getBalance();
                        if (resp.getAccount() != null) this.currentAccount = resp.getAccount();
                    } else if (BankSocketProtocol.ERR_OTP_REQUIRED.equals(resp.getErrorType())) {
                        otpCode = promptEmailOtpDialog(resp.getMessage());
                        if (otpCode == null) return;
                        continue;
                    } else {
                        throw new Exception(resp.getMessage());
                    }
                } catch (IOException ioEx) {
                    updateConnectionBadge(false);
                    ATMNetworkManager.ensureStationOperational(currentAtmId);
                    try {
                        newBal = atmService.transferWithSecurity(
                                currentAccount.getAccountNumber(), toAcc, amt, desc, currentAtmId, currentSessionToken, otpCode);
                    } catch (ATMService.OtpRequiredException otpEx) {
                        otpCode = promptEmailOtpDialog(otpEx.getMessage());
                        if (otpCode == null) return;
                        continue;
                    }
                    ATMNetworkManager.recordTransaction(currentAtmId, 0, "Chuyển khoản " + df.format(amt) + " tới TK " + toAcc);
                }
                JOptionPane.showMessageDialog(this,
                        "Chuyển khoản thành công!\nNgười nhận: " + toAcc + "\nSố tiền: " + df.format(amt)
                                + "\nSố dư còn lại: " + df.format(newBal),
                        "Thành công", JOptionPane.INFORMATION_MESSAGE);
                loadUserDataToUI();
                showScreen(CARD_MENU);
                return;
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "Lỗi chuyển khoản", JOptionPane.ERROR_MESSAGE);
                return;
            }
        }
    }

    // =========================================================================
    // MÀN HÌNH 5: ĐỔI MÃ PIN (UcScreenChangePin)
    // =========================================================================
    private JPanel buildChangePinPanel() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);

        JPanel pnlCenter = new JPanel(new GridBagLayout());
        pnlCenter.setOpaque(false);
        pnlCenter.setBorder(new EmptyBorder(8, 36, 14, 36));

        JPanel pnlStack = new JPanel();
        pnlStack.setLayout(new BoxLayout(pnlStack, BoxLayout.Y_AXIS));
        pnlStack.setOpaque(false);

        JLabel lblTitle = new JLabel("Thay đổi mã PIN bảo mật", SwingConstants.CENTER);
        lblTitle.setFont(new Font("Segoe UI", Font.BOLD, 26));
        lblTitle.setForeground(COLOR_DARK_TEXT);
        lblTitle.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel lblSubtitle = new JLabel("Nhập mã PIN hiện tại và mã PIN mới gồm 6 chữ số", SwingConstants.CENTER);
        lblSubtitle.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        lblSubtitle.setForeground(COLOR_GRAY_TEXT);
        lblSubtitle.setAlignmentX(Component.CENTER_ALIGNMENT);

        pnlStack.add(lblTitle);
        pnlStack.add(Box.createVerticalStrut(4));
        pnlStack.add(lblSubtitle);
        pnlStack.add(Box.createVerticalStrut(18));

        RoundedPanel pnlCard = new RoundedPanel(18, COLOR_CARD_BG, COLOR_BORDER_PINK);
        pnlCard.setLayout(new BoxLayout(pnlCard, BoxLayout.Y_AXIS));
        pnlCard.setBorder(new EmptyBorder(26, 32, 26, 32));
        pnlCard.setAlignmentX(Component.CENTER_ALIGNMENT);

        txtChangePinOld = new JPasswordField();
        txtChangePinNew = new JPasswordField();
        txtChangePinConfirm = new JPasswordField();

        addPinField(pnlCard, "Mã PIN hiện tại", txtChangePinOld);
        pnlCard.add(Box.createVerticalStrut(16));
        addPinField(pnlCard, "Mã PIN mới (6 chữ số)", txtChangePinNew);
        pnlCard.add(Box.createVerticalStrut(16));
        addPinField(pnlCard, "Xác nhận lại mã PIN mới", txtChangePinConfirm);
        pnlCard.add(Box.createVerticalStrut(22));

        // Bottom Actions
        JPanel pnlBtns = new JPanel(new GridLayout(1, 2, 16, 0));
        pnlBtns.setOpaque(false);
        pnlBtns.setPreferredSize(new Dimension(540, 46));
        pnlBtns.setMaximumSize(new Dimension(540, 46));
        pnlBtns.setAlignmentX(Component.LEFT_ALIGNMENT);

        JButton btnBack = createRoundedButton("Hủy bỏ", COLOR_TILE_BG, COLOR_BEZEL, COLOR_DARK_TEXT, COLOR_BORDER_PINK, 12);
        btnBack.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btnBack.addActionListener(e -> showScreen(CARD_MENU));

        JButton btnConfirm = createRoundedButton("Cập nhật mã PIN", COLOR_GREEN_BTN, COLOR_CYAN_LIGHT, Color.WHITE, null, 12);
        btnConfirm.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btnConfirm.addActionListener(e -> handleChangePinConfirm());

        pnlBtns.add(btnBack);
        pnlBtns.add(btnConfirm);
        pnlCard.add(pnlBtns);

        pnlStack.add(pnlCard);
        pnlCenter.add(pnlStack);
        panel.add(pnlCenter, BorderLayout.CENTER);

        return panel;
    }

    private void addPinField(JPanel parent, String label, JPasswordField pwdField) {
        JLabel lbl = new JLabel(label);
        lbl.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lbl.setForeground(COLOR_DARK_TEXT);
        lbl.setAlignmentX(Component.LEFT_ALIGNMENT);

        RoundedPanel wrapper = new RoundedPanel(10, COLOR_CARD_BG, COLOR_BORDER_PINK);
        wrapper.setLayout(new BorderLayout());
        wrapper.setPreferredSize(new Dimension(540, 44));
        wrapper.setMaximumSize(new Dimension(540, 44));
        wrapper.setAlignmentX(Component.LEFT_ALIGNMENT);

        pwdField.setHorizontalAlignment(JPasswordField.CENTER);
        pwdField.setOpaque(false);
        pwdField.setForeground(COLOR_CYAN_LIGHT);
        pwdField.setFont(new Font("Consolas", Font.BOLD, 16));
        pwdField.setBorder(new EmptyBorder(8, 44, 8, 8));
        pwdField.setEchoChar('●');

        JButton btnEye = createEyeToggleButton(pwdField);

        wrapper.add(pwdField, BorderLayout.CENTER);
        wrapper.add(btnEye, BorderLayout.EAST);

        parent.add(lbl);
        parent.add(Box.createVerticalStrut(6));
        parent.add(wrapper);
    }

    /**
     * Tạo nút con mắt vẽ Vector Graphics2D (Không bao giờ bị lỗi ô vuông font trên Windows)
     */
    private JButton createEyeToggleButton(JPasswordField pwdField) {
        return createEyeToggleButton(pwdField, COLOR_GRAY_TEXT, COLOR_CYAN);
    }

    static JButton createEyeToggleButton(JPasswordField pwdField, Color inactiveColor, Color activeColor) {
        JButton btnEye = new JButton();
        btnEye.setOpaque(false);
        btnEye.setContentAreaFilled(false);
        btnEye.setBorder(new EmptyBorder(0, 10, 0, 12));
        btnEye.setFocusPainted(false);
        btnEye.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btnEye.setPreferredSize(new Dimension(44, 40));
        btnEye.setIcon(createEyeIcon(false, inactiveColor));
        btnEye.addActionListener(e -> {
            if (pwdField.getEchoChar() != '\0') {
                pwdField.setEchoChar('\0');
                btnEye.setIcon(createEyeIcon(true, activeColor));
            } else {
                pwdField.setEchoChar('●');
                btnEye.setIcon(createEyeIcon(false, inactiveColor));
            }
        });
        return btnEye;
    }

    private static Icon createEyeIcon(boolean showingPassword, Color color) {
        return new Icon() {
            @Override
            public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(color);
                g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

                int cx = x + getIconWidth() / 2;
                int cy = y + getIconHeight() / 2;

                // Vẽ viền mắt hình thoi cong
                java.awt.geom.Path2D eye = new java.awt.geom.Path2D.Double();
                eye.moveTo(cx - 10, cy);
                eye.quadTo(cx, cy - 8, cx + 10, cy);
                eye.quadTo(cx, cy + 8, cx - 10, cy);
                g2.draw(eye);

                // Vẽ con ngươi ở giữa
                g2.fillOval(cx - 3, cy - 3, 6, 6);

                // Nếu đang hiện mật khẩu -> Vẽ thêm nét gạch chéo biểu thị "Ẩn đi"
                if (showingPassword) {
                    g2.drawLine(cx - 8, cy + 7, cx + 8, cy - 7);
                }
                g2.dispose();
            }

            @Override
            public int getIconWidth() { return 24; }

            @Override
            public int getIconHeight() { return 20; }
        };
    }

    private void handleChangePinConfirm() {
        if (currentAccount == null) return;
        String oldPin = new String(txtChangePinOld.getPassword()).trim();
        String newPin = new String(txtChangePinNew.getPassword()).trim();
        String confirmPin = new String(txtChangePinConfirm.getPassword()).trim();

        if (!newPin.equals(confirmPin)) {
            JOptionPane.showMessageDialog(this, "Xác nhận mã PIN mới không trùng khớp!", "Lỗi", JOptionPane.ERROR_MESSAGE);
            return;
        }

        String otpCode = null;
        while (true) {
            try {
                BankSocketProtocol.SocketRequest req = new BankSocketProtocol.SocketRequest(BankSocketProtocol.CMD_CHANGE_PIN);
                req.setStationId(currentAtmId);
                req.setAccountNumber(currentAccount.getAccountNumber());
                req.setPin(oldPin);
                req.setNewPin(newPin);
                req.setSessionToken(currentSessionToken);
                req.setOtpCode(otpCode);
                try {
                    BankSocketProtocol.SocketResponse resp = socketClient.send(req);
                    updateConnectionBadge(true);
                    if (resp.isSuccess()) {
                        if (resp.getAccount() != null) this.currentAccount = resp.getAccount();
                    } else if (BankSocketProtocol.ERR_OTP_REQUIRED.equals(resp.getErrorType())) {
                        otpCode = promptEmailOtpDialog(resp.getMessage());
                        if (otpCode == null) return;
                        continue;
                    } else {
                        throw new Exception(resp.getMessage());
                    }
                } catch (IOException ioEx) {
                    updateConnectionBadge(false);
                    ATMNetworkManager.ensureStationOperational(currentAtmId);
                    try {
                        atmService.changePinWithSecurity(
                                currentAccount.getAccountNumber(), oldPin, newPin,
                                currentAtmId, currentSessionToken, otpCode);
                    } catch (ATMService.OtpRequiredException otpEx) {
                        otpCode = promptEmailOtpDialog(otpEx.getMessage());
                        if (otpCode == null) return;
                        continue;
                    }
                    ATMNetworkManager.recordTransaction(currentAtmId, 0, "Đổi mã PIN");
                }
                JOptionPane.showMessageDialog(this,
                        "Đổi mã PIN thành công! Mã PIN mới đã được mã hóa an toàn SHA-256.",
                        "Thành công", JOptionPane.INFORMATION_MESSAGE);
                txtChangePinOld.setText("");
                txtChangePinNew.setText("");
                txtChangePinConfirm.setText("");
                showScreen(CARD_MENU);
                return;
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "Lỗi đổi PIN", JOptionPane.ERROR_MESSAGE);
                return;
            }
        }
    }

    // =========================================================================
    // MÀN HÌNH 6: LỊCH SỬ GIAO DỊCH (UcScreenHistory)
    // =========================================================================
    private JPanel buildHistoryPanel() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);

        JLabel lblTitle = new JLabel("Tất cả lịch sử giao dịch", SwingConstants.CENTER);
        lblTitle.setFont(new Font("Segoe UI", Font.BOLD, 26));
        lblTitle.setForeground(COLOR_DARK_TEXT);
        lblTitle.setAlignmentX(Component.CENTER_ALIGNMENT);

        lblHistoryAcc = new JLabel("Chủ tài khoản: NGUYỄN VĂN AN (STK: 1001)", SwingConstants.CENTER);
        lblHistoryAcc.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        lblHistoryAcc.setForeground(COLOR_GRAY_TEXT);
        lblHistoryAcc.setAlignmentX(Component.CENTER_ALIGNMENT);

        // Thanh chọn giao dịch muốn in
        JPanel pnlSelectBar = new JPanel(new BorderLayout());
        pnlSelectBar.setOpaque(false);
        pnlSelectBar.setPreferredSize(new Dimension(1000, 34));
        pnlSelectBar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        pnlSelectBar.setAlignmentX(Component.CENTER_ALIGNMENT);

        lblHistorySelectCount = new JLabel("Đã chọn 0 / 0 giao dịch để in");
        lblHistorySelectCount.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lblHistorySelectCount.setForeground(COLOR_CYAN_LIGHT);

        JPanel pnlSelectBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        pnlSelectBtns.setOpaque(false);

        JButton btnSelectAll = createRoundedButton("Chọn tất cả", COLOR_CARD_BG, COLOR_TILE_BG, COLOR_DARK_TEXT, COLOR_BORDER_PINK, 8);
        btnSelectAll.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnSelectAll.setBorder(new EmptyBorder(6, 14, 6, 14));
        btnSelectAll.addActionListener(e -> setAllHistoryChecked(true));

        JButton btnUnselectAll = createRoundedButton("Bỏ chọn tất cả", COLOR_CARD_BG, COLOR_TILE_BG, COLOR_GRAY_TEXT, COLOR_BORDER_PINK, 8);
        btnUnselectAll.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btnUnselectAll.setBorder(new EmptyBorder(6, 14, 6, 14));
        btnUnselectAll.addActionListener(e -> setAllHistoryChecked(false));

        pnlSelectBtns.add(btnSelectAll);
        pnlSelectBtns.add(btnUnselectAll);
        pnlSelectBar.add(lblHistorySelectCount, BorderLayout.WEST);
        pnlSelectBar.add(pnlSelectBtns, BorderLayout.EAST);

        // JTable hiển thị toàn bộ giao dịch với cột checkbox chọn dòng cần in
        String[] columns = {"In", "Mã GD", "Thời gian", "Loại giao dịch", "Số tiền", "Số dư sau GD", "Trạng thái"};
        historyTableModel = new DefaultTableModel(columns, 0) {
            @Override
            public Class<?> getColumnClass(int columnIndex) {
                return columnIndex == 0 ? Boolean.class : String.class;
            }

            @Override
            public boolean isCellEditable(int row, int column) {
                return column == 0;
            }
        };
        historyTableModel.addTableModelListener(e -> updateHistorySelectionLabel());

        tblHistory = new JTable(historyTableModel);
        tblHistory.setRowHeight(38);
        tblHistory.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        tblHistory.setBackground(COLOR_CARD_BG);
        tblHistory.setForeground(COLOR_DARK_TEXT);
        tblHistory.setSelectionBackground(COLOR_TILE_BG);
        tblHistory.setSelectionForeground(COLOR_DARK_TEXT);
        tblHistory.setGridColor(COLOR_TILE_BG);
        tblHistory.setShowGrid(true);

        tblHistory.getTableHeader().setBackground(COLOR_TILE_BG);
        tblHistory.getTableHeader().setForeground(COLOR_CYAN_LIGHT);
        tblHistory.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 13));
        tblHistory.getTableHeader().setPreferredSize(new Dimension(100, 40));
        ((DefaultTableCellRenderer) tblHistory.getTableHeader().getDefaultRenderer()).setHorizontalAlignment(SwingConstants.CENTER);

        DefaultTableCellRenderer histCenterRender = new DefaultTableCellRenderer();
        histCenterRender.setHorizontalAlignment(SwingConstants.CENTER);
        tblHistory.getColumnModel().getColumn(1).setCellRenderer(histCenterRender);
        tblHistory.getColumnModel().getColumn(2).setCellRenderer(histCenterRender);
        tblHistory.getColumnModel().getColumn(3).setCellRenderer(histCenterRender);
        tblHistory.getColumnModel().getColumn(6).setCellRenderer(histCenterRender);

        // Format Cột số tiền (phân màu +/-)
        tblHistory.getColumnModel().getColumn(4).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                JLabel l = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                l.setFont(new Font("Consolas", Font.BOLD, 13));
                l.setHorizontalAlignment(SwingConstants.RIGHT);
                String str = String.valueOf(value);
                if (str.startsWith("+")) {
                    l.setForeground(new Color(5, 150, 105));
                } else if (str.startsWith("-")) {
                    l.setForeground(COLOR_RED_BTN);
                } else {
                    l.setForeground(COLOR_DARK_TEXT);
                }
                return l;
            }
        });

        DefaultTableCellRenderer balAfterRender = new DefaultTableCellRenderer();
        balAfterRender.setHorizontalAlignment(SwingConstants.RIGHT);
        tblHistory.getColumnModel().getColumn(5).setCellRenderer(balAfterRender);

        tblHistory.getColumnModel().getColumn(0).setPreferredWidth(48);
        tblHistory.getColumnModel().getColumn(0).setMaxWidth(56);
        tblHistory.getColumnModel().getColumn(1).setPreferredWidth(110);
        tblHistory.getColumnModel().getColumn(2).setPreferredWidth(160);
        tblHistory.getColumnModel().getColumn(3).setPreferredWidth(340);
        tblHistory.getColumnModel().getColumn(4).setPreferredWidth(130);
        tblHistory.getColumnModel().getColumn(5).setPreferredWidth(135);
        tblHistory.getColumnModel().getColumn(6).setPreferredWidth(100);

        JScrollPane scroll = new JScrollPane(tblHistory);
        scroll.getViewport().setBackground(COLOR_CARD_BG);
        scroll.setBorder(new RoundedBorder(12, COLOR_BORDER_PINK, 4, 4));
        scroll.setPreferredSize(new Dimension(1020, 440));
        scroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        scroll.setAlignmentX(Component.CENTER_ALIGNMENT);

        // Bottom Actions
        JPanel pnlBottom = new JPanel(new GridLayout(1, 2, 18, 0));
        pnlBottom.setOpaque(false);
        pnlBottom.setPreferredSize(new Dimension(1020, 48));
        pnlBottom.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        pnlBottom.setAlignmentX(Component.CENTER_ALIGNMENT);

        JButton btnBack = createRoundedButton("Quay lại", COLOR_CARD_BG, COLOR_TILE_BG, COLOR_DARK_TEXT, COLOR_BORDER_PINK, 12);
        btnBack.setFont(new Font("Segoe UI", Font.BOLD, 14));
        btnBack.addActionListener(e -> showScreen(CARD_MENU));

        JButton btnReceipt = createRoundedButton("In biên lai / Sao kê", COLOR_GREEN_BTN, COLOR_CYAN_LIGHT, Color.WHITE, null, 12);
        btnReceipt.setFont(new Font("Segoe UI", Font.BOLD, 14));
        btnReceipt.addActionListener(e -> {
            if (currentAccount != null) {
                List<Transaction> selectedList = getSelectedHistoryTransactions();
                if (!displayedHistoryTransactions.isEmpty() && selectedList.isEmpty()) {
                    JOptionPane.showMessageDialog(this,
                            "Vui lòng tích chọn ít nhất 1 giao dịch muốn in ở cột [In]!",
                            "Chưa chọn giao dịch", JOptionPane.WARNING_MESSAGE);
                    return;
                }
                ReceiptDialog dlg = new ReceiptDialog(
                        this,
                        currentAccount,
                        selectedList,
                        (String) cboAtmTerminal.getSelectedItem(),
                        currentTheme
                );
                dlg.setVisible(true);
            }
        });

        pnlBottom.add(btnBack);
        pnlBottom.add(btnReceipt);

        JPanel pnlHeaderBlock = new JPanel();
        pnlHeaderBlock.setLayout(new BoxLayout(pnlHeaderBlock, BoxLayout.Y_AXIS));
        pnlHeaderBlock.setOpaque(false);
        pnlHeaderBlock.add(lblTitle);
        pnlHeaderBlock.add(Box.createVerticalStrut(4));
        pnlHeaderBlock.add(lblHistoryAcc);
        pnlHeaderBlock.add(Box.createVerticalStrut(12));
        pnlHeaderBlock.add(pnlSelectBar);

        JPanel pnlCenter = new JPanel(new BorderLayout(0, 12));
        pnlCenter.setOpaque(false);
        pnlCenter.setBorder(new EmptyBorder(16, 42, 20, 42));
        pnlCenter.add(pnlHeaderBlock, BorderLayout.NORTH);
        pnlCenter.add(scroll, BorderLayout.CENTER);
        pnlCenter.add(pnlBottom, BorderLayout.SOUTH);

        panel.add(pnlCenter, BorderLayout.CENTER);

        return panel;
    }

    private void setAllHistoryChecked(boolean checked) {
        if (historyTableModel == null) return;
        for (int i = 0; i < historyTableModel.getRowCount(); i++) {
            historyTableModel.setValueAt(checked, i, 0);
        }
        updateHistorySelectionLabel();
    }

    private void updateHistorySelectionLabel() {
        if (lblHistorySelectCount == null || historyTableModel == null) return;
        int total = historyTableModel.getRowCount();
        int checked = 0;
        for (int i = 0; i < total; i++) {
            if (Boolean.TRUE.equals(historyTableModel.getValueAt(i, 0))) {
                checked++;
            }
        }
        lblHistorySelectCount.setText("Đã chọn " + checked + " / " + total + " giao dịch để in");
    }

    private List<Transaction> getSelectedHistoryTransactions() {
        List<Transaction> selected = new ArrayList<>();
        if (historyTableModel == null) return selected;
        int count = Math.min(historyTableModel.getRowCount(), displayedHistoryTransactions.size());
        for (int i = 0; i < count; i++) {
            if (Boolean.TRUE.equals(historyTableModel.getValueAt(i, 0))) {
                selected.add(displayedHistoryTransactions.get(i));
            }
        }
        return selected;
    }

    private void loadHistoryTable() {
        if (currentAccount == null) return;
        refreshCurrentAccount();
        lblHistoryAcc.setText("Chủ tài khoản: " + currentAccount.getOwnerName().toUpperCase()
                + " (STK: " + currentAccount.getAccountNumber() + ")");
        historyTableModel.setRowCount(0);
        displayedHistoryTransactions = currentAccount.getAllTransactionsReversed();
        if (displayedHistoryTransactions != null) {
            for (Transaction tx : displayedHistoryTransactions) {
                historyTableModel.addRow(new Object[]{
                        Boolean.TRUE,
                        tx.getTransactionId(),
                        tx.getTimestamp(),
                        tx.getType(),
                        tx.getFormattedAmount(),
                        tx.getFormattedBalanceAfter(),
                        tx.getStatus()
                });
            }
        } else {
            displayedHistoryTransactions = new ArrayList<>();
        }
        updateHistorySelectionLabel();
    }

    /**
     * Chuyển đổi màn hình (CardLayout)
     * Quy tắc giống 100% Form1 .NET:
     * - Khi ở Login: pnlHardwareKeypad hiện bên phải
     * - Khi ở Menu hoặc các màn hình nghiệp vụ: pnlHardwareKeypad ẩn đi, Screen Container bung rộng toàn màn hình!
     */
    public void showScreen(String cardName) {
        this.currentCardName = cardName;
        cardLayout.show(pnlScreenContainer, cardName);
        boolean isLogin = CARD_LOGIN.equals(cardName);
        pnlHardwareKeypad.setVisible(isLogin);
        if (CARD_MENU.equals(cardName) || CARD_WITHDRAW.equals(cardName)) {
            loadUserDataToUI();
        } else if (CARD_HISTORY.equals(cardName)) {
            loadHistoryTable();
        }
        revalidate();
        repaint();
    }

    private void loadThemePalette(ThemeMode mode) {
        this.currentTheme = mode != null ? mode : ThemeMode.NEUTRAL_GRAY;
        ThemePalette p = resolveThemePalette(this.currentTheme);
        COLOR_BEZEL = p.bezel;
        COLOR_SCREEN_BG = p.screenBg;
        COLOR_CYAN = p.accent;
        COLOR_CYAN_LIGHT = p.accentDark;
        COLOR_GRAY_TEXT = p.grayText;
        COLOR_GREEN_BTN = p.primaryBtn;
        COLOR_RED_BTN = p.redBtn;
        COLOR_TILE_BG = p.tileBg;
        COLOR_SELECTED_CYAN = p.selectedBg;
        COLOR_DARK_TEXT = p.darkText;
        COLOR_BORDER_PINK = p.border;
    }

    private JPanel buildThemeSwitcherPill() {
        RoundedPanel pill = new RoundedPanel(10, Color.WHITE, COLOR_BORDER_PINK);
        pill.setLayout(new GridLayout(1, 3, 2, 0));
        pill.setBorder(new EmptyBorder(2, 2, 2, 2));
        pill.setPreferredSize(new Dimension(138, 26));

        pill.add(createThemeOptionButton("Xám", ThemeMode.NEUTRAL_GRAY, new Color(51, 65, 85)));
        pill.add(createThemeOptionButton("Xanh", ThemeMode.SKY_BLUE, new Color(37, 99, 235)));
        pill.add(createThemeOptionButton("Hồng", ThemeMode.PASTEL_PINK, new Color(219, 39, 119)));
        return pill;
    }

    private JButton createThemeOptionButton(String label, ThemeMode mode, Color activeColor) {
        boolean isActive = (currentTheme == mode);
        JButton btn = createRoundedButton(
                label,
                isActive ? activeColor : Color.WHITE,
                isActive ? activeColor : COLOR_TILE_BG,
                isActive ? Color.WHITE : COLOR_GRAY_TEXT,
                null,
                7
        );
        btn.setFont(new Font("Segoe UI", Font.BOLD, 10));
        btn.setBorder(new EmptyBorder(2, 4, 2, 4));
        btn.setToolTipText("Chuyển sang giao diện màu " + label);
        btn.addActionListener(e -> {
            if (currentTheme != mode) {
                switchTheme(mode);
            }
        });
        return btn;
    }

    public void switchTheme(ThemeMode mode) {
        String savedCard = currentCardName;
        String savedLoginCard = txtLoginCardNumber != null ? txtLoginCardNumber.getText() : "9704000000001001";
        String savedLoginPin = txtLoginPin != null ? new String(txtLoginPin.getPassword()) : "123456";
        String savedLoginWarn = lblLoginWarning != null ? lblLoginWarning.getText() : "Nhập sai mã PIN 3 lần liên tiếp thẻ sẽ tự động khóa";
        String savedTransferDest = txtTransferDestAcc != null ? txtTransferDestAcc.getText() : "";
        String savedTransferAmt = txtTransferAmount != null ? txtTransferAmount.getText() : "";
        String savedTransferDesc = txtTransferDesc != null ? txtTransferDesc.getText() : "";
        String savedCashTray = lblCashTray != null ? lblCashTray.getText() : "Khay nhận tiền mặt";
        int savedAtmIdx = cboAtmTerminal != null ? cboAtmTerminal.getSelectedIndex() : 0;
        double savedWithdrawAmt = selectedWithdrawAmount;

        isRebuildingUI = true;
        try {
            loadThemePalette(mode);
            getContentPane().removeAll();
            getContentPane().setBackground(COLOR_BEZEL);
            initUI();

            if (cboAtmTerminal != null && savedAtmIdx >= 0 && savedAtmIdx < cboAtmTerminal.getItemCount()) {
                cboAtmTerminal.setSelectedIndex(savedAtmIdx);
            }
            if (txtLoginCardNumber != null) txtLoginCardNumber.setText(savedLoginCard);
            if (txtLoginPin != null) txtLoginPin.setText(savedLoginPin);
            if (lblLoginWarning != null) lblLoginWarning.setText(savedLoginWarn);
            if (txtTransferDestAcc != null) txtTransferDestAcc.setText(savedTransferDest);
            if (txtTransferAmount != null) txtTransferAmount.setText(savedTransferAmt);
            if (txtTransferDesc != null) txtTransferDesc.setText(savedTransferDesc);
            if (lblCashTray != null) lblCashTray.setText(savedCashTray);

            this.selectedWithdrawAmount = savedWithdrawAmt;
            if (savedWithdrawAmt == 100000 && btnSel100k != null) selectWithdrawBtn(btnSel100k, 100000);
            else if (savedWithdrawAmt == 200000 && btnSel200k != null) selectWithdrawBtn(btnSel200k, 200000);
            else if (savedWithdrawAmt == 500000 && btnSel500k != null) selectWithdrawBtn(btnSel500k, 500000);
            else if (savedWithdrawAmt == 1000000 && btnSel1m != null) selectWithdrawBtn(btnSel1m, 1000000);
            else if (savedWithdrawAmt == 2000000 && btnSel2m != null) selectWithdrawBtn(btnSel2m, 2000000);

            updateConnectionBadge(lastTcpConnected);
            updateResponsiveLayout();
            showScreen(savedCard);
        } finally {
            isRebuildingUI = false;
        }
    }

    private JButton createRoundedButton(String text, Color bg, Color hoverBg, Color fg, Color borderColor, int radius) {
        return createRoundedButton(text, bg, hoverBg, fg, borderColor, COLOR_SELECTED_CYAN, radius);
    }

    static JButton createRoundedButton(String text, Color bg, Color hoverBg, Color fg, Color borderColor, Color selectedGuardColor, int radius) {
        JButton btn = new JButton(text) {
            private boolean hovering = false;
            {
                addMouseListener(new java.awt.event.MouseAdapter() {
                    @Override
                    public void mouseEntered(java.awt.event.MouseEvent e) {
                        hovering = true;
                        repaint();
                    }
                    @Override
                    public void mouseExited(java.awt.event.MouseEvent e) {
                        hovering = false;
                        repaint();
                    }
                });
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color base = getBackground();
                Color fill = (hovering && !base.equals(selectedGuardColor) && hoverBg != null) ? hoverBg : base;
                g2.setColor(fill);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), radius, radius);
                if (borderColor != null && !base.equals(selectedGuardColor)) {
                    g2.setColor(borderColor);
                    g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
                }
                g2.dispose();
                super.paintComponent(g);
            }
        };
        btn.setContentAreaFilled(false);
        btn.setOpaque(false);
        btn.setFocusPainted(false);
        btn.setBorderPainted(false);
        btn.setBackground(bg);
        btn.setForeground(fg);
        btn.setCursor(new Cursor(Cursor.HAND_CURSOR));
        return btn;
    }

    static class RoundedPanel extends JPanel {
        private final int radius;
        private final Color fillColor;
        private final Color borderColor;

        RoundedPanel(int radius, Color fillColor, Color borderColor) {
            this.radius = radius;
            this.fillColor = fillColor;
            this.borderColor = borderColor;
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (fillColor != null) {
                g2.setColor(fillColor);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), radius, radius);
            }
            if (borderColor != null) {
                g2.setColor(borderColor);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    private static class RoundedLabel extends JLabel {
        private final int radius;
        private final Color fillColor;

        RoundedLabel(String text, Color fillColor, Color fgColor, int radius) {
            super(text);
            this.fillColor = fillColor;
            this.radius = radius;
            setForeground(fgColor);
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(fillColor != null ? fillColor : getBackground());
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), radius, radius);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    static class RoundedBorder implements javax.swing.border.Border {
        private final int radius;
        private final Color color;
        private final int padV;
        private final int padH;

        RoundedBorder(int radius, Color color, int padV, int padH) {
            this.radius = radius;
            this.color = color;
            this.padV = padV;
            this.padH = padH;
        }

        @Override
        public Insets getBorderInsets(Component c) {
            return new Insets(padV, padH, padV, padH);
        }

        @Override
        public boolean isBorderOpaque() {
            return false;
        }

        @Override
        public void paintBorder(Component c, Graphics g, int x, int y, int width, int height) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(color);
            g2.drawRoundRect(x, y, width - 1, height - 1, radius, radius);
            g2.dispose();
        }
    }

    private static String toHex(Color c) {
        return String.format("#%02X%02X%02X", c.getRed(), c.getGreen(), c.getBlue());
    }
}
