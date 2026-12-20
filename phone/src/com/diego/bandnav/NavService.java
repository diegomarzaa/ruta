package com.diego.bandnav;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class NavService extends Service implements LocationListener {
    static final String ACTION_START = "com.diego.bandnav.START";
    static final String ACTION_RESUME = "com.diego.bandnav.RESUME";
    static final String ACTION_STOP = "com.diego.bandnav.STOP";
    static final String ACTION_SIMULATE = "com.diego.bandnav.SIMULATE";
    static final String ACTION_UPDATE = "com.diego.bandnav.UPDATE";
    static final String EXTRA_MANUAL = "manual";
    static final String EXTRA_PROFILE = "profile";
    static final String EXTRA_FACTOR = "factor";
    static final String EXTRA_MUTE = "mute";

    private static final String TAG = "RutaNav";
    private static final String CHANNEL = "bici-nav";
    private static final String TURN_CHANNEL = "bici-turn";
    private static final int NOTE_ID = 42;
    private static final int[] TURN_IDS = { 43, 45 };
    private static final long GPS_PREFERRED_MS = 10000;
    private static final long REROUTE_GAP_MS = 15000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final RouteClient client = new RouteClient();
    private final Random random = new Random();
    private TripStore store;
    private TripStore.Trip trip = new TripStore.Trip();
    private LocationManager locations;
    private PowerManager.WakeLock wakeLock;
    private NotificationManager notifications;

    private RouteProgress progress;
    private final List<Step> marks = new ArrayList<>();
    private double[] markAlong = new double[0];
    private BandPlanner planner = new BandPlanner(Profile.BIKE);

    private long generation;
    private boolean calculating;
    private int routeFailures;
    private long lastFixAt;
    private long lastGpsAt;
    private long lastMatchAt;
    private long offRouteSince;
    private long lastRerouteAt;
    private long lastSaveAt;
    private long lastBandAt;
    private int turnSlot;
    private boolean bandMuted;
    private boolean screenReceiverOn;
    private double simAlong;
    private double simLateral;
    private double simFactor = 1;

    private long lastNoteAt;
    private String lastNoteTitle = "";
    private String lastNoteText = "";
    private String status = "Starting";
    private String arrow = "·";
    private String distanceText = "";
    private String instruction = "";
    private String tripText = "";

    private int guideIndex = -1;
    private double guideToNext;
    private double guideAfterGap;
    private double guideRemaining;
    private int guideMinutes;

    private final Runnable watch = new Runnable() {
        @Override public void run() {
            if (!trip.active) return;
            long now = System.currentTimeMillis();
            if (!trip.simulating && lastFixAt > 0) {
                long age = now - lastFixAt;
                if (age > 12000) {
                    status = "No recent GPS. Using the last position.";
                    publish();
                }
                if (age > 30000) band(planner.onGpsLost());
                if (progress == null && !calculating && now - lastRerouteAt > REROUTE_GAP_MS) {
                    calculate(trip.lastLat, trip.lastLon);
                }
            }
            maybeSave(false);
            holdWake();
            handler.postDelayed(this, 2000);
        }
    };

    private final Runnable simulate = new Runnable() {
        @Override public void run() {
            if (!trip.active || !trip.simulating || progress == null) return;
            simAlong = Math.min(progress.length(), simAlong + trip.profile.simSpeed * simFactor);
            simLateral = Math.max(-6, Math.min(6, simLateral * 0.7 + random.nextGaussian() * 2.0));
            double[] point = progress.pointAt(simAlong, simLateral);
            onFix(point[0], point[1], 6f, point[2], true);
            if (trip.active && trip.simulating) handler.postDelayed(this, 1000);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        store = new TripStore(this);
        locations = (LocationManager) getSystemService(LOCATION_SERVICE);
        notifications = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        createChannels();
        IntentFilter screen = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenReceiver, screen, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screenReceiver, screen);
        screenReceiverOn = true;
        PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bandnav:trip");
        wakeLock.setReferenceCounted(false);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_RESUME : intent.getAction();
        if (!enterForeground()) return START_NOT_STICKY;
        if (ACTION_STOP.equals(action)) {
            stopTrip();
            return START_NOT_STICKY;
        }
        if (ACTION_START.equals(action) && intent != null) {
            begin(
                    intent.getStringExtra("destination"),
                    intent.getDoubleExtra("lat", 0),
                    intent.getDoubleExtra("lon", 0),
                    Profile.from(intent.getStringExtra(EXTRA_PROFILE)),
                    intent.getBooleanExtra(EXTRA_MUTE, false));
            return START_STICKY;
        }
        if (ACTION_SIMULATE.equals(action)) {
            if (!trip.active) restore(true);
            if (trip.active) {
                if (intent != null && intent.getBooleanExtra(EXTRA_MUTE, false)) bandMuted = true;
                startSimulation(intent == null ? 1 : intent.getDoubleExtra(EXTRA_FACTOR, 1));
            }
            return START_STICKY;
        }
        boolean manual = intent != null && intent.getBooleanExtra(EXTRA_MANUAL, false);
        if (!trip.active) restore(manual);
        else publish();
        return START_STICKY;
    }

    private boolean enterForeground() {
        try {
            Notification note = ongoing(currentTitle(), currentText());
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTE_ID, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            } else {
                startForeground(NOTE_ID, note);
            }
            return true;
        } catch (Exception error) {
            Log.w(TAG, "startForeground failed", error);
            TripStore.Trip saved = store.load();
            if (saved.active) BootReceiver.remind(this, saved.destination);
            stopSelf();
            return false;
        }
    }

    private void begin(String destination, double lat, double lon, Profile profile, boolean mute) {
        generation++;
        calculating = false;
        routeFailures = 0;
        handler.removeCallbacks(simulate);
        cancelTurns();
        long now = System.currentTimeMillis();
        trip = new TripStore.Trip();
        trip.active = true;
        trip.profile = profile;
        trip.destination = destination == null || destination.isEmpty() ? "Destination" : destination;
        trip.destLat = lat;
        trip.destLon = lon;
        trip.startedAt = now;
        trip.updatedAt = now;
        bandMuted = mute;
        Log.i(TAG, "start " + profile.id + (mute ? " muted" : ""));
        clearRoute();
        planner = new BandPlanner(profile);
        store.saveProgress(trip);
        status = "Finding location · " + profile.label;
        arrow = "·";
        distanceText = "";
        tripText = "";
        instruction = "Calculating the route to " + trip.destination;
        publish();
        requestLocation();
        Location last = freshKnown();
        if (last == null) last = anyKnown();
        if (last != null) {
            if (System.currentTimeMillis() - last.getTime() > 90000) {
                status = "Using the last position until GPS arrives";
            }
            onFix(last.getLatitude(), last.getLongitude(),
                    last.hasAccuracy() ? last.getAccuracy() : 60f, Double.NaN, false);
        } else {
            final long gen = generation;
            handler.postDelayed(() -> {
                if (gen == generation && trip.active && progress == null && lastFixAt == 0) {
                    status = "No location yet. Turn on location and wait outdoors.";
                    publish();
                }
            }, 8000);
        }
        holdWake();
        handler.removeCallbacks(watch);
        handler.post(watch);
    }

    private void restore(boolean manual) {
        TripStore.Trip saved = store.load();
        long now = System.currentTimeMillis();
        if (!saved.active || (!manual && saved.expired(now))) {
            Log.i(TAG, saved.active ? "saved trip expired, not resuming" : "no saved trip");
            quietStop();
            return;
        }
        generation++;
        calculating = false;
        routeFailures = 0;
        trip = saved;
        trip.updatedAt = now;
        planner = new BandPlanner(trip.profile);
        clearRoute();
        if (!trip.line.isEmpty()) setRoute(trip.progress);
        status = progress == null ? "Route restored, still calculating" : "Route restored";
        store.saveProgress(trip);
        requestLocation();
        holdWake();
        handler.removeCallbacks(watch);
        handler.post(watch);
        if (trip.simulating && progress != null) {
            startSimulation(1);
        } else if (trip.lastLat != 0 || trip.lastLon != 0) {
            trip.simulating = false;
            onFix(trip.lastLat, trip.lastLon, 30f, Double.NaN, false);
        } else {
            trip.simulating = false;
            Location last = freshKnown();
            if (last != null) onFix(last.getLatitude(), last.getLongitude(), last.getAccuracy(), Double.NaN, false);
            else publish();
        }
    }

    private void calculate(final double lat, final double lon) {
        if (calculating || !trip.active) return;
        calculating = true;
        lastRerouteAt = System.currentTimeMillis();
        status = progress == null ? "Calculating route · " + trip.profile.label : "Recalculating route · " + trip.profile.label;
        publish();
        final long gen = generation;
        final Profile profile = trip.profile;
        final double destLat = trip.destLat;
        final double destLon = trip.destLon;
        new Thread(() -> {
            try {
                RouteClient.Route route = client.route(profile, lat, lon, destLat, destLon);
                handler.post(() -> {
                    if (gen != generation || !trip.active) return;
                    calculating = false;
                    applyRoute(route);
                });
            } catch (Exception error) {
                Log.w(TAG, "route failed: " + error);
                handler.post(() -> {
                    if (gen != generation || !trip.active) return;
                    calculating = false;
                    routeFailures++;
                    status = "Could not calculate the route: " + error.getMessage();
                    if (progress == null) {
                        instruction = "Retrying. Check the connection if this continues.";
                        band(planner.onRouteFailed());
                    }
                    publish();
                });
            }
        }).start();
    }

    private void applyRoute(RouteClient.Route route) {
        routeFailures = 0;
        trip.line.clear();
        trip.line.addAll(route.line);
        trip.steps.clear();
        trip.steps.addAll(route.steps);
        trip.routeDistance = route.distance;
        trip.routeDuration = route.duration;
        trip.routeSource = route.source;
        trip.routeId = System.currentTimeMillis();
        trip.progress = 0;
        setRoute(0);
        offRouteSince = 0;
        planner.newRoute();
        store.saveRoute(trip);
        store.saveProgress(trip);
        lastSaveAt = System.currentTimeMillis();
        Log.i(TAG, "route " + route.source + " " + trip.profile.id + " " + Math.round(route.distance) + " m, "
                + Math.round(route.duration) + " s, " + marks.size() + " alerts");
        status = (trip.simulating ? "Preview" : "Navigating") + " · " + trip.profile.label + " · " + route.source;
        if (trip.lastLat != 0 || trip.lastLon != 0) onFix(trip.lastLat, trip.lastLon, 20f, Double.NaN, trip.simulating);
        else publish();
    }

    private void clearRoute() {
        progress = null;
        marks.clear();
        markAlong = new double[0];
        guideIndex = -1;
        lastMatchAt = 0;
        offRouteSince = 0;
    }

    private void setRoute(double startProgress) {
        progress = new RouteProgress(trip.line);
        progress.setProgress(startProgress);
        List<double[]> points = new ArrayList<>();
        int[] hints = new int[trip.steps.size()];
        for (int i = 0; i < trip.steps.size(); i++) {
            Step step = trip.steps.get(i);
            points.add(new double[] { step.lat, step.lon });
            hints[i] = step.shapeIndex;
        }
        double[] along = progress.locate(points, hints);
        marks.clear();
        List<Double> kept = new ArrayList<>();
        for (int i = 0; i < trip.steps.size(); i++) {
            Step step = trip.steps.get(i);
            boolean last = i == trip.steps.size() - 1;
            if (ManeuverText.silent(step) && !last) continue;
            marks.add(step);
            kept.add(last ? progress.length() : along[i]);
        }
        markAlong = new double[kept.size()];
        for (int i = 0; i < kept.size(); i++) markAlong[i] = kept.get(i);
        guideIndex = -1;
        lastMatchAt = 0;
    }

    private void startSimulation(double factor) {
        if (progress == null) {
            status = "Wait for the route to finish calculating";
            publish();
            return;
        }
        trip.simulating = true;
        simFactor = Math.max(1, Math.min(20, factor));
        simAlong = progress.progress();
        simLateral = 0;
        offRouteSince = 0;
        status = "Preview · " + trip.profile.label + (simFactor > 1 ? " · x" + Math.round(simFactor) : "");
        store.saveProgress(trip);
        handler.removeCallbacks(simulate);
        handler.post(simulate);
    }

    @Override
    public void onLocationChanged(Location location) {
        if (!trip.active || trip.simulating || location == null) return;
        long now = System.currentTimeMillis();
        boolean gps = LocationManager.GPS_PROVIDER.equals(location.getProvider());
        if (gps) lastGpsAt = now;
        else if (now - lastGpsAt < GPS_PREFERRED_MS) return;
        float accuracy = location.hasAccuracy() ? location.getAccuracy() : 80f;
        if (accuracy > 150f && lastFixAt > 0 && now - lastFixAt < 15000) {
            status = "GPS is imprecise (" + Math.round(accuracy) + " m). Keeping the last good fix.";
            publish();
            return;
        }
        double heading = location.hasBearing() && location.hasSpeed() && location.getSpeed() > 1.5f
                ? location.getBearing() : Double.NaN;
        planner.onGpsBack();
        onFix(location.getLatitude(), location.getLongitude(), accuracy, heading, false);
    }

    private void onFix(double lat, double lon, float accuracy, double heading, boolean simulated) {
        long now = System.currentTimeMillis();
        lastFixAt = now;
        trip.lastLat = lat;
        trip.lastLon = lon;
        trip.updatedAt = now;
        if (progress == null || marks.isEmpty()) {
            if (!calculating && (routeFailures == 0 || now - lastRerouteAt > REROUTE_GAP_MS)) calculate(lat, lon);
            maybeSave(false);
            publish();
            return;
        }
        Profile profile = trip.profile;
        double seconds = lastMatchAt == 0 ? 2 : (now - lastMatchAt) / 1000.0;
        lastMatchAt = now;
        double ahead = 150 + profile.simSpeed * 3 * Math.max(2, seconds) * (simulated ? simFactor : 1);
        RouteProgress.Match match = progress.match(lat, lon, 40, ahead, heading);
        double limit = Math.max(profile.offRouteMeters, accuracy + 20);
        if (!simulated && match.lateral > limit) {
            if (offRouteSince == 0) offRouteSince = now;
            status = "Off route (" + Math.round(Math.min(match.lateral, 9999)) + " m)";
            if (now - offRouteSince > profile.offRouteSeconds * 1000L
                    && now - lastRerouteAt > REROUTE_GAP_MS && !calculating) {
                band(planner.onOffRoute());
                calculate(lat, lon);
            }
            maybeSave(false);
            publish();
            return;
        }
        offRouteSince = 0;
        progress.advanceTo(match.along);
        trip.progress = progress.progress();
        if (simulated) {
            status = "Preview · " + profile.label + (simFactor > 1 ? " · x" + Math.round(simFactor) : "");
        } else {
            status = "Navigating · " + profile.label + (accuracy > 30f ? " · GPS " + Math.round(accuracy) + " m" : "");
        }
        guide(lat, lon);
    }

    private void guide(double lat, double lon) {
        Profile profile = trip.profile;
        double along = progress.progress();
        double remaining = Math.max(0, progress.length() - along);
        double destGap = Geo.meters(lat, lon, trip.destLat, trip.destLon);
        if (remaining <= profile.arriveMeters
                || (destGap <= profile.arriveMeters && remaining <= 4 * profile.arriveMeters + 50)) {
            arrive();
            return;
        }
        int index = -1;
        for (int i = 0; i < markAlong.length; i++) {
            if (markAlong[i] - along > 3) {
                index = i;
                break;
            }
        }
        if (index < 0) {
            arrive();
            return;
        }
        Step next = marks.get(index);
        double toNext = markAlong[index] - along;
        Step after = index + 1 < marks.size() ? marks.get(index + 1) : null;
        double afterGap = after == null ? Double.MAX_VALUE : markAlong[index + 1] - markAlong[index];
        int minutes = minutes(remaining);
        arrow = ManeuverText.arrow(next);
        distanceText = ManeuverText.distance(toNext);
        instruction = ManeuverText.phrase(next);
        tripText = ManeuverText.distance(remaining) + " left · " + minutes + " min · " + trip.destination;
        guideIndex = index;
        guideToNext = toNext;
        guideAfterGap = afterGap;
        guideRemaining = remaining;
        guideMinutes = minutes;
        band(planner.onGuidance(index, next, toNext, after, afterGap, remaining, minutes));
        maybeSave(false);
        publish();
    }

    private int minutes(double remaining) {
        double seconds;
        if (trip.routeDuration > 0 && trip.routeDistance > 0) {
            seconds = trip.routeDuration * remaining / trip.routeDistance;
        } else {
            seconds = remaining / trip.profile.fallbackSpeed;
        }
        return Math.max(1, (int) Math.round(seconds / 60.0));
    }

    private void arrive() {
        generation++;
        calculating = false;
        band(planner.onArrive(trip.destination));
        arrow = "■";
        distanceText = "";
        instruction = "You have arrived at " + trip.destination;
        tripText = "";
        status = "Arrived";
        trip.active = false;
        trip.simulating = false;
        store.clear();
        clearRoute();
        broadcastState();
        shutdown();
    }

    private void stopTrip() {
        generation++;
        calculating = false;
        trip.active = false;
        trip.simulating = false;
        store.clear();
        clearRoute();
        cancelTurns();
        status = "Route ended";
        instruction = "Search for a destination";
        arrow = "·";
        distanceText = "";
        tripText = "";
        broadcastState();
        shutdown();
    }

    /** Stops without posting anything: used when there is nothing to resume. */
    private void quietStop() {
        trip = new TripStore.Trip();
        status = "Ready";
        instruction = "Search for a destination";
        broadcastState();
        shutdown();
    }

    private void shutdown() {
        stopLocation();
        handler.removeCallbacks(watch);
        handler.removeCallbacks(simulate);
        releaseWake();
        stopForeground(STOP_FOREGROUND_REMOVE);
        notifications.cancel(NOTE_ID);
        stopSelf();
    }

    private void requestLocation() {
        try {
            locations.removeUpdates(this);
            locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this);
            locations.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 3000, 0, this);
        } catch (SecurityException error) {
            status = "Location permission is missing";
            publish();
        } catch (Exception error) {
            status = "Could not read location";
            publish();
        }
    }

    private Location freshKnown() {
        Location best = anyKnown();
        if (best == null) return null;
        long age = System.currentTimeMillis() - best.getTime();
        return age > 90000 || age < -5000 ? null : best;
    }

    private Location anyKnown() {
        try {
            Location gps = locations.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            Location network = locations.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
            Location best = gps == null ? network : network == null ? gps
                    : gps.getTime() >= network.getTime() ? gps : network;
            if (best == null || (best.getLatitude() == 0 && best.getLongitude() == 0)) return null;
            return best;
        } catch (SecurityException error) {
            return null;
        }
    }

    private void stopLocation() {
        try {
            locations.removeUpdates(this);
        } catch (Exception ignored) {
        }
    }

    private void maybeSave(boolean force) {
        if (!trip.active) return;
        long now = System.currentTimeMillis();
        if (!force && now - lastSaveAt < 10000) return;
        lastSaveAt = now;
        store.saveProgress(trip);
    }

    private void holdWake() {
        if (wakeLock != null && !wakeLock.isHeld()) wakeLock.acquire(30 * 60 * 1000L);
    }

    private void releaseWake() {
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
    }

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!trip.active || guideIndex < 0 || guideIndex >= marks.size()) return;
            if (System.currentTimeMillis() - lastBandAt < 3000) return;
            Step next = marks.get(guideIndex);
            Step after = guideIndex + 1 < marks.size() ? marks.get(guideIndex + 1) : null;
            band(planner.repeat(next, guideToNext, after, guideAfterGap, guideRemaining, guideMinutes));
        }
    };

    private String currentTitle() {
        return distanceText.isEmpty() ? "Ruta" : distanceText + "  " + arrow;
    }

    private String currentText() {
        return instruction.isEmpty() ? status : instruction;
    }

    /** Updates the permanent notification (only while a trip is active) and the screen. */
    private void publish() {
        if (trip.active) {
            String title = currentTitle();
            String text = currentText();
            long now = System.currentTimeMillis();
            boolean changed = !title.equals(lastNoteTitle) || !text.equals(lastNoteText);
            if (changed || now - lastNoteAt > 4000) {
                lastNoteAt = now;
                lastNoteTitle = title;
                lastNoteText = text;
                notifications.notify(NOTE_ID, ongoing(title, text));
            }
        }
        broadcastState();
    }

    private void broadcastState() {
        Intent update = new Intent(ACTION_UPDATE);
        update.setPackage(getPackageName());
        update.putExtra("status", status);
        update.putExtra("arrow", arrow);
        update.putExtra("distance", distanceText);
        update.putExtra("instruction", instruction);
        update.putExtra("trip", tripText);
        update.putExtra("active", trip.active);
        sendBroadcast(update);
    }

    /** Sends a turn alert. Alternates two ids so a companion app always sees a new notification. */
    private void band(BandPlanner.Message message) {
        if (message == null) return;
        Log.i(TAG, "band " + message.kind + (bandMuted ? " (muted)" : "") + ": "
                + message.title + " | " + message.text.replace('\n', '/'));
        lastBandAt = System.currentTimeMillis();
        if (bandMuted) return;
        int id = TURN_IDS[turnSlot];
        int old = TURN_IDS[1 - turnSlot];
        turnSlot = 1 - turnSlot;
        notifications.notify(id, turnNotification(message.title, message.text));
        notifications.cancel(old);
    }

    private void cancelTurns() {
        for (int id : TURN_IDS) notifications.cancel(id);
    }

    private Notification ongoing(String title, String text) {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent content = PendingIntent.getActivity(
                this, 0, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent stop = new Intent(this, NavService.class);
        stop.setAction(ACTION_STOP);
        PendingIntent stopIntent = PendingIntent.getForegroundService(
                this, 1, stop, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String body = text;
        if (!tripText.isEmpty()) body += "\n" + tripText;
        return new Notification.Builder(this, CHANNEL)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(body + "\n" + status))
                .setSmallIcon(android.R.drawable.ic_menu_directions)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setContentIntent(content)
                .setCategory(Notification.CATEGORY_NAVIGATION)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(new Notification.Action.Builder(null, "End", stopIntent).build())
                .build();
    }

    private Notification turnNotification(String title, String text) {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent content = PendingIntent.getActivity(
                this, 2, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, TURN_CHANNEL)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setSmallIcon(android.R.drawable.ic_menu_directions)
                .setAutoCancel(true)
                .setWhen(System.currentTimeMillis())
                .setContentIntent(content)
                .setCategory(Notification.CATEGORY_NAVIGATION)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .build();
    }

    private void createChannels() {
        NotificationChannel ongoing = new NotificationChannel(
                CHANNEL, "Navigation in progress", NotificationManager.IMPORTANCE_LOW);
        ongoing.setDescription("Distance and next turn on the phone. This ongoing notification stays on the phone.");
        ongoing.setShowBadge(false);
        notifications.createNotificationChannel(ongoing);
        NotificationChannel turn = new NotificationChannel(
                TURN_CHANNEL, "Turn alerts", NotificationManager.IMPORTANCE_HIGH);
        turn.setDescription("Next turn, approach, reroute and arrival. A connected band or watch can show these alerts.");
        turn.enableVibration(true);
        notifications.createNotificationChannel(turn);
    }

    @Override
    public void onDestroy() {
        if (trip.active) store.saveProgress(trip);
        stopLocation();
        handler.removeCallbacks(watch);
        handler.removeCallbacks(simulate);
        releaseWake();
        if (screenReceiverOn) {
            try { unregisterReceiver(screenReceiver); } catch (Exception ignored) {}
            screenReceiverOn = false;
        }
        super.onDestroy();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        if (trip.active) store.saveProgress(trip);
        super.onTaskRemoved(rootIntent);
    }

    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public void onProviderEnabled(String provider) {}
    @Override public void onProviderDisabled(String provider) {
        if (LocationManager.GPS_PROVIDER.equals(provider)) {
            status = "GPS is off. Continuing with network location if available.";
            publish();
        }
    }
}
