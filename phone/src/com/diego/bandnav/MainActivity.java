package com.diego.bandnav;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

public class MainActivity extends Activity {
    private static final String PREFS = "bici";
    private static final String PREF_PROFILE = "profile";

    private TextView status;
    private TextView arrow;
    private TextView distance;
    private TextView instruction;
    private TextView trip;
    private EditText query;
    private LinearLayout results;
    private LinearLayout modes;
    private Button foot;
    private Button bike;
    private Button car;
    private Button resume;
    private Button simulate;
    private Button stop;
    private Profile profile = Profile.BIKE;
    private final RouteClient client = new RouteClient();

    private final BroadcastReceiver updates = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            show(
                    intent.getStringExtra("status"),
                    intent.getStringExtra("arrow"),
                    intent.getStringExtra("distance"),
                    intent.getStringExtra("instruction"),
                    intent.getStringExtra("trip"),
                    intent.getBooleanExtra("active", false));
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        status = findViewById(R.id.status);
        arrow = findViewById(R.id.arrow);
        distance = findViewById(R.id.distance);
        instruction = findViewById(R.id.instruction);
        trip = findViewById(R.id.trip);
        query = findViewById(R.id.query);
        results = findViewById(R.id.results);
        modes = findViewById(R.id.modes);
        foot = findViewById(R.id.mode_foot);
        bike = findViewById(R.id.mode_bike);
        car = findViewById(R.id.mode_car);
        resume = findViewById(R.id.resume);
        simulate = findViewById(R.id.simulate);
        stop = findViewById(R.id.stop);

        profile = Profile.from(getSharedPreferences(PREFS, MODE_PRIVATE).getString(PREF_PROFILE, "bike"));
        foot.setOnClickListener(v -> chooseProfile(Profile.FOOT));
        bike.setOnClickListener(v -> chooseProfile(Profile.BIKE));
        car.setOnClickListener(v -> chooseProfile(Profile.CAR));
        paintModes();

        findViewById(R.id.search).setOnClickListener(v -> search());
        query.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_SEARCH) {
                search();
                return true;
            }
            return false;
        });
        resume.setOnClickListener(v -> {
            Intent intent = new Intent(this, NavService.class);
            intent.setAction(NavService.ACTION_RESUME);
            intent.putExtra(NavService.EXTRA_MANUAL, true);
            startForegroundService(intent);
            resume.setVisibility(View.GONE);
        });
        simulate.setOnClickListener(v -> send(NavService.ACTION_SIMULATE));
        stop.setOnClickListener(v -> send(NavService.ACTION_STOP));
        askPermissions();
        askBattery();
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter filter = new IntentFilter(NavService.ACTION_UPDATE);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(updates, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(updates, filter);
        refreshSaved();
        warmLocation();
    }

    @Override
    protected void onPause() {
        unregisterReceiver(updates);
        try {
            LocationManager manager = (LocationManager) getSystemService(LOCATION_SERVICE);
            manager.removeUpdates(warmup);
        } catch (Exception ignored) {
        }
        super.onPause();
    }

    private final LocationListener warmup = new LocationListener() {
        @Override public void onLocationChanged(Location location) {}
        @Override public void onProviderEnabled(String provider) {}
        @Override public void onProviderDisabled(String provider) {}
    };

    private void warmLocation() {
        if (!hasLocation()) return;
        try {
            LocationManager manager = (LocationManager) getSystemService(LOCATION_SERVICE);
            manager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 2000, 0, warmup);
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000, 0, warmup);
        } catch (Exception ignored) {
        }
    }

    private void chooseProfile(Profile chosen) {
        profile = chosen;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(PREF_PROFILE, chosen.id).apply();
        paintModes();
    }

    private void paintModes() {
        paint(foot, Profile.FOOT);
        paint(bike, Profile.BIKE);
        paint(car, Profile.CAR);
    }

    private void paint(Button button, Profile value) {
        boolean selected = value == profile;
        button.setText(selected ? "● " + value.label : value.label);
        button.setAlpha(selected ? 1f : 0.6f);
    }

    private void refreshSaved() {
        TripStore.Trip saved = new TripStore(this).load();
        if (!saved.active) {
            resume.setVisibility(View.GONE);
            return;
        }
        if (saved.expired(System.currentTimeMillis())) {
            status.setText("Saved route to " + saved.destination + " expired. Resume it or end it.");
            instruction.setText("");
            resume.setVisibility(View.VISIBLE);
            stop.setVisibility(View.VISIBLE);
            return;
        }
        resume.setVisibility(View.GONE);
        status.setText("Saved route to " + saved.destination);
        send(NavService.ACTION_RESUME);
    }

    private void search() {
        final String text = query.getText().toString().trim();
        if (text.isEmpty()) {
            status.setText("Enter a destination");
            return;
        }
        if (!hasLocation()) askPermissions();
        status.setText("Searching");
        results.removeAllViews();
        final Location here = hasLocation() ? lastKnown() : null;
        new Thread(() -> {
            try {
                List<RouteClient.Place> places = client.search(
                        text,
                        here == null ? null : here.getLatitude(),
                        here == null ? null : here.getLongitude());
                runOnUiThread(() -> showPlaces(places, here));
            } catch (Exception error) {
                runOnUiThread(() -> status.setText("Search failed: " + error.getMessage()));
            }
        }).start();
    }

    private void showPlaces(List<RouteClient.Place> places, Location here) {
        results.removeAllViews();
        if (places.isEmpty()) {
            status.setText("No place found");
            return;
        }
        status.setText("Choose a destination · " + profile.label);
        for (RouteClient.Place place : places) {
            Button button = new Button(this);
            String away = here == null ? ""
                    : " (" + ManeuverText.distance(Geo.meters(here.getLatitude(), here.getLongitude(), place.lat, place.lon)) + ")";
            button.setText(place.label + away);
            button.setOnClickListener(v -> startTrip(place));
            results.addView(button);
        }
    }

    private void startTrip(RouteClient.Place place) {
        results.removeAllViews();
        Intent intent = new Intent(this, NavService.class);
        intent.setAction(NavService.ACTION_START);
        intent.putExtra("destination", place.shortName);
        intent.putExtra("lat", place.lat);
        intent.putExtra("lon", place.lon);
        intent.putExtra(NavService.EXTRA_PROFILE, profile.id);
        startForegroundService(intent);
        show("Calculating route · " + profile.label, "·", "", "To " + place.shortName, "", true);
    }

    private void send(String action) {
        Intent intent = new Intent(this, NavService.class);
        intent.setAction(action);
        startForegroundService(intent);
    }

    private void show(String statusText, String arrowText, String distanceText,
                      String instructionText, String tripText, boolean active) {
        if (statusText != null) status.setText(statusText);
        if (arrowText != null) arrow.setText(arrowText);
        if (distanceText != null) distance.setText(distanceText);
        if (instructionText != null) instruction.setText(instructionText);
        if (tripText != null) trip.setText(tripText);
        stop.setVisibility(active ? View.VISIBLE : View.GONE);
        simulate.setVisibility(active ? View.VISIBLE : View.GONE);
        resume.setVisibility(View.GONE);
        int idle = active ? View.GONE : View.VISIBLE;
        query.setVisibility(idle);
        modes.setVisibility(idle);
        findViewById(R.id.search).setVisibility(idle);
    }

    private void askPermissions() {
        java.util.ArrayList<String> needed = new java.util.ArrayList<>();
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION);
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!needed.isEmpty()) requestPermissions(needed.toArray(new String[0]), 7);
    }

    private void askBattery() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        if (prefs.getBoolean("batteryAsked", false)) return;
        prefs.edit().putBoolean("batteryAsked", true).apply();
        PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
        if (power != null && power.isIgnoringBatteryOptimizations(getPackageName())) return;
        try {
            Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception ignored) {
        }
    }

    private boolean hasLocation() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private Location lastKnown() {
        try {
            LocationManager manager = (LocationManager) getSystemService(LOCATION_SERVICE);
            Location gps = manager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            Location network = manager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
            Location best = gps;
            if (best == null || (network != null && network.getTime() > best.getTime())) best = network;
            return best;
        } catch (SecurityException error) {
            return null;
        }
    }
}
