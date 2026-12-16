package com.pubsub;

import com.rabbitmq.client.CancelCallback;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.DeliverCallback;
import com.rabbitmq.client.Delivery;

import java.nio.charset.StandardCharsets;

public class EmailSubscriber {
    public static void main(String[] args) throws Exception {
        Connection conn = PubSub.connect();
        Channel channel = conn.createChannel();
        String queue = PubSub.setupQueue(channel, "email", "Email", args);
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

                    System.out.println("[Email] Đã gửi email cho SV " + event.studentId + " / " + event.courseId
                            + " / " + event.credits + " tín chỉ | mã sự kiện " + event.eventId);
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
