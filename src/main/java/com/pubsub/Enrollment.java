package com.pubsub;

import com.google.gson.Gson;

public class Enrollment {
    public String studentId;
    public String courseId;
    public int credits;
    public String eventId;

    private static final Gson gson = new Gson();

    public Enrollment(String studentId, String courseId, int credits, String eventId) {
        this.studentId = studentId;
        this.courseId = courseId;
        this.credits = credits;
        this.eventId = eventId;
    }

    public String toJson() {
        return gson.toJson(this);
    }

    public static Enrollment fromJson(String json) {
        return gson.fromJson(json, Enrollment.class);
    }
}
