package com.pubsub;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.MessageProperties;

import java.nio.charset.StandardCharsets;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class RegisterPublisher {

    public static void main(String[] args) throws Exception {
        // xử lí tham số
        boolean shared = false;
        List<String> params = new ArrayList<>();
        for (String arg : args) {
            if (arg.equals("--shared")) {
                shared = true;
            } else {
                params.add(arg);
            }
        }

        if (params.isEmpty()) {
            return;
        }

        // lưu hoặc đọc event trong databsase
        String command = params.get(0);
        Enrollment event;

        try (java.sql.Connection db = PubSub.openDb("register")) {
            db.createStatement().execute(
                    "CREATE TABLE IF NOT EXISTS events (event_id TEXT PRIMARY KEY, body TEXT)");

            if (command.equals("register")) {
                String studentId = params.get(1);
                String courseId = params.get(2);
                int credits = Integer.parseInt(params.get(3));
                String eventId = UUID.randomUUID().toString();
                event = new Enrollment(studentId, courseId, credits, eventId);

                PreparedStatement ps = db.prepareStatement("INSERT INTO events VALUES (?, ?)");
                ps.setString(1, event.eventId);
                ps.setString(2, event.toJson());
                ps.executeUpdate();
            } else if (command.equals("resend")) {
                String eventId = params.get(1);
                PreparedStatement ps = db.prepareStatement("SELECT body FROM events WHERE event_id = ?");
                ps.setString(1, eventId);
                ResultSet rs = ps.executeQuery();
                if (!rs.next()) {
                    return;
                }
                event = Enrollment.fromJson(rs.getString(1));
            } else {
                return;
            }
        }

        // gửi event lên RabbitMQ
        String exchange = shared ? PubSub.SHARED_EXCHANGE : PubSub.EXCHANGE;
        try (Connection conn = PubSub.connect();
                Channel channel = conn.createChannel()) {

            channel.exchangeDeclare(exchange, "fanout", true);
            byte[] body = event.toJson().getBytes(StandardCharsets.UTF_8);
            channel.basicPublish(exchange, "", MessageProperties.PERSISTENT_TEXT_PLAIN, body);
        }

        String action = command.equals("register") ? "Đã đăng ký" : "Đã gửi lại";
        System.out.println("[Đăng ký] " + action + " -> " + exchange + " | " + event.studentId + " / " + event.courseId
                + " / " + event.credits + " tín chỉ | mã sự kiện " + event.eventId);
    }
}
