package ru.mcapex.mod.forge;

import com.google.gson.*;

final class ApexMotion {
    private final JsonObject left, right;
    private final double weight;

    ApexMotion(JsonArray keys, double time) {
        double t = time - Math.floor(time);
        int i = 0;
        while (i < keys.size() && keys.get(i).getAsJsonObject().get("t").getAsDouble() <= t) i++;
        left = keys.get((i + keys.size() - 1) % keys.size()).getAsJsonObject();
        right = keys.get(i % keys.size()).getAsJsonObject();
        double start = left.get("t").getAsDouble() - (i == 0 ? 1 : 0);
        double end = right.get("t").getAsDouble() + (i == keys.size() ? 1 : 0);
        double f = (t - start) / (end - start);
        String ease = left.get("ease").getAsString();
        weight = ease.equals("hold") ? 0 : ease.equals("smooth") ? f*f*(3-2*f) : f;
    }

    double sample(String field, int axis) {
        double a = left.getAsJsonArray(field).get(axis).getAsDouble();
        return a + (right.getAsJsonArray(field).get(axis).getAsDouble() - a) * weight;
    }
}
