package com.pubsub;

import com.rabbitmq.client.CancelCallback;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.DeliverCallback;
import com.rabbitmq.client.Delivery;

import java.nio.charset.StandardCharsets;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

public class TuitionSubscriber {
    private static final long PRICE_PER_CREDIT = 500_000;

    private static String vnd(long amount) {
        return String.format("%,d đ", amount).replace(',', '.');
    }

    private static void chargeTuition(Enrollment event) throws Exception {
        long amount = event.credits * PRICE_PER_CREDIT;

        try (java.sql.Connection db = PubSub.openDb("tuition")) {
            db.createStatement().execute(
                    "CREATE TABLE IF NOT EXISTS charges (event_id TEXT PRIMARY KEY, student_id TEXT, amount INTEGER)");

            PreparedStatement insert = db.prepareStatement(
                    "INSERT INTO charges VALUES (?, ?, ?) ON CONFLICT(event_id) DO NOTHING");
            insert.setString(1, event.eventId);
            insert.setString(2, event.studentId);
            insert.setLong(3, amount);
            int added = insert.executeUpdate();

            PreparedStatement sum = db.prepareStatement(
                    "SELECT COALESCE(SUM(amount), 0) FROM charges WHERE student_id = ?");
            sum.setString(1, event.studentId);
            ResultSet rs = sum.executeQuery();
            long total = rs.next() ? rs.getLong(1) : 0;

            String status = added > 0 ? "Cộng " + vnd(amount) : "Bỏ qua sự kiện trùng";
            System.out.println("[Học phí] " + event.studentId + " / " + event.courseId + " / " + event.credits
                    + " tín chỉ | mã sự kiện " + event.eventId + " | " + status + " | Tổng " + vnd(total));
        }
    }

    public static void main(String[] args) throws Exception {
        Connection conn = PubSub.connect();
        Channel channel = conn.createChannel();
        String queue = PubSub.setupQueue(channel, "tuition", "Học phí", args);
        if (queue == null) {
            channel.close();
            conn.close();
            return;
        }

        DeliverCallback deliverCallback = new DeliverCallback() {
            @Override
            public void handle(String consumerTag, Delivery delivery) {
                try {
                    String json = new String(delivery.getBody(), StandardCharsets.UTF_8);
                    Enrollment event = Enrollment.fromJson(json);

                    chargeTuition(event);
                    channel.basicAck(delivery.getEnvelope().getDeliveryTag(), false);
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        };

        CancelCallback cancelCallback = new CancelCallback() {
            @Override
            public void handle(String consumerTag) {
            }
        };

        channel.basicConsume(queue, false, deliverCallback, cancelCallback);
    }
}
