package com.pubsub;

import com.rabbitmq.client.CancelCallback;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.DeliverCallback;
import com.rabbitmq.client.Delivery;

import java.nio.charset.StandardCharsets;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

public class ScheduleSubscriber {

    private static void updateSchedule(Enrollment event) throws Exception {
        try (java.sql.Connection db = PubSub.openDb("schedule")) {
            db.createStatement().execute(
                    "CREATE TABLE IF NOT EXISTS classes (student_id TEXT, course_id TEXT, PRIMARY KEY (student_id, course_id))");

            PreparedStatement insert = db.prepareStatement(
                    "INSERT INTO classes VALUES (?, ?) ON CONFLICT(student_id, course_id) DO NOTHING");
            insert.setString(1, event.studentId);
            insert.setString(2, event.courseId);
            insert.executeUpdate();

            PreparedStatement select = db.prepareStatement(
                    "SELECT course_id FROM classes WHERE student_id = ? ORDER BY course_id");
            select.setString(1, event.studentId);
            ResultSet rs = select.executeQuery();

            List<String> courses = new ArrayList<>();
            while (rs.next()) {
                courses.add(rs.getString(1));
            }

            System.out.println("[Thời khóa biểu] " + event.studentId + " / " + event.courseId + " / " + event.credits
                    + " tín chỉ | mã sự kiện " + event.eventId + " | Danh sách môn " + courses);
        }
    }

    public static void main(String[] args) throws Exception {
        Connection conn = PubSub.connect();
        Channel channel = conn.createChannel();
        String queue = PubSub.setupQueue(channel, "schedule", "Thời khóa biểu", args);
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

                    updateSchedule(event);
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
