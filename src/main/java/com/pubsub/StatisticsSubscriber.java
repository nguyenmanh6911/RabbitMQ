package com.pubsub;

import com.rabbitmq.client.CancelCallback;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.DeliverCallback;
import com.rabbitmq.client.Delivery;

import java.nio.charset.StandardCharsets;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

public class StatisticsSubscriber {

    private static void countStudents(Enrollment event) throws Exception {
        try (java.sql.Connection db = PubSub.openDb("statistics")) {
            db.createStatement().execute(
                    "CREATE TABLE IF NOT EXISTS students (course_id TEXT, student_id TEXT, PRIMARY KEY (course_id, student_id))");

            PreparedStatement insert = db.prepareStatement(
                    "INSERT INTO students VALUES (?, ?) ON CONFLICT(course_id, student_id) DO NOTHING");
            insert.setString(1, event.courseId);
            insert.setString(2, event.studentId);
            insert.executeUpdate();

            PreparedStatement countStmt = db.prepareStatement(
                    "SELECT COUNT(*) FROM students WHERE course_id = ?");
            countStmt.setString(1, event.courseId);
            ResultSet rs = countStmt.executeQuery();
            int count = rs.next() ? rs.getInt(1) : 0;

            System.out.println("[Thống kê] " + event.studentId + " / " + event.courseId + " / " + event.credits
                    + " tín chỉ | mã sự kiện " + event.eventId + " | Sĩ số " + event.courseId + " là " + count + " SV");
        }
    }

    public static void main(String[] args) throws Exception {
        Connection conn = PubSub.connect();
        Channel channel = conn.createChannel();
        String queue = PubSub.setupQueue(channel, "statistics", "Thống kê", args);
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

                    countStudents(event);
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
