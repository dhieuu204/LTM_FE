package com.tamcam.client.ui;

import com.tamcam.client.model.PlayerInfo;
import javax.swing.*;
import java.awt.*;

public class PlayerCellRenderer extends JPanel implements ListCellRenderer<PlayerInfo> {
    private final JLabel nameLbl = new JLabel();
    private final JLabel ptsLbl = new JLabel();
    private final JLabel statusLbl = new JLabel();

    public PlayerCellRenderer() {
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
            JList<? extends PlayerInfo> list,
            PlayerInfo value,
            int index,
            boolean isSelected,
            boolean cellHasFocus) {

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
        return this;
    }
}
