package com.diego.bandnav;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

final class TripStore {
    static final long EXPIRY_MS = 2L * 60 * 60 * 1000;

    static final class Trip {
        boolean active;
        boolean simulating;
        Profile profile = Profile.BIKE;
        String destination = "";
        double destLat;
        double destLon;
        double progress;
        double lastLat;
        double lastLon;
        long startedAt;
        long updatedAt;
        long routeId;
        double routeDistance;
        double routeDuration;
        String routeSource = "";
        final List<double[]> line = new ArrayList<>();
        final List<Step> steps = new ArrayList<>();

        /** A trip without a timestamp comes from an older version and is treated as expired. */
        boolean expired(long now) {
            return updatedAt <= 0 || now - updatedAt > EXPIRY_MS;
        }
    }

    private final File progressFile;
    private final File routeFile;

    TripStore(Context context) {
        progressFile = new File(context.getFilesDir(), "trip.json");
        routeFile = new File(context.getFilesDir(), "route.json");
    }

    synchronized void saveProgress(Trip trip) {
        try {
            JSONObject root = new JSONObject();
            root.put("active", trip.active);
            root.put("simulating", trip.simulating);
            root.put("profile", trip.profile.id);
            root.put("destination", trip.destination);
            root.put("destLat", trip.destLat);
            root.put("destLon", trip.destLon);
            root.put("progress", trip.progress);
            root.put("lastLat", trip.lastLat);
            root.put("lastLon", trip.lastLon);
            root.put("startedAt", trip.startedAt);
            root.put("updatedAt", trip.updatedAt);
            root.put("routeId", trip.routeId);
            write(progressFile, root.toString());
        } catch (Exception ignored) {
        }
    }

    synchronized void saveRoute(Trip trip) {
        try {
            JSONObject root = new JSONObject();
            root.put("routeId", trip.routeId);
            root.put("distance", trip.routeDistance);
            root.put("duration", trip.routeDuration);
            root.put("source", trip.routeSource);
            JSONArray line = new JSONArray();
            for (double[] point : trip.line) {
                JSONArray pair = new JSONArray();
                pair.put(point[0]);
                pair.put(point[1]);
                line.put(pair);
            }
            root.put("line", line);
            JSONArray steps = new JSONArray();
            for (Step step : trip.steps) {
                JSONObject item = new JSONObject();
                item.put("type", step.type);
                item.put("modifier", step.modifier);
                item.put("street", step.street);
                item.put("lat", step.lat);
                item.put("lon", step.lon);
                item.put("distance", step.distance);
                item.put("exit", step.exit);
                item.put("shapeIndex", step.shapeIndex);
                steps.put(item);
            }
            root.put("steps", steps);
            write(routeFile, root.toString());
        } catch (Exception ignored) {
        }
    }

    synchronized Trip load() {
        Trip trip = new Trip();
        try {
            String text = read(progressFile);
            if (text == null) return trip;
            JSONObject root = new JSONObject(text);
            trip.active = root.optBoolean("active", false);
            trip.simulating = root.optBoolean("simulating", false);
            trip.profile = Profile.from(root.optString("profile", "bike"));
            trip.destination = root.optString("destination", "");
            trip.destLat = root.optDouble("destLat", 0);
            trip.destLon = root.optDouble("destLon", 0);
            trip.progress = root.optDouble("progress", 0);
            trip.lastLat = root.optDouble("lastLat", 0);
            trip.lastLon = root.optDouble("lastLon", 0);
            trip.startedAt = root.optLong("startedAt", 0);
            trip.updatedAt = root.optLong("updatedAt", 0);
            trip.routeId = root.optLong("routeId", 0);
            String routeText = read(routeFile);
            if (routeText != null && trip.routeId != 0) {
                JSONObject route = new JSONObject(routeText);
                if (route.optLong("routeId", -1) == trip.routeId) readRoute(route, trip);
            }
        } catch (Exception ignored) {
            trip.active = false;
        }
        return trip;
    }

    private static void readRoute(JSONObject root, Trip trip) throws Exception {
        trip.routeDistance = root.optDouble("distance", 0);
        trip.routeDuration = root.optDouble("duration", 0);
        trip.routeSource = root.optString("source", "");
        JSONArray line = root.optJSONArray("line");
        if (line != null) {
            for (int i = 0; i < line.length(); i++) {
                JSONArray pair = line.getJSONArray(i);
                trip.line.add(new double[] { pair.getDouble(0), pair.getDouble(1) });
            }
        }
        JSONArray steps = root.optJSONArray("steps");
        if (steps != null) {
            for (int i = 0; i < steps.length(); i++) {
                JSONObject item = steps.getJSONObject(i);
                trip.steps.add(new Step(
                        item.optString("type"),
                        item.optString("modifier"),
                        item.optString("street"),
                        item.optDouble("lat"),
                        item.optDouble("lon"),
                        item.optDouble("distance"),
                        item.optInt("exit", 0),
                        item.optInt("shapeIndex", -1)));
            }
        }
        if (trip.line.size() < 2 || trip.steps.isEmpty()) {
            trip.line.clear();
            trip.steps.clear();
        }
    }

    synchronized void clear() {
        progressFile.delete();
        routeFile.delete();
    }

    private static void write(File file, String text) throws Exception {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        File tmp = new File(file.getAbsolutePath() + ".tmp");
        FileOutputStream out = new FileOutputStream(tmp);
        try {
            out.write(bytes);
            out.getFD().sync();
        } finally {
            out.close();
        }
        if (!tmp.renameTo(file)) {
            FileOutputStream direct = new FileOutputStream(file);
            try {
                direct.write(bytes);
            } finally {
                direct.close();
            }
            tmp.delete();
        }
    }

    private static String read(File file) throws Exception {
        if (!file.exists()) return null;
        FileInputStream in = new FileInputStream(file);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) > 0) out.write(buffer, 0, count);
            return out.size() == 0 ? null : new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            in.close();
        }
    }
}
