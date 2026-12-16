package com.pubsub;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.Arrays;

public class PubSub {
    public static final String EXCHANGE = "enrollments";
    public static final String SHARED_EXCHANGE = "enrollments.shared";
    public static final String SHARED_QUEUE = "enrollments.shared.workers";

    // tạo kết nối đen RabbitMQ
    public static Connection connect() throws Exception {
        ConnectionFactory factory = new ConnectionFactory();
        factory.setHost("localhost");
        return factory.newConnection();
    }

    // mở kết nối đến sqlite
    public static java.sql.Connection openDb(String name) throws Exception {
        Files.createDirectories(Path.of("data"));
        return DriverManager.getConnection("jdbc:sqlite:data/" + name + ".db");
    }

    // thiết lập exchange và queue
    public static String setupQueue(Channel channel, String service, String label, String[] args) throws Exception {
        boolean shared = Arrays.asList(args).contains("--shared");
        boolean setupOnly = Arrays.asList(args).contains("--setup-only");

        String exchange = shared ? SHARED_EXCHANGE : EXCHANGE;
        String queue = shared ? SHARED_QUEUE : "enrollments." + service;

        channel.exchangeDeclare(exchange, "fanout", true);
        channel.queueDeclare(queue, true, false, false, null);
        channel.queueBind(queue, exchange, "");

        if (setupOnly) {
            return null;
        }

        channel.basicQos(1);
        System.out.println("[" + label + "] Đang nghe queue " + queue + " qua exchange " + exchange);
        return queue;
    }
}
