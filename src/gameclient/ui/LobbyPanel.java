package com.tamcam.client.ui;

import com.tamcam.client.model.PlayerInfo;
import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

public class LobbyPanel extends JPanel {
    private final DefaultListModel<PlayerInfo> model = new DefaultListModel<>();
    private final JList<PlayerInfo> list = new JList<>(model);
    private final JButton refreshBtn = new JButton("Làm mới");

    // callback để bắn lệnh GET_ONLINE lên server từ GameClient
    public interface Listener {
        void onRefreshOnlineRequested();
        void onOpenPrivateChat(String username);
        void onInvite(String username); // nếu cần mời chơi
    }
    private Listener listener;

    public LobbyPanel() {
        setLayout(new BorderLayout(8, 8));
        list.setCellRenderer(new PlayerCellRenderer());
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        add(new JScrollPane(list), BorderLayout.CENTER);

        JPanel top = new JPanel(new BorderLayout());
        JLabel title = new JLabel("Người chơi đang online");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 14f));
        top.add(title, BorderLayout.WEST);
        top.add(refreshBtn, BorderLayout.EAST);
        add(top, BorderLayout.NORTH);

        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton chatBtn = new JButton("Chat riêng");
        JButton inviteBtn = new JButton("Mời chơi");
        bottom.add(chatBtn);
        bottom.add(inviteBtn);
        add(bottom, BorderLayout.SOUTH);

        refreshBtn.addActionListener(e -> { if (listener != null) listener.onRefreshOnlineRequested(); });
        chatBtn.addActionListener(e -> {
            PlayerInfo p = list.getSelectedValue();
            if (p != null && listener != null) listener.onOpenPrivateChat(p.getName());
        });
        inviteBtn.addActionListener(e -> {
            PlayerInfo p = list.getSelectedValue();
            if (p != null && listener != null) listener.onInvite(p.getName());
        });
    }

    public void setListener(Listener listener) { this.listener = listener; }

    /** Nhận dữ liệu đã parse từ GameClient và đổ vào list */
    public void setPlayers(List<PlayerInfo> players) {
        model.clear();
        for (PlayerInfo p : players) model.addElement(p);
    }

    /** Tiện ích nếu muốn cập nhật 1 user */
    public void upsertPlayer(PlayerInfo p) {
        for (int i = 0; i < model.size(); i++) {
            if (model.get(i).getName().equals(p.getName())) {
                model.set(i, p);
                return;
            }
        }
        model.addElement(p);
    }

    /** Xóa 1 user khỏi danh sách */
    public void removePlayerByName(String username) {
        for (int i = 0; i < model.size(); i++) {
            if (model.get(i).getName().equals(username)) {
                model.remove(i);
                return;
            }
        }
    }

    // demo parser fallback nếu server trả về chuỗi "ONLINE_LIST|name,points,status;..."
    public static List<PlayerInfo> parseOnlinePayload(String payload) {
        List<PlayerInfo> out = new ArrayList<>();
        if (payload == null || payload.isEmpty()) return out;
        String[] rows = payload.split(";");
        for (String r : rows) {
            String[] f = r.trim().split(",");
            if (f.length >= 3) {
                String name = f[0].trim();
                int pts = safeInt(f[1].trim());
                PlayerInfo.Status st = "BUSY".equalsIgnoreCase(f[2].trim())
                        ? PlayerInfo.Status.BUSY : PlayerInfo.Status.IDLE;
                out.add(new PlayerInfo(name, pts, st));
            }
        }
        return out;
    }

    private static int safeInt(String s) { try { return Integer.parseInt(s); } catch (Exception e) { return 0; } }
}
