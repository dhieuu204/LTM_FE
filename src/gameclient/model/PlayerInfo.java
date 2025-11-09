package com.tamcam.client.model;

public class PlayerInfo {
    public enum Status { BUSY, IDLE }

    private final String name;
    private final int points;
    private final Status status;

    public PlayerInfo(String name, int points, Status status) {
        this.name = name;
        this.points = points;
        this.status = status;
    }
    public String getName() { return name; }
    public int getPoints() { return points; }
    public Status getStatus() { return status; }

    @Override public String toString() {
        // dùng khi chưa có renderer; fallback
        return name + "  |  " + points + " điểm  |  " + (status == Status.BUSY ? "Đang bận" : "Đang rỗi");
    }
}
