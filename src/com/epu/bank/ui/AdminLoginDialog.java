package com.epu.bank.ui;

import com.epu.bank.exceptions.AccountLockedException;
import com.epu.bank.exceptions.InvalidCredentialsException;
import com.epu.bank.services.ATMNetworkManager;
import com.epu.bank.services.ATMService;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.KeyEvent;

/**
 * Hộp thoại Đăng nhập Quản trị viên trước khi mở Trung tâm Giám sát NOC.
 * Thiết kế đồng bộ cùng phong cách bo góc mềm với màn hình Đăng nhập Chủ thẻ.
 */
public class AdminLoginDialog extends JDialog {
    private final ATMService atmService;
    private final ATMMainFrame.ThemePalette palette;
    private JTextField txtAdminId;
    private JPasswordField txtPassword;
    private JLabel lblWarning;
    private boolean authenticated = false;
    private String adminId = "";
    private String adminDisplayName = "";

    public AdminLoginDialog(Frame owner) {
        this(owner, new ATMService());
    }

    public AdminLoginDialog(Frame owner, ATMService atmService) {
        this(owner, atmService, resolveOwnerTheme(owner));
    }

    public AdminLoginDialog(Frame owner, ATMService atmService, ATMMainFrame.ThemeMode themeMode) {
        super(owner, "EPU BANK - ĐĂNG NHẬP QUẢN TRỊ VIÊN NOC", true);
        this.atmService = atmService != null ? atmService : new ATMService();
        this.palette = ATMMainFrame.resolveThemePalette(themeMode);

        setSize(660, 560);
        setMinimumSize(new Dimension(630, 540));
        setResizable(true);
        setLocationRelativeTo(owner);
        setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);

        getContentPane().setBackground(palette.bezel);
        getContentPane().setLayout(new BorderLayout());

        initUI();

        getRootPane().registerKeyboardAction(
                e -> {
                    authenticated = false;
                    dispose();
                },
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );
    }

    private static ATMMainFrame.ThemeMode resolveOwnerTheme(Frame owner) {
        if (owner instanceof ATMMainFrame) {
            return ((ATMMainFrame) owner).getCurrentTheme();
        }
        if (ATMMainFrame.getInstance() != null) {
            return ATMMainFrame.getInstance().getCurrentTheme();
        }
        return ATMMainFrame.ThemeMode.NEUTRAL_GRAY;
    }

    private void initUI() {
        JPanel pnlOuter = new JPanel(new BorderLayout());
        pnlOuter.setBackground(palette.bezel);
        pnlOuter.setBorder(new EmptyBorder(16, 18, 16, 18));

        ATMMainFrame.RoundedPanel pnlScreen = new ATMMainFrame.RoundedPanel(18, palette.screenBg, palette.border);
        pnlScreen.setLayout(new BorderLayout());

        JPanel pnlWrapper = new JPanel(new GridBagLayout());
        pnlWrapper.setOpaque(false);
        pnlWrapper.setBorder(new EmptyBorder(14, 18, 8, 18));

        ATMMainFrame.RoundedPanel pnlCard = new ATMMainFrame.RoundedPanel(18, palette.cardBg, palette.border);
        pnlCard.setLayout(new BoxLayout(pnlCard, BoxLayout.Y_AXIS));
        pnlCard.setBorder(new EmptyBorder(26, 36, 26, 36));

        JLabel lblTitle = new JLabel("Ngân hàng Điện lực — Quản trị NOC", SwingConstants.CENTER);
        lblTitle.setFont(new Font("Segoe UI", Font.BOLD, 24));
        lblTitle.setForeground(palette.accentDark);
        lblTitle.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel lblSubtitle = new JLabel(
                "Đăng nhập tài khoản quản trị viên để truy cập Trung tâm Giám sát",
                SwingConstants.CENTER
        );
        lblSubtitle.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        lblSubtitle.setForeground(palette.grayText);
        lblSubtitle.setAlignmentX(Component.CENTER_ALIGNMENT);

        pnlCard.add(lblTitle);
        pnlCard.add(Box.createVerticalStrut(6));
        pnlCard.add(lblSubtitle);
        pnlCard.add(Box.createVerticalStrut(20));

        // Form fields (cùng bố cục & kích thước chuẩn như màn Đăng nhập Chủ thẻ)
        JPanel pnlForm = new JPanel();
        pnlForm.setLayout(new BoxLayout(pnlForm, BoxLayout.Y_AXIS));
        pnlForm.setOpaque(false);
        pnlForm.setPreferredSize(new Dimension(460, 250));
        pnlForm.setMaximumSize(new Dimension(460, 250));
        pnlForm.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel lblUser = new JLabel("Mã nhân viên hoặc Tên đăng nhập");
        lblUser.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblUser.setForeground(palette.darkText);
        lblUser.setAlignmentX(Component.LEFT_ALIGNMENT);

        txtAdminId = new JTextField();
        txtAdminId.setHorizontalAlignment(JTextField.CENTER);
        txtAdminId.setOpaque(false);
        txtAdminId.setForeground(palette.darkText);
        txtAdminId.setFont(new Font("Consolas", Font.BOLD, 15));
        txtAdminId.setBorder(new ATMMainFrame.RoundedBorder(10, palette.border, 10, 14));
        txtAdminId.setPreferredSize(new Dimension(460, 44));
        txtAdminId.setMaximumSize(new Dimension(460, 44));
        txtAdminId.setAlignmentX(Component.LEFT_ALIGNMENT);
        txtAdminId.setToolTipText("Ví dụ: NV01, NV02 hoặc admin");
        txtAdminId.addActionListener(e -> txtPassword.requestFocusInWindow());

        JLabel lblPass = new JLabel("Mật khẩu quản trị");
        lblPass.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lblPass.setForeground(palette.darkText);
        lblPass.setAlignmentX(Component.LEFT_ALIGNMENT);

        ATMMainFrame.RoundedPanel pnlPassWrap = new ATMMainFrame.RoundedPanel(10, palette.cardBg, palette.border);
        pnlPassWrap.setLayout(new BorderLayout());
        pnlPassWrap.setPreferredSize(new Dimension(460, 44));
        pnlPassWrap.setMaximumSize(new Dimension(460, 44));
        pnlPassWrap.setAlignmentX(Component.LEFT_ALIGNMENT);

        txtPassword = new JPasswordField();
        txtPassword.setHorizontalAlignment(JPasswordField.CENTER);
        txtPassword.setOpaque(false);
        txtPassword.setForeground(palette.accentDark);
        txtPassword.setFont(new Font("Consolas", Font.BOLD, 17));
        txtPassword.setBorder(new EmptyBorder(8, 44, 8, 8));
        txtPassword.setEchoChar('●');
        txtPassword.addActionListener(e -> handleLogin());

        JButton btnEye = ATMMainFrame.createEyeToggleButton(txtPassword, palette.grayText, palette.accent);
        pnlPassWrap.add(txtPassword, BorderLayout.CENTER);
        pnlPassWrap.add(btnEye, BorderLayout.EAST);

        lblWarning = new JLabel(
                "Nhập sai mật khẩu 3 lần liên tiếp tài khoản sẽ tự động khóa",
                SwingConstants.CENTER
        );
        lblWarning.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblWarning.setForeground(palette.grayText);
        lblWarning.setPreferredSize(new Dimension(460, 24));
        lblWarning.setMaximumSize(new Dimension(460, 24));
        lblWarning.setAlignmentX(Component.LEFT_ALIGNMENT);

        pnlForm.add(lblUser);
        pnlForm.add(Box.createVerticalStrut(6));
        pnlForm.add(txtAdminId);
        pnlForm.add(Box.createVerticalStrut(16));
        pnlForm.add(lblPass);
        pnlForm.add(Box.createVerticalStrut(6));
        pnlForm.add(pnlPassWrap);
        pnlForm.add(Box.createVerticalStrut(12));
        pnlForm.add(lblWarning);
        pnlForm.add(Box.createVerticalStrut(16));

        JPanel pnlBtns = new JPanel(new GridLayout(1, 2, 14, 0));
        pnlBtns.setOpaque(false);
        pnlBtns.setPreferredSize(new Dimension(460, 46));
        pnlBtns.setMaximumSize(new Dimension(460, 46));
        pnlBtns.setAlignmentX(Component.LEFT_ALIGNMENT);

        JButton btnLogin = ATMMainFrame.createRoundedButton(
                "Đăng nhập NOC",
                palette.primaryBtn,
                palette.accentDark,
                Color.WHITE,
                null,
                palette.selectedBg,
                12
        );
        btnLogin.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btnLogin.addActionListener(e -> handleLogin());

        JButton btnCancel = ATMMainFrame.createRoundedButton(
                "Hủy bỏ",
                palette.tileBg,
                palette.bezel,
                palette.darkText,
                palette.border,
                palette.selectedBg,
                12
        );
        btnCancel.setFont(new Font("Segoe UI", Font.BOLD, 13));
        btnCancel.addActionListener(e -> {
            authenticated = false;
            dispose();
        });

        pnlBtns.add(btnLogin);
        pnlBtns.add(btnCancel);
        pnlForm.add(pnlBtns);

        pnlCard.add(pnlForm);
        pnlWrapper.add(pnlCard);
        pnlScreen.add(pnlWrapper, BorderLayout.CENTER);

        // Footer đồng bộ cùng màn Đăng nhập Chủ thẻ
        JPanel pnlFooter = new JPanel(new BorderLayout());
        pnlFooter.setOpaque(false);
        pnlFooter.setBorder(new EmptyBorder(4, 18, 10, 18));

        JLabel lblLeftFoot = new JLabel("Hệ thống Giám sát NOC");
        lblLeftFoot.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblLeftFoot.setForeground(palette.grayText);

        JLabel lblRightFoot = new JLabel("EPU Bank Kiosk v2.5");
        lblRightFoot.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblRightFoot.setForeground(palette.grayText);

        pnlFooter.add(lblLeftFoot, BorderLayout.WEST);
        pnlFooter.add(lblRightFoot, BorderLayout.EAST);
        pnlScreen.add(pnlFooter, BorderLayout.SOUTH);

        pnlOuter.add(pnlScreen, BorderLayout.CENTER);
        getContentPane().add(pnlOuter, BorderLayout.CENTER);

        SwingUtilities.invokeLater(() -> txtAdminId.requestFocusInWindow());
    }

    private void handleLogin() {
        String id = txtAdminId.getText().trim();
        String password = new String(txtPassword.getPassword());

        try {
            String displayName = atmService.loginAdmin(id, password);
            this.authenticated = true;
            this.adminId = id;
            this.adminDisplayName = displayName;
            ATMNetworkManager.logCustomEvent(
                    "[ADMIN] Đăng nhập NOC thành công: " + displayName + " (Mã: " + this.adminId + ").");
            dispose();
        } catch (AccountLockedException ex) {
            lblWarning.setText(ex.getMessage());
            lblWarning.setForeground(palette.redBtn);
            ATMNetworkManager.logCustomEvent("[CẢNH BÁO BẢO MẬT] " + ex.getMessage());
            JOptionPane.showMessageDialog(this, ex.getMessage(),
                    "Tài khoản quản trị bị khóa", JOptionPane.ERROR_MESSAGE);
            txtPassword.setText("");
        } catch (InvalidCredentialsException ex) {
            lblWarning.setText(ex.getMessage());
            lblWarning.setForeground(palette.redBtn);
            ATMNetworkManager.logCustomEvent(
                    "[CẢNH BÁO ĐĂNG NHẬP NOC] Tài khoản '" + id + "': " + ex.getMessage());
            txtPassword.setText("");
            txtPassword.requestFocusInWindow();
        }
    }

    public boolean isAuthenticated() {
        return authenticated;
    }

    public String getAdminId() {
        return adminId;
    }

    public String getAdminDisplayName() {
        return adminDisplayName;
    }
}
