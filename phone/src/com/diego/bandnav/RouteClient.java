package com.diego.bandnav;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

final class RouteClient {
    static final String USER_AGENT = "ruta/1.0 (personal; diego)";

    static final class Place {
        final String label;
        final String shortName;
        final double lat;
        final double lon;

        Place(String label, String shortName, double lat, double lon) {
            this.label = label;
            this.shortName = ManeuverText.limit(shortName == null || shortName.isEmpty() ? label : shortName, 40);
            this.lat = lat;
            this.lon = lon;
        }
    }

    static final class Route {
        final List<double[]> line = new ArrayList<>();
        final List<Step> steps = new ArrayList<>();
        double distance;
        double duration;
        String source = "";
    }

    List<Place> search(String query, Double lat, Double lon) throws Exception {
        List<Place> places = new ArrayList<>();
        Exception last = null;
        try {
            places.addAll(photon(query, lat, lon));
        } catch (Exception error) {
            last = error;
        }
        try {
            places.addAll(nominatim(query, lat, lon));
        } catch (Exception error) {
            if (places.isEmpty()) last = error;
        }
        places = dedupe(places);
        if (lat != null && lon != null) {
            final double hereLat = lat;
            final double hereLon = lon;
            places.sort((a, b) -> Double.compare(
                    Geo.meters(hereLat, hereLon, a.lat, a.lon),
                    Geo.meters(hereLat, hereLon, b.lat, b.lon)));
        }
        if (places.size() > 8) places = new ArrayList<>(places.subList(0, 8));
        if (places.isEmpty() && last != null) throw last;
        return places;
    }

    private static List<Place> dedupe(List<Place> places) {
        List<Place> unique = new ArrayList<>();
        for (Place place : places) {
            boolean seen = false;
            for (Place other : unique) {
                if (Geo.meters(place.lat, place.lon, other.lat, other.lon) < 40) {
                    seen = true;
                    break;
                }
            }
            if (!seen) unique.add(place);
        }
        return unique;
    }

    Route route(Profile profile, double fromLat, double fromLon, double toLat, double toLon) throws Exception {
        Exception last = null;
        try {
            return osrm(profile, fromLat, fromLon, toLat, toLon);
        } catch (Exception error) {
            last = error;
        }
        try {
            return valhalla(profile, fromLat, fromLon, toLat, toLon);
        } catch (Exception error) {
            last = error;
        }
        throw last == null ? new Exception("No routing service available") : last;
    }

    private List<Place> photon(String query, Double lat, Double lon) throws Exception {
        StringBuilder url = new StringBuilder("https://photon.komoot.io/api/?limit=6&lang=en&q=");
        url.append(URLEncoder.encode(query, "UTF-8"));
        if (lat != null && lon != null) {
            url.append("&lat=").append(lat).append("&lon=").append(lon);
        }
        JSONObject root = new JSONObject(get(url.toString(), null));
        JSONArray features = root.getJSONArray("features");
        List<Place> places = new ArrayList<>();
        for (int i = 0; i < features.length(); i++) {
            JSONObject feature = features.getJSONObject(i);
            JSONArray coord = feature.getJSONObject("geometry").getJSONArray("coordinates");
            JSONObject props = feature.getJSONObject("properties");
            String name = props.optString("name", "");
            String street = join(props.optString("street", ""), props.optString("housenumber", ""));
            String town = props.optString("city", props.optString("town", props.optString("county", "")));
            String label = label(name, street, town, props.optString("state", ""), props.optString("country", ""));
            String shortName = join(name.isEmpty() ? street : name, town);
            places.add(new Place(label, shortName, coord.getDouble(1), coord.getDouble(0)));
        }
        return places;
    }

    private List<Place> nominatim(String query, Double lat, Double lon) throws Exception {
        StringBuilder url = new StringBuilder(
                "https://nominatim.openstreetmap.org/search?format=jsonv2&limit=6&addressdetails=1&accept-language=en&q=");
        url.append(URLEncoder.encode(query, "UTF-8"));
        if (lat != null && lon != null) {
            double pad = 0.45;
            url.append("&viewbox=")
                    .append(lon - pad).append(',').append(lat + pad).append(',')
                    .append(lon + pad).append(',').append(lat - pad)
                    .append("&bounded=0");
        }
        JSONArray root = new JSONArray(get(url.toString(), null));
        List<Place> places = new ArrayList<>();
        for (int i = 0; i < root.length(); i++) {
            JSONObject item = root.getJSONObject(i);
            JSONObject address = item.optJSONObject("address");
            String name = item.optString("name", "");
            String street = "";
            String town = "";
            if (address != null) {
                street = join(address.optString("road", ""), address.optString("house_number", ""));
                town = address.optString("city", address.optString("town",
                        address.optString("village", address.optString("municipality", ""))));
            }
            String shortName = join(name.isEmpty() ? street : name, town);
            places.add(new Place(
                    item.optString("display_name", "Place"),
                    shortName,
                    item.getDouble("lat"),
                    item.getDouble("lon")));
        }
        return places;
    }

    private Route osrm(Profile profile, double fromLat, double fromLon, double toLat, double toLon) throws Exception {
        String url = "https://routing.openstreetmap.de/" + profile.osrmService + "/route/v1/" + profile.osrmProfile + "/"
                + fromLon + "," + fromLat + ";" + toLon + "," + toLat
                + "?overview=full&geometries=geojson&steps=true";
        JSONObject root = new JSONObject(get(url, null));
        if (!"Ok".equals(root.optString("code"))) {
            throw new Exception("OSRM " + root.optString("code"));
        }
        JSONObject raw = root.getJSONArray("routes").getJSONObject(0);
        Route route = new Route();
        route.source = "OSRM";
        route.distance = raw.getDouble("distance");
        route.duration = raw.getDouble("duration");
        JSONArray coords = raw.getJSONObject("geometry").getJSONArray("coordinates");
        for (int i = 0; i < coords.length(); i++) {
            JSONArray point = coords.getJSONArray(i);
            route.line.add(new double[] { point.getDouble(1), point.getDouble(0) });
        }
        JSONArray steps = raw.getJSONArray("legs").getJSONObject(0).getJSONArray("steps");
        for (int i = 0; i < steps.length(); i++) {
            JSONObject step = steps.getJSONObject(i);
            JSONObject maneuver = step.getJSONObject("maneuver");
            JSONArray loc = maneuver.getJSONArray("location");
            String type = maneuver.optString("type", "continue");
            String name = step.optString("name", "");
            double distance = step.optDouble("distance", 0);
            if (("exit roundabout".equals(type) || "exit rotary".equals(type)) && !route.steps.isEmpty()) {
                mergeExit(route.steps, name, distance);
                continue;
            }
            route.steps.add(new Step(
                    type,
                    maneuver.optString("modifier", "straight"),
                    name,
                    loc.getDouble(1),
                    loc.getDouble(0),
                    distance,
                    maneuver.optInt("exit", 0),
                    -1));
        }
        if (route.steps.isEmpty() || route.line.size() < 2) throw new Exception("The OSRM route was empty");
        return route;
    }

    private Route valhalla(Profile profile, double fromLat, double fromLon, double toLat, double toLon) throws Exception {
        JSONObject body = new JSONObject();
        JSONArray locations = new JSONArray();
        locations.put(new JSONObject().put("lat", fromLat).put("lon", fromLon));
        locations.put(new JSONObject().put("lat", toLat).put("lon", toLon));
        body.put("locations", locations);
        body.put("costing", profile.valhallaCosting);
        body.put("directions_options", new JSONObject().put("units", "kilometers").put("language", "en-US"));
        JSONObject root = new JSONObject(get("https://valhalla1.openstreetmap.de/route", body.toString()));
        JSONObject trip = root.getJSONObject("trip");
        JSONObject leg = trip.getJSONArray("legs").getJSONObject(0);
        List<double[]> line = decode(leg.getString("shape"), 1e6);
        if (line.size() < 2) throw new Exception("The Valhalla route was empty");
        Route route = new Route();
        route.source = "Valhalla";
        route.line.addAll(line);
        JSONObject summary = trip.getJSONObject("summary");
        route.distance = summary.optDouble("length", 0) * 1000.0;
        route.duration = summary.optDouble("time", 0);
        JSONArray maneuvers = leg.getJSONArray("maneuvers");
        for (int i = 0; i < maneuvers.length(); i++) {
            JSONObject maneuver = maneuvers.getJSONObject(i);
            int index = Math.max(0, Math.min(line.size() - 1, maneuver.optInt("begin_shape_index", 0)));
            double[] point = line.get(index);
            int type = maneuver.optInt("type", 8);
            String street = "";
            JSONArray names = maneuver.optJSONArray("street_names");
            if (names != null && names.length() > 0) street = names.optString(0, "");
            double distance = maneuver.optDouble("length", 0) * 1000.0;
            if (type == 27 && !route.steps.isEmpty()) {
                mergeExit(route.steps, street, distance);
                continue;
            }
            String[] mapped = mapValhalla(type);
            route.steps.add(new Step(
                    mapped[0],
                    mapped[1],
                    street,
                    point[0],
                    point[1],
                    distance,
                    type == 26 ? maneuver.optInt("roundabout_exit_count", 0) : 0,
                    index));
        }
        if (route.steps.isEmpty()) throw new Exception("Valhalla returned no directions");
        return route;
    }

    /** Folds an "exit roundabout" step into the roundabout before it, keeping the exit street. */
    private static void mergeExit(List<Step> steps, String street, double distance) {
        int last = steps.size() - 1;
        Step previous = steps.get(last);
        String name = street == null || street.isEmpty() ? previous.street : street;
        steps.set(last, previous.withStreetAndDistance(name, previous.distance + distance));
    }

    private static String[] mapValhalla(int type) {
        switch (type) {
            case 1: case 2: case 3: return new String[] { "depart", "straight" };
            case 4: case 5: case 6: return new String[] { "arrive", "straight" };
            case 7: return new String[] { "new name", "straight" };
            case 9: return new String[] { "turn", "slight right" };
            case 10: return new String[] { "turn", "right" };
            case 11: return new String[] { "turn", "sharp right" };
            case 12: case 13: return new String[] { "turn", "uturn" };
            case 14: return new String[] { "turn", "sharp left" };
            case 15: return new String[] { "turn", "left" };
            case 16: return new String[] { "turn", "slight left" };
            case 17: return new String[] { "on ramp", "straight" };
            case 18: return new String[] { "on ramp", "right" };
            case 19: return new String[] { "on ramp", "left" };
            case 20: return new String[] { "off ramp", "right" };
            case 21: return new String[] { "off ramp", "left" };
            case 22: return new String[] { "fork", "straight" };
            case 23: return new String[] { "fork", "slight right" };
            case 24: return new String[] { "fork", "slight left" };
            case 25: return new String[] { "merge", "straight" };
            case 26: return new String[] { "roundabout", "straight" };
            case 28: return new String[] { "ferry", "straight" };
            case 29: return new String[] { "notification", "straight" };
            case 37: return new String[] { "merge", "slight right" };
            case 38: return new String[] { "merge", "slight left" };
            default: return new String[] { "continue", "straight" };
        }
    }

    private static List<double[]> decode(String encoded, double precision) {
        List<double[]> line = new ArrayList<>();
        int index = 0;
        int lat = 0;
        int lon = 0;
        while (index < encoded.length()) {
            int[] latNext = next(encoded, index);
            lat += latNext[0];
            index = latNext[1];
            int[] lonNext = next(encoded, index);
            lon += lonNext[0];
            index = lonNext[1];
            line.add(new double[] { lat / precision, lon / precision });
        }
        return line;
    }

    private static int[] next(String encoded, int index) {
        int result = 0;
        int shift = 0;
        int b;
        do {
            b = encoded.charAt(index++) - 63;
            result |= (b & 0x1f) << shift;
            shift += 5;
        } while (b >= 0x20);
        int delta = (result & 1) != 0 ? ~(result >> 1) : (result >> 1);
        return new int[] { delta, index };
    }

    private static String get(String url, String jsonBody) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(12000);
        connection.setReadTimeout(25000);
        connection.setRequestProperty("User-Agent", USER_AGENT);
        connection.setRequestProperty("Accept", "application/json");
        if (jsonBody != null) {
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json");
            byte[] bytes = jsonBody.getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(bytes.length);
            OutputStream out = connection.getOutputStream();
            out.write(bytes);
            out.close();
        }
        int code = connection.getResponseCode();
        InputStream stream = code >= 400 ? connection.getErrorStream() : connection.getInputStream();
        String body = read(stream);
        connection.disconnect();
        if (code >= 400) throw new Exception("Map service " + code);
        return body;
    }

    private static String read(InputStream stream) throws Exception {
        if (stream == null) return "";
        BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
        StringBuilder out = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) out.append(line);
        reader.close();
        return out.toString();
    }

    private static String join(String... parts) {
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part == null) continue;
            String clean = part.trim();
            if (clean.isEmpty() || "null".equals(clean)) continue;
            if (out.length() > 0) out.append(", ");
            out.append(clean);
        }
        return out.toString();
    }

    private static String label(String... parts) {
        String joined = join(parts);
        return joined.isEmpty() ? "Place" : joined;
    }
}
