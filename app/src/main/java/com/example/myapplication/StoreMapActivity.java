package com.example.myapplication;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.format.DateFormat;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class StoreMapActivity extends AppCompatActivity {
    private static final int LOCATION_PERMISSION_REQUEST = 410;
    private static final String STORE_ADDRESS = "Carrera 18 #6a-15, Aguachica, Cesar, Colombia";
    private static final double STORE_LATITUDE = 8.307764;
    private static final double STORE_LONGITUDE = -73.616104;

    private final ExecutorService networkExecutor = Executors.newSingleThreadExecutor();
    private WebView webMap;
    private TextView distanceLabel;
    private TextView instructionTitle;
    private TextView instructionArrow;
    private TextView routeTime;
    private TextView tripDetails;
    private View bottomNavigation;
    private TextView walkSummary;
    private TextView driveSummary;
    private Button navigationButton;
    private LinearLayout walkCard;
    private LinearLayout driveCard;
    private LinearLayout speedPanel;
    private TextView currentSpeedLabel;
    private Location currentLocation;
    private final MapSpeedTracker speedTracker = new MapSpeedTracker();
    private final Runnable speedTimeout = this::showSpeedUnavailable;
    private boolean loadingPreviewRoutes;
    private String pendingMapScript;
    private boolean mapReady;
    private boolean navigationActive;
    private boolean startNavigationAfterPermission;
    private long lastRouteRequestTime;
    private boolean refreshingRoute;
    private LocationManager locationManager;
    private RouteInfo walkingRoute;
    private RouteInfo drivingRoute;
    private boolean walkingSelected;
    private final LocationListener locationListener = new LocationListener() {
        @Override
        public void onLocationChanged(@NonNull Location location) {
            currentLocation = location;
            updateCurrentLocationMarker(location);
            if (navigationActive) {
                if (lastRouteRequestTime == 0 && drivingRoute == null && walkingRoute == null) {
                    findStoreAndRoute();
                }
                updateCurrentSpeed(location);
                updateRoutePanel();
                maybeRefreshNavigationRoute(location);
            } else {
                if (drivingRoute == null && walkingRoute == null) findStoreAndRoute();
                if (locationManager != null) locationManager.removeUpdates(this);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.store_map);

        webMap = findViewById(R.id.web_map);
        webMap.setBackgroundColor(ContextCompat.getColor(this, R.color.map_background));
        distanceLabel = findViewById(R.id.tv_store_distance);
        instructionTitle = findViewById(R.id.tv_store_title);
        instructionArrow = findViewById(R.id.tv_route_arrow);
        routeTime = findViewById(R.id.tv_route_time);
        tripDetails = findViewById(R.id.tv_route_trip);
        bottomNavigation = findViewById(R.id.custom_bottom_nav);
        walkSummary = findViewById(R.id.tv_walk_summary);
        driveSummary = findViewById(R.id.tv_drive_summary);
        walkCard = findViewById(R.id.card_walk);
        driveCard = findViewById(R.id.card_drive);
        speedPanel = findViewById(R.id.speed_panel);
        currentSpeedLabel = findViewById(R.id.tv_current_speed);
        navigationButton = findViewById(R.id.btn_navigation);
        walkCard.setOnClickListener(v -> selectTravelMode(true));
        driveCard.setOnClickListener(v -> selectTravelMode(false));
        navigationButton.setOnClickListener(v -> {
            if (navigationActive) stopNavigation();
            else startNavigation();
        });
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (navigationActive) stopNavigation();
                else finish();
            }
        });
        selectTravelMode(false);
        WebSettings settings = webMap.getSettings();
        enableMapJavaScript(settings);
        settings.setDomStorageEnabled(true);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setUserAgentString("TechnoCatAndroid/1.0 (com.example.myapplication)");
        webMap.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                mapReady = true;
                webMap.evaluateJavascript("setTravelMode(" + walkingSelected + ");", null);
                webMap.evaluateJavascript("setNavigationActive(" + navigationActive + ");", null);
                if (currentLocation != null) updateCurrentLocationMarker(currentLocation);
                showPendingRoute();
            }
        });
        webMap.loadDataWithBaseURL("https://www.openstreetmap.org/", mapHtml(), "text/html", "UTF-8", null);

        BottomNavBarHelper.setup(this, BottomNavBarHelper.Tab.MAP);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        requestUserLocation();
    }

    @Override
    protected void onResume() {
        super.onResume();
        BottomNavBarHelper.setup(this, BottomNavBarHelper.Tab.MAP);
    }

    private void requestUserLocation() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED
                && ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
            }, LOCATION_PERMISSION_REQUEST);
            distanceLabel.setText(R.string.store_map_location_needed);
            return;
        }

        locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
        try {
            Location best = null;
            boolean hasFineLocation = ContextCompat.checkSelfPermission(this,
                    Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
            for (String provider : locationManager.getProviders(true)) {
                if (LocationManager.GPS_PROVIDER.equals(provider) && !hasFineLocation) continue;
                Location candidate = locationManager.getLastKnownLocation(provider);
                if (candidate != null && (best == null || candidate.getTime() > best.getTime())) best = candidate;
            }
            if (best != null) {
                currentLocation = best;
                updateCurrentLocationMarker(best);
                findStoreAndRoute();
            } else {
                distanceLabel.setText(R.string.store_map_waiting_location);
                boolean listening = false;
                for (String provider : locationManager.getProviders(true)) {
                    if (LocationManager.GPS_PROVIDER.equals(provider) && !hasFineLocation) continue;
                    locationManager.requestLocationUpdates(provider, 1000, 0, locationListener);
                    listening = true;
                }
                if (!listening) distanceLabel.setText(R.string.store_map_enable_location);
            }
        } catch (SecurityException | IllegalArgumentException e) {
            distanceLabel.setText(R.string.store_map_location_failed);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LOCATION_PERMISSION_REQUEST) {
            boolean granted = false;
            for (int result : grantResults) granted |= result == PackageManager.PERMISSION_GRANTED;
            if (granted) {
                requestUserLocation();
                if (startNavigationAfterPermission) {
                    startNavigationAfterPermission = false;
                    startNavigation();
                }
            } else {
                startNavigationAfterPermission = false;
                distanceLabel.setText(R.string.store_map_grant_permission);
            }
        }
    }

    private void findStoreAndRoute() {
        if (currentLocation == null || loadingPreviewRoutes) return;
        loadingPreviewRoutes = true;
        final double startLat = currentLocation.getLatitude();
        final double startLon = currentLocation.getLongitude();
        lastRouteRequestTime = System.currentTimeMillis();
        runOnUiThread(() -> distanceLabel.setText(R.string.store_map_searching_store));

        networkExecutor.execute(() -> {
            try {
                final double storeLat = STORE_LATITUDE;
                final double storeLon = STORE_LONGITUDE;
                runOnUiThread(() -> {
                    if (!navigationActive) distanceLabel.setText(
                            getString(R.string.store_map_store_label, STORE_ADDRESS));
                });

                try {
                    RouteInfo route = requestRoute(startLat, startLon, storeLat, storeLon, false);
                    runOnUiThread(() -> {
                        if (isDestroyed()) return;
                        drivingRoute = route;
                        driveSummary.setText(route.summary());
                        if (!walkingSelected) showSelectedRoute();
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> driveSummary.setText(R.string.store_map_route_unavailable));
                }

                Thread.sleep(1100L);
                try {
                    RouteInfo route = requestRoute(startLat, startLon, storeLat, storeLon, true);
                    runOnUiThread(() -> {
                        if (isDestroyed()) return;
                        walkingRoute = route;
                        walkSummary.setText(route.summary());
                        if (walkingSelected) showSelectedRoute();
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> walkSummary.setText(R.string.store_map_route_unavailable));
                }
            } catch (Exception e) {
                runOnUiThread(() -> distanceLabel.setText(R.string.store_map_route_error));
            } finally {
                runOnUiThread(() -> loadingPreviewRoutes = false);
            }
        });
    }

    private RouteInfo requestRoute(double startLat, double startLon, double destLat,
                                   double destLon, boolean walking) throws Exception {
        String server = walking ? "routed-foot" : "routed-car";
        String routeUrl = String.format(Locale.US,
                "https://routing.openstreetmap.de/%s/route/v1/driving/%.6f,%.6f;%.6f,%.6f?overview=full&geometries=geojson&steps=true",
                server, startLon, startLat, destLon, destLat);
        JSONObject routeRoot = new JSONObject(httpGet(routeUrl));
        JSONArray routes = routeRoot.optJSONArray("routes");
        if (routes == null || routes.length() == 0) throw new Exception("No se encontró la ruta.");
        JSONObject route = routes.getJSONObject(0);
        return new RouteInfo(route.getDouble("distance"), route.getDouble("duration"),
                route.getJSONObject("geometry").getJSONArray("coordinates"), startLat, startLon, destLat, destLon,
                route.optJSONArray("legs"));
    }

    private void selectTravelMode(boolean walking) {
        if (walking != walkingSelected) resetSpeed();
        walkingSelected = walking;
        styleModeCard(walkCard, walking);
        styleModeCard(driveCard, !walking);
        if (mapReady) webMap.evaluateJavascript("setTravelMode(" + walking + ");", null);
        showSelectedRoute();
        if (navigationActive && currentLocation != null) {
            lastRouteRequestTime = 0L;
            maybeRefreshNavigationRoute(currentLocation);
        }
    }

    private void styleModeCard(LinearLayout card, boolean selected) {
        card.setSelected(selected);
        card.setBackgroundResource(selected ? R.drawable.bg_map_selected : android.R.color.transparent);
        int color = ContextCompat.getColor(this, selected ? android.R.color.white : R.color.map_text_secondary);
        for (int i = 0; i < card.getChildCount(); i++) {
            View child = card.getChildAt(i);
            if (child instanceof TextView) ((TextView) child).setTextColor(color);
        }
    }

    private void showSelectedRoute() {
        updateRoutePanel();
        RouteInfo route = walkingSelected ? walkingRoute : drivingRoute;
        if (route == null) {
            pendingMapScript = "clearRoute();";
            showPendingRoute();
            return;
        }
        pendingMapScript = String.format(Locale.US,
                "showRoute(%f,%f,%f,%f,%s);", route.startLat, route.startLon,
                route.destLat, route.destLon, route.coordinates.toString());
        showPendingRoute();
    }

    private void startNavigation() {
        boolean hasLocationPermission = ContextCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        if (!hasLocationPermission) {
            startNavigationAfterPermission = true;
            ActivityCompat.requestPermissions(this, new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
            }, LOCATION_PERMISSION_REQUEST);
            distanceLabel.setText(R.string.store_map_navigation_permission);
            return;
        }

        locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (locationManager == null) {
            distanceLabel.setText(R.string.store_map_navigation_location_unavailable);
            return;
        }

        try {
            locationManager.removeUpdates(locationListener);
            boolean hasFineLocation = ContextCompat.checkSelfPermission(this,
                    Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
            boolean listening = false;
            for (String provider : locationManager.getProviders(true)) {
                if (LocationManager.GPS_PROVIDER.equals(provider) && !hasFineLocation) continue;
                locationManager.requestLocationUpdates(provider, 500, 0, locationListener);
                listening = true;
            }
            if (!listening) {
                distanceLabel.setText(R.string.store_map_enable_location);
                return;
            }

            navigationActive = true;
            navigationButton.setText(R.string.store_map_stop_navigation);
            updateNavigationButtonColor(true);
            speedPanel.setVisibility(View.VISIBLE);
            bottomNavigation.setVisibility(View.GONE);
            resetSpeed();
            updateRoutePanel();
            if (mapReady) webMap.evaluateJavascript("setNavigationActive(true);", null);
            if (currentLocation != null) {
                updateCurrentLocationMarker(currentLocation);
                maybeRefreshNavigationRoute(currentLocation);
            }
        } catch (SecurityException | IllegalArgumentException e) {
            navigationActive = false;
            locationManager.removeUpdates(locationListener);
            navigationButton.setText(R.string.store_map_start_navigation);
            updateNavigationButtonColor(false);
            speedPanel.setVisibility(View.GONE);
            distanceLabel.setText(R.string.store_map_navigation_location_unavailable);
        }
    }

    private void stopNavigation() {
        navigationActive = false;
        startNavigationAfterPermission = false;
        resetSpeed();
        if (locationManager != null) locationManager.removeUpdates(locationListener);
        if (navigationButton != null) {
            navigationButton.setText(R.string.store_map_start_navigation);
            updateNavigationButtonColor(false);
        }
        if (speedPanel != null) speedPanel.setVisibility(View.GONE);
        bottomNavigation.setVisibility(View.VISIBLE);
        if (mapReady) webMap.evaluateJavascript("setNavigationActive(false);", null);
        distanceLabel.setText(getString(R.string.store_map_store_label, STORE_ADDRESS));
        updateRoutePanel();
    }

    private void updateNavigationButtonColor(boolean navigating) {
        if (navigationButton == null) return;
        int color = navigating ? 0xffff786b : 0xff265be2;
        navigationButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color));
        navigationButton.setTextColor(navigating ? 0xff321511 : android.graphics.Color.WHITE);
    }

    private void resetSpeed() {
        speedTracker.reset();
        showSpeedUnavailable();
    }

    private void showSpeedUnavailable() {
        currentSpeedLabel.removeCallbacks(speedTimeout);
        currentSpeedLabel.setText(R.string.store_map_speed_waiting);
        currentSpeedLabel.setContentDescription(getString(R.string.store_map_speed_acquiring));
    }

    private void updateCurrentSpeed(Location location) {
        long now = SystemClock.elapsedRealtimeNanos();
        float speed = speedTracker.update(location, now, walkingSelected);
        if (!Float.isFinite(speed)) return;
        int kmh = Math.round(speed * 3.6f);
        currentSpeedLabel.setText(getString(R.string.store_map_speed_value, kmh));
        currentSpeedLabel.setContentDescription(getString(R.string.store_map_speed_accessible, kmh));
        currentSpeedLabel.removeCallbacks(speedTimeout);
        long ageMs = (now - location.getElapsedRealtimeNanos()) / 1_000_000L;
        currentSpeedLabel.postDelayed(speedTimeout, MapSpeedTracker.MAX_AGE_MS - ageMs);
    }

    private void updateCurrentLocationMarker(Location location) {
        if (webMap == null || !mapReady || location == null) return;
        String script = String.format(Locale.US, "updateUserLocation(%.6f,%.6f,%s);",
                location.getLatitude(), location.getLongitude(), location.hasBearing()
                        && location.hasSpeed() && location.getSpeed() > 1f
                        ? String.format(Locale.US, "%.1f", location.getBearing()) : "null");
        webMap.evaluateJavascript(script, null);
    }

    private void maybeRefreshNavigationRoute(Location location) {
        if (!navigationActive || location == null || loadingPreviewRoutes || refreshingRoute) return;
        long now = System.currentTimeMillis();
        RouteInfo selectedRoute = walkingSelected ? walkingRoute : drivingRoute;
        if (selectedRoute != null && selectedRoute.progress(location) >= 0) return;
        if (now - lastRouteRequestTime < 20000L) return;

        Location routeOrigin = new Location(location);
        lastRouteRequestTime = now;
        refreshingRoute = true;
        boolean walking = walkingSelected;
        networkExecutor.execute(() -> {
            try {
                RouteInfo route = requestRoute(routeOrigin.getLatitude(), routeOrigin.getLongitude(),
                        STORE_LATITUDE, STORE_LONGITUDE, walking);
                runOnUiThread(() -> {
                    if (!navigationActive || isFinishing() || isDestroyed()) return;
                    if (walking) walkingRoute = route;
                    else drivingRoute = route;
                    if (walking) walkSummary.setText(route.summary());
                    else driveSummary.setText(route.summary());
                    if (walking == walkingSelected) showSelectedRoute();
                    if (currentLocation != null) updateCurrentLocationMarker(currentLocation);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (navigationActive && walking == walkingSelected && !isFinishing() && !isDestroyed()) {
                        distanceLabel.setText(R.string.store_map_route_error);
                    }
                });
            } finally {
                runOnUiThread(() -> refreshingRoute = false);
            }
        });
    }

    private void updateRoutePanel() {
        RouteInfo route = walkingSelected ? walkingRoute : drivingRoute;
        double progress = navigationActive && route != null && currentLocation != null
                ? route.progress(currentLocation) : 0;
        if (route == null || progress < 0) {
            routeTime.setText(R.string.store_map_calculating);
            tripDetails.setText(R.string.store_map_waiting_route);
            if (navigationActive) {
                instructionArrow.setText("\u2191");
                instructionTitle.setText(R.string.store_map_title);
                distanceLabel.setText(R.string.store_map_waiting_route);
            }
            return;
        }

        double remaining = Math.max(0, route.distanceMeters - progress);
        double seconds = route.distanceMeters > 0
                ? route.durationSeconds * remaining / route.distanceMeters : 0;
        routeTime.setText(RouteInfo.formatTime(seconds));
        String arrival = DateFormat.getTimeFormat(this)
                .format(new java.util.Date(System.currentTimeMillis() + Math.round(seconds * 1000)));
        tripDetails.setText(getString(R.string.store_map_trip_details, formatDistance(remaining), arrival));
        if (!navigationActive) {
            instructionTitle.setText(R.string.store_map_title);
            instructionArrow.setText("\u2191");
            return;
        }
        if (remaining <= 15 && route.isAtDestination(currentLocation)) {
            instructionArrow.setText("\u2713");
            instructionTitle.setText(R.string.store_map_arrival);
            distanceLabel.setText(R.string.store_map_store_name);
            return;
        }
        for (Maneuver next : route.maneuvers) {
            if (next.atMeters + 6 < progress) continue;
            instructionTitle.setText(formatDistance(Math.max(0, next.atMeters - progress)));
            instructionArrow.setText(next.arrow());
            String instruction = getString(next.instruction());
            if (!next.road.isEmpty() && !"arrive".equals(next.type)) {
                instruction = getString(R.string.store_map_maneuver_road, instruction, next.road);
            }
            distanceLabel.setText(instruction);
            return;
        }
        instructionTitle.setText(formatDistance(remaining));
        instructionArrow.setText("\u2191");
        distanceLabel.setText(R.string.store_map_follow_route);
    }

    private String formatDistance(double meters) {
        return meters < 1000
                ? getString(R.string.store_map_distance_meters, (int) Math.round(meters / 5) * 5)
                : getString(R.string.store_map_distance_km, meters / 1000);
    }

    private static class Maneuver {
        final double atMeters;
        final String type;
        final String direction;
        final String road;

        Maneuver(double atMeters, JSONObject maneuver, String road) {
            this.atMeters = atMeters;
            type = maneuver.optString("type");
            direction = maneuver.optString("modifier");
            this.road = road;
        }

        String arrow() {
            if ("arrive".equals(type)) return "\u25C9";
            if ("uturn".equals(direction)) return "\u21B6";
            if (type.contains("roundabout") || type.contains("rotary")) return "\u27F3";
            if (direction.contains("right")) return "\u21B1";
            if (direction.contains("left")) return "\u21B0";
            return "\u2191";
        }

        int instruction() {
            if ("arrive".equals(type)) return R.string.store_map_approaching_store;
            if ("uturn".equals(direction)) return R.string.store_map_turn_back;
            if (type.contains("roundabout") || type.contains("rotary")) return R.string.store_map_roundabout;
            if (direction.contains("right")) return R.string.store_map_turn_right;
            if (direction.contains("left")) return R.string.store_map_turn_left;
            return R.string.store_map_straight;
        }
    }

    private static class RouteInfo {
        final double distanceMeters;
        final double durationSeconds;
        final JSONArray coordinates;
        final double startLat, startLon, destLat, destLon;
        final double[] xs, ys, cumulative;
        final double longitudeScale;
        final java.util.List<Maneuver> maneuvers = new java.util.ArrayList<>();

        RouteInfo(double distanceMeters, double durationSeconds, JSONArray coordinates,
                  double startLat, double startLon, double destLat, double destLon,
                  JSONArray legs) throws org.json.JSONException {
            this.distanceMeters = distanceMeters;
            this.durationSeconds = durationSeconds;
            this.coordinates = coordinates;
            this.startLat = startLat;
            this.startLon = startLon;
            this.destLat = destLat;
            this.destLon = destLon;
            longitudeScale = 111_320 * Math.cos(Math.toRadians(startLat));
            xs = new double[coordinates.length()];
            ys = new double[xs.length];
            cumulative = new double[xs.length];
            for (int i = 0; i < xs.length; i++) {
                JSONArray point = coordinates.getJSONArray(i);
                xs[i] = (point.getDouble(0) - startLon) * longitudeScale;
                ys[i] = (point.getDouble(1) - startLat) * 111_320;
                if (i > 0) cumulative[i] = cumulative[i - 1] + Math.hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1]);
            }
            double offset = 0;
            if (legs != null) for (int i = 0; i < legs.length(); i++) {
                JSONArray steps = legs.getJSONObject(i).optJSONArray("steps");
                if (steps == null) continue;
                for (int j = 0; j < steps.length(); j++) {
                    JSONObject step = steps.getJSONObject(j);
                    JSONObject maneuver = step.optJSONObject("maneuver");
                    if (maneuver != null && !"depart".equals(maneuver.optString("type"))) {
                        maneuvers.add(new Maneuver(offset, maneuver, step.optString("name")));
                    }
                    offset += step.optDouble("distance", 0);
                }
            }
        }

        double progress(Location location) {
            if (xs.length < 2 || cumulative[xs.length - 1] == 0) return 0;
            double x = (location.getLongitude() - startLon) * longitudeScale;
            double y = (location.getLatitude() - startLat) * 111_320;
            double closest = Double.POSITIVE_INFINITY;
            double along = 0;
            for (int i = 1; i < xs.length; i++) {
                double dx = xs[i] - xs[i - 1];
                double dy = ys[i] - ys[i - 1];
                double lengthSquared = dx * dx + dy * dy;
                if (lengthSquared == 0) continue;
                double t = ((x - xs[i - 1]) * dx + (y - ys[i - 1]) * dy) / lengthSquared;
                t = Math.max(0, Math.min(1, t));
                double missX = x - (xs[i - 1] + t * dx);
                double missY = y - (ys[i - 1] + t * dy);
                double miss = missX * missX + missY * missY;
                if (miss < closest) {
                    closest = miss;
                    along = cumulative[i - 1] + t * (cumulative[i] - cumulative[i - 1]);
                }
            }
            double tolerance = location.hasAccuracy() ? Math.max(35, Math.min(65, location.getAccuracy() * 2)) : 35;
            if (closest > tolerance * tolerance) return -1;
            return distanceMeters * along / cumulative[xs.length - 1];
        }

        boolean isAtDestination(Location location) {
            if (location == null) return false;
            double x = (location.getLongitude() - destLon) * longitudeScale;
            double y = (location.getLatitude() - destLat) * 111_320;
            return Math.hypot(x, y) <= 25;
        }

        static String formatTime(double seconds) {
            long minutes = (long) Math.ceil(Math.max(0, seconds) / 60.0);
            return minutes >= 60
                    ? String.format(Locale.getDefault(), "%dh %02d min", minutes / 60, minutes % 60)
                    : String.format(Locale.getDefault(), "%d min", minutes);
        }

        String summary() {
            return formatTime(durationSeconds);
        }
    }

    private String httpGet(String urlString) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(urlString).openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(20000);
        connection.setRequestProperty("User-Agent", "TechnoCatAndroid/1.0 (store map)");
        try (InputStream stream = connection.getInputStream();
             BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            StringBuilder result = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) result.append(line);
            return result.toString();
        } finally {
            connection.disconnect();
        }
    }

    private void showPendingRoute() {
        if (mapReady && pendingMapScript != null) webMap.evaluateJavascript(pendingMapScript, null);
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void enableMapJavaScript(WebSettings settings) {
        // MapLibre renders vector maps with WebGL; no JavaScript bridge is exposed.
        settings.setJavaScriptEnabled(true);
    }

    private String mapHtml() {
        try (InputStream stream = getAssets().open("store_map_3d.html");
             BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            StringBuilder html = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) html.append(line).append((char) 10);
            int nightMode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            String theme = nightMode == Configuration.UI_MODE_NIGHT_YES ? "dark" : "light";
            return html.toString().replace("__APP_MAP_THEME__", theme);
        } catch (java.io.IOException error) {
            return "<html lang='es'><body>No se pudo cargar el mapa 3D.</body></html>";
        }
    }
    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (locationManager != null) locationManager.removeUpdates(locationListener);
        resetSpeed();
        networkExecutor.shutdownNow();
        if (webMap != null) webMap.destroy();
    }
}
