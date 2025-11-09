package gameclient;

import javax.swing.*;
import javax.swing.text.DefaultCaret;
import java.awt.*;
import java.io.*;
import java.net.Socket;
import java.util.*;
import java.util.List;

public class GameClient extends JFrame {
    // ==== Config server (chỉnh nếu cần) ====
    private static final String DEFAULT_HOST = "26.239.176.24";
    private static final int    DEFAULT_PORT = 8286;

    // ==== Socket/state ====
    private Socket socket;
    private BufferedReader in;
    private PrintWriter out;
    private volatile boolean running = false;
    private Thread listenerThread;
    private boolean loggedIn = false;
    private String currentUsername = null; // để loại chính mình khỏi danh sách online

    // ==== UI: CardLayout với 2 màn ====
    private final CardLayout cards = new CardLayout();
    private final JPanel root = new JPanel(cards);

    // Auth view
    private final JPanel authView = new JPanel(new GridBagLayout());
    private final JTextField userField = new JTextField(16);
    private final JPasswordField passField = new JPasswordField(16);
    private final JButton btnRegister = new JButton("Register");
    private final JButton btnLogin = new JButton("Login");
    private final JTextArea logAuth = new JTextArea(6, 30);

    // Lobby view (đã nâng cấp)
    private final JPanel lobbyView = new JPanel(new BorderLayout(8,8));
    private final JLabel onlineCount = new JLabel("Online: 0");
    private final JButton btnLogout = new JButton("Logout");
    private final JTextArea logLobby = new JTextArea(6, 30);

    // ==== NEW: Danh sách người chơi (Tên – Điểm – Trạng thái) ====
    private final DefaultListModel<PlayerInfo> onlineModel = new DefaultListModel<>();
    private final JList<PlayerInfo>            onlineList  = new JList<>(onlineModel);
    private final JButton btnRefresh = new JButton("Làm mới");
    private final JButton btnChat    = new JButton("Chat riêng");
    private final JButton btnInvite  = new JButton("Mời chơi");

    // Map quản lý các cửa sổ chat đang mở
    private final Map<String, ChatWindow> chats = new HashMap<>();

    public GameClient() {
        super("Game Client");
        setDefaultCloseOperation(EXIT_ON_CLOSE);

        // ===== Build Auth view =====
        logAuth.setEditable(false);
        logAuth.setLineWrap(true);
        logAuth.setWrapStyleWord(true);
        ((DefaultCaret)logAuth.getCaret()).setUpdatePolicy(DefaultCaret.ALWAYS_UPDATE);

        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(6,6,6,6);
        c.fill = GridBagConstraints.HORIZONTAL;

        c.gridx=0; c.gridy=0; authView.add(new JLabel("Username:"), c);
        c.gridx=1; c.gridy=0; authView.add(userField, c);
        c.gridx=0; c.gridy=1; authView.add(new JLabel("Password:"), c);
        c.gridx=1; c.gridy=1; authView.add(passField, c);

        JPanel rowButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        rowButtons.add(btnRegister);
        rowButtons.add(btnLogin);
        c.gridx=0; c.gridy=2; c.gridwidth=2; authView.add(rowButtons, c);

        c.gridx=0; c.gridy=3; c.gridwidth=2; c.fill = GridBagConstraints.BOTH;
        authView.add(new JScrollPane(logAuth), c);

        // ===== Build Lobby view =====
        logLobby.setEditable(false);
        logLobby.setLineWrap(true);
        logLobby.setWrapStyleWord(true);
        ((DefaultCaret)logLobby.getCaret()).setUpdatePolicy(DefaultCaret.ALWAYS_UPDATE);

        JPanel topBar = new JPanel(new BorderLayout(8,0));
        JPanel topLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        topLeft.add(new JLabel("Người chơi đang online"));
        topLeft.add(Box.createHorizontalStrut(12));
        topLeft.add(onlineCount);
        JPanel topRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        topRight.add(btnRefresh);
        topRight.add(btnLogout);
        topBar.add(topLeft, BorderLayout.WEST);
        topBar.add(topRight, BorderLayout.EAST);

        // list + renderer
        onlineList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        onlineList.setCellRenderer(new PlayerCellRenderer());

        // Bottom action bar
        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 6));
        bottom.add(btnChat);
        bottom.add(btnInvite);

        lobbyView.add(topBar, BorderLayout.NORTH);
        lobbyView.add(new JScrollPane(onlineList), BorderLayout.CENTER);
        lobbyView.add(new JScrollPane(logLobby), BorderLayout.SOUTH);
        lobbyView.add(bottom, BorderLayout.PAGE_END);

        // ===== Root (cards) =====
        root.add(authView, "auth");
        root.add(lobbyView, "lobby");
        add(root);

        // ===== Actions =====
        btnRegister.addActionListener(e -> sendRegister());
        btnLogin.addActionListener(e -> sendLogin());
        btnLogout.addActionListener(e -> sendLogout());
        btnRefresh.addActionListener(e -> requestOnline());
        btnChat.addActionListener(e -> {
            PlayerInfo p = onlineList.getSelectedValue();
            if (p != null) openChatWindow(p.getName());
        });
        btnInvite.addActionListener(e -> {
            PlayerInfo p = onlineList.getSelectedValue();
            if (p != null && isConnected()) out.println("INVITE|" + p.getName());
        });
        passField.addActionListener(e -> btnLogin.doClick()); // Enter = Login
        onlineList.addMouseListener(new java.awt.event.MouseAdapter() {
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) {
                    PlayerInfo p = onlineList.getSelectedValue();
                    if (p != null) openChatWindow(p.getName());
                }
            }
        });

        pack();
        setSize(Math.max(getWidth(), 640), Math.max(getHeight(), 500));
        setLocationRelativeTo(null);
        showAuth();
    }

    // ===== View helpers =====
    private void showAuth()  { cards.show(root, "auth"); }
    private void showLobby() { cards.show(root, "lobby"); }

    private void logA(String s){ logAuth.append(s + "\n"); }
    private void logL(String s){ logLobby.append(s + "\n"); }

    // ===== Connect / Listener =====
    private void connectIfNeeded() throws IOException {
        if (isConnected()) return;
        socket = new Socket(DEFAULT_HOST, DEFAULT_PORT);
        in  = new BufferedReader(new InputStreamReader(socket.getInputStream(), "UTF-8"));
        out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), "UTF-8"), true);
        running = true;

        // Gửi CLIENT_ID để server enforce "mỗi máy một tài khoản"
        out.println("CLIENT_ID|" + getOrCreateClientId());

        listenerThread = new Thread(() -> {
            try {
                String line;
                while (running && (line = in.readLine()) != null) {
                    final String msg = line;
                    SwingUtilities.invokeLater(() -> handleServerMessage(msg));
                }
            } catch (IOException ex) {
                if (running) SwingUtilities.invokeLater(() -> {
                    if (loggedIn) logL("Disconnected from server.");
                    else logA("Disconnected from server.");
                    // Mất kết nối → quay về Auth
                    loggedIn = false;
                    showAuth();
                });
            } finally {
                safeCloseSocket();
                in = null; out = null; socket = null;
                running = false;
            }
        }, "client-listener");
        listenerThread.setDaemon(true);
        listenerThread.start();
    }

    private boolean isConnected() {
        return socket != null && socket.isConnected() && !socket.isClosed() && out != null && running;
    }

    private void safeCloseSocket() {
        try { if (socket != null && !socket.isClosed()) socket.close(); } catch (IOException ignored) {}
    }

    // ===== Commands =====
    private void sendRegister() {
        String user = userField.getText().trim();
        char[] pass = passField.getPassword();
        if (user.isEmpty() || pass.length == 0) { logA("Enter username and password."); return; }
        try {
            connectIfNeeded();
            out.println("REGISTER|" + user + "|" + new String(pass));
        } catch (IOException e) {
            logA("Cannot connect: " + e.getMessage());
        } finally {
            Arrays.fill(pass, '\0');
            passField.setText("");
        }
    }

    private void sendLogin() {
        String user = userField.getText().trim();
        char[] pass = passField.getPassword();
        if (user.isEmpty() || pass.length == 0) { logA("Enter username and password."); return; }
        try {
            connectIfNeeded();
            out.println("LOGIN|" + user + "|" + new String(pass));
            // Set tạm, sẽ chuẩn hơn nếu server trả OK|LoggedIn|<username>
            currentUsername = user;
        } catch (IOException e) {
            logA("Cannot connect: " + e.getMessage());
        } finally {
            Arrays.fill(pass, '\0');
            passField.setText("");
        }
    }

    private void sendLogout() {
        if (!isConnected()) { showAuth(); loggedIn = false; return; }
        try {
            out.println("LOGOUT");
            out.flush();
            try { socket.shutdownOutput(); } catch (Exception ignored) {}
        } catch (Exception ignored) {
        } finally {
            loggedIn = false;
            running = false;
            safeCloseSocket();
            chats.values().forEach(w -> { try { w.dispose(); } catch (Exception ignored) {} });
            chats.clear();
            showAuth();
        }
    }

    private void requestOnline() {
        if (isConnected()) out.println("GET_ONLINE");
    }

    // ===== Chat windows manager =====
    private void openChatWindow(String target) {
        ChatWindow cw = chats.get(target);
        if (cw == null) {
            cw = new ChatWindow(target, out);
            chats.put(target, cw);
        }
        cw.setVisible(true);
        cw.toFront();

        // Yêu cầu lịch sử mỗi lần mở (hoặc lần đầu)
        if (isConnected()) {
            out.println("GET_CHAT_HISTORY|" + target);
        }
    }

    // ===== NEW: Đổ dữ liệu người chơi vào list =====
    private void setPlayers(List<PlayerInfo> players) {
        onlineModel.clear();
        String me = (currentUsername != null) ? currentUsername : userField.getText().trim();
        for (PlayerInfo p : players) {
            if (p.getName().equalsIgnoreCase(me)) continue; // bỏ chính mình
            onlineModel.addElement(p);
        }
        onlineCount.setText("Online: " + onlineModel.getSize());
    }

    private void upsertPlayer(PlayerInfo p) {
        for (int i = 0; i < onlineModel.size(); i++) {
            if (onlineModel.get(i).getName().equalsIgnoreCase(p.getName())) {
                onlineModel.set(i, p);
                onlineList.repaint();
                return;
            }
        }
        onlineModel.addElement(p);
        onlineList.repaint();
        onlineCount.setText("Online: " + onlineModel.getSize());
    }

    // ===== Message handler =====
    private void handleServerMessage(String line) {
        // Đăng nhập thành công
        if (line.startsWith("OK|LoggedIn")) {
            loggedIn = true;
            showLobby();
            logL("Logged in.");
            requestOnline();
            return;
        }
        // Đăng xuất
        if (line.startsWith("OK|LoggedOut")) {
            loggedIn = false;
            logA("Logged out.");
            showAuth();
            return;
        }

        // ==== NEW: Danh sách online đầy đủ: ONLINE_LIST|name,points,status;name2,points2,status2 ====
        if (line.startsWith("ONLINE_LIST|")) {
            String payload = line.substring("ONLINE_LIST|".length());
            List<PlayerInfo> players = parseOnlinePayload(payload);
            setPlayers(players);
            return;
        }

        // Back-compat: ONLINE|user1|user2|...
        if (line.startsWith("ONLINE")) {
            String[] parts = line.split("\\|");
            List<PlayerInfo> players = new ArrayList<>();
            for (int i = 1; i < parts.length; i++) {
                String u = parts[i].trim();
                if (!u.isEmpty()) {
                    players.add(new PlayerInfo(u, 0, PlayerInfo.Status.IDLE)); // fallback
                }
            }
            setPlayers(players);
            return;
        }

        // ==== NEW: Cập nhật trạng thái từng user ====
        // Ví dụ: USER_STATUS|alice|BUSY|1200
        if (line.startsWith("USER_STATUS|")) {
            String[] f = line.split("\\|");
            if (f.length >= 3) {
                String name = f[1];
                PlayerInfo.Status st = "BUSY".equalsIgnoreCase(f[2]) ? PlayerInfo.Status.BUSY : PlayerInfo.Status.IDLE;
                int pts = 0;
                if (f.length >= 4) try { pts = Integer.parseInt(f[3]); } catch (Exception ignored) {}
                upsertPlayer(new PlayerInfo(name, pts, st));
            }
            return;
        }

        // Máy đã bound với tài khoản khác
        if (line.startsWith("ERROR|MachineBound")) {
            String[] pp = line.split("\\|");
            String boundUser = (pp.length >= 3) ? pp[2] : "";
            logA("This machine is already logged in as: " + boundUser + ".");
            return;
        }
        // Tin nhắn riêng đến: PRIVATE_FROM|<fromUser>|<message>
        if (line.startsWith("PRIVATE_FROM|")) {
            String[] parts = line.split("\\|", 3); // 3 để không vỡ message nếu có |
            if (parts.length >= 3) {
                String from = parts[1];
                String msg = parts[2].replace("\\|", "|");
                ChatWindow cw = chats.get(from);
                if (cw == null) {
                    cw = new ChatWindow(from, out);
                    chats.put(from, cw);
                }
                cw.setVisible(true);
                cw.receive(from, msg);
            }
            return;
        }
        // Phản hồi gửi riêng: PRIVATE_SENT|<target>|OK hoặc ...|OFFLINE (tùy server)
        if (line.startsWith("PRIVATE_SENT|")) {
            String[] parts = line.split("\\|", 3);
            String to = (parts.length >= 2) ? parts[1] : "";
            String status = (parts.length >= 3) ? parts[2] : "";
            if ("OFFLINE".equalsIgnoreCase(status)) {
                ChatWindow cw = chats.get(to);
                if (cw != null) cw.receive("SYSTEM", "Người nhận đang offline.");
                else logL("Người nhận " + to + " offline.");
            }
            return;
        }
        // Lịch sử: CHAT_HISTORY|<other>|sender|msg|time|sender|msg|time|...
        if (line.startsWith("CHAT_HISTORY|")) {
            String[] parts = line.split("\\|");
            if (parts.length >= 2) {
                String other = parts[1];
                ChatWindow cw = chats.get(other);
                if (cw == null) {
                    cw = new ChatWindow(other, out);
                    chats.put(other, cw);
                }
                cw.setVisible(true);

                for (int i = 2; i + 2 < parts.length; i += 3) {
                    String sender = parts[i];
                    String msg = parts[i + 1].replace("\\|", "|");
                    String time = parts[i + 2];
                    cw.receiveHistory(sender, msg, time);
                }
            }
            return;
        }

        // generic log
        if (loggedIn) logL("Server: " + line);
        else logA("Server: " + line);
    }

    // ==== NEW: Parser cho payload ONLINE_LIST ====
    private static List<PlayerInfo> parseOnlinePayload(String payload) {
        List<PlayerInfo> out = new ArrayList<>();
        if (payload == null || payload.isEmpty()) return out;
        // "name,points,status;name2,points2,status2"
        String[] rows = payload.split(";");
        for (String r : rows) {
            if (r == null || r.trim().isEmpty()) continue;
            String[] f = r.trim().split(",");
            String name = f.length >= 1 ? f[0].trim() : "";
            int pts = 0;
            if (f.length >= 2) {
                try { pts = Integer.parseInt(f[1].trim()); } catch (Exception ignored) {}
            }
            PlayerInfo.Status st = PlayerInfo.Status.IDLE;
            if (f.length >= 3 && "BUSY".equalsIgnoreCase(f[2].trim())) st = PlayerInfo.Status.BUSY;
            if (!name.isEmpty()) out.add(new PlayerInfo(name, pts, st));
        }
        return out;
    }

    // ===== Persisted clientId (mỗi máy 1 mã) =====
    private String getOrCreateClientId() {
        try {
            String home = System.getProperty("user.home");
            File f = new File(home, ".gameclient-id");
            if (f.exists()) {
                try (BufferedReader r = new BufferedReader(new FileReader(f))) {
                    String id = r.readLine();
                    if (id != null && !id.trim().isEmpty()) return id.trim();
                }
            }
            String id = java.util.UUID.randomUUID().toString();
            try (PrintWriter w = new PrintWriter(new FileWriter(f))) {
                w.println(id);
            }
            return id;
        } catch (IOException e) {
            return "cid-" + System.currentTimeMillis() + "-" + Math.random();
        }
    }

    // ===== Cửa sổ chat 1–1 =====
    static class ChatWindow extends JFrame {
        private final String target;
        private final PrintWriter out;
        private final JTextArea txtChat = new JTextArea();
        private final JTextField txtInput = new JTextField();

        ChatWindow(String target, PrintWriter out) {
            super("Chat với " + target);
            this.target = target;
            this.out = out;

            setSize(420, 340);
            setLayout(new BorderLayout(8,8));
            txtChat.setEditable(false);
            txtChat.setLineWrap(true);
            txtChat.setWrapStyleWord(true);
            ((DefaultCaret)txtChat.getCaret()).setUpdatePolicy(DefaultCaret.ALWAYS_UPDATE);

            add(new JScrollPane(txtChat), BorderLayout.CENTER);
            add(txtInput, BorderLayout.SOUTH);

            txtInput.addActionListener(e -> sendMessage());
            setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        }

        private void sendMessage() {
            String msg = txtInput.getText().trim();
            if (msg.isEmpty()) return;
            if (out != null) {
                out.println("PRIVATE_MSG|" + target + "|" + msg);
                appendMine(msg);
                txtInput.setText("");
            }
        }

        void appendMine(String msg) {
            txtChat.append("Tôi: " + msg + "\n");
        }

        void receive(String from, String msg) {
            txtChat.append(from + ": " + msg + "\n");
        }

        // Dùng khi nhận lịch sử
        void receiveHistory(String from, String msg, String time) {
            txtChat.append("[" + time + "] " + from + ": " + msg + "\n");
        }
    }

    // ===== NEW: Model & Renderer =====
    static class PlayerInfo {
        enum Status { BUSY, IDLE }
        private final String name;
        private final int points;
        private final Status status;

        PlayerInfo(String name, int points, Status status) {
            this.name = name;
            this.points = points;
            this.status = status;
        }
        String getName() { return name; }
        int getPoints() { return points; }
        Status getStatus() { return status; }
        @Override public String toString() { // fallback
            return name + " | " + points + " điểm | " + (status == Status.BUSY ? "Đang bận" : "Đang rỗi");
        }
    }

    static class PlayerCellRenderer extends JPanel implements ListCellRenderer<PlayerInfo> {
        private final JLabel nameLbl = new JLabel();
        private final JLabel ptsLbl = new JLabel();
        private final JLabel statusLbl = new JLabel();

        PlayerCellRenderer() {
            setLayout(new BorderLayout(8, 0));
            JPanel center = new JPanel(new GridLayout(2, 1));
            center.add(nameLbl);
            center.add(ptsLbl);
            add(center, BorderLayout.CENTER);
            add(statusLbl, BorderLayout.EAST);

            nameLbl.setFont(nameLbl.getFont().deriveFont(Font.BOLD, 13f));
            ptsLbl.setFont(ptsLbl.getFont().deriveFont(Font.PLAIN, 12f));
            statusLbl.setFont(statusLbl.getFont().deriveFont(Font.PLAIN, 12f));
            setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        }

        @Override
        public Component getListCellRendererComponent(
                JList<? extends PlayerInfo> list, PlayerInfo value, int index,
                boolean isSelected, boolean cellHasFocus) {

            nameLbl.setText(value.getName());
            ptsLbl.setText("Điểm: " + value.getPoints());

            boolean busy = value.getStatus() == PlayerInfo.Status.BUSY;
            statusLbl.setText(busy ? "Đang bận" : "Đang rỗi");
            statusLbl.setForeground(busy ? new Color(220, 0, 0) : new Color(0, 140, 0));

            if (isSelected) {
                setBackground(list.getSelectionBackground());
                setForeground(list.getSelectionForeground());
            } else {
                setBackground(list.getBackground());
                setForeground(list.getForeground());
            }
            setOpaque(true);
            return this;
        }
    }

    // ===== Main =====
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new GameClient().setVisible(true));
    }
}
