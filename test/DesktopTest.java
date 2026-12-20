package com.diego.bandnav;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Desktop checks for the pure-Java navigation core. Run with ./test-desktop.sh */
public class DesktopTest {
    private static final double LAT0 = 39.82;
    private static final double LON0 = -0.23;
    private static int failures;
    private static int checks;

    public static void main(String[] args) {
        longStraightBeforeTurn();
        lateralOnLongSegment();
        progressNeverGoesBack();
        outAndBack();
        remainingAndManeuverDistance();
        locateManeuvers();
        simulationWithNoise();
        plannerAlerts();
        texts();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    /** Point x metres east and y metres north of the origin. */
    private static double[] p(double x, double y) {
        return new double[] {
                LAT0 + y / Geo.metersPerDegreeLat(),
                LON0 + x / Geo.metersPerDegreeLon(LAT0) };
    }

    private static List<double[]> line(double[]... points) {
        List<double[]> list = new ArrayList<>();
        for (double[] point : points) list.add(point);
        return list;
    }

    private static void check(String name, boolean ok, String detail) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL " + name + ": " + detail);
        }
    }

    private static void near(String name, double value, double expected, double tolerance) {
        check(name, Math.abs(value - expected) <= tolerance,
                "value " + String.format("%.2f", value) + ", expected " + expected + " ± " + tolerance);
    }

    /** Old bug: nearest vertex jumped to the turn halfway along a 300 m straight. */
    private static void longStraightBeforeTurn() {
        List<double[]> route = line(p(0, 0), p(0, 300), p(200, 300));
        RouteProgress progress = new RouteProgress(route);
        double turnAlong = progress.locate(line(p(0, 300)), null)[0];
        near("turn along", turnAlong, 300, 1.5);
        for (int y = 0; y <= 290; y += 10) {
            double[] here = p(0, y);
            RouteProgress.Match match = progress.match(here[0], here[1], 40, 300, Double.NaN);
            progress.advanceTo(match.along);
        }
        near("progress before turn", progress.progress(), 290, 1.5);
        check("turn still ahead", turnAlong - progress.progress() > 5, "toNext " + (turnAlong - progress.progress()));
        double[] mid = p(0, 160);
        RouteProgress fresh = new RouteProgress(route);
        RouteProgress.Match match = fresh.match(mid[0], mid[1], 40, 400, Double.NaN);
        near("mid along", match.along, 160, 1.5);
        near("distance to turn at 160 m", turnAlong - match.along, 140, 2);
    }

    /** Old bug: 1 km segment with no vertices looked 500 m off route in the middle. */
    private static void lateralOnLongSegment() {
        RouteProgress progress = new RouteProgress(line(p(0, 0), p(0, 1000)));
        double[] mid = p(0, 500);
        RouteProgress.Match match = progress.match(mid[0], mid[1], 40, 1200, Double.NaN);
        near("lateral on route", match.lateral, 0, 1);
        double[] aside = p(20, 500);
        match = progress.match(aside[0], aside[1], 40, 1200, Double.NaN);
        near("lateral 20 m", match.lateral, 20, 1);
        near("along with offset", match.along, 500, 1.5);
    }

    private static void progressNeverGoesBack() {
        RouteProgress progress = new RouteProgress(line(p(0, 0), p(0, 500)));
        double[] a = p(0, 200);
        progress.advanceTo(progress.match(a[0], a[1], 40, 300, Double.NaN).along);
        double[] back = p(0, 185);
        progress.advanceTo(progress.match(back[0], back[1], 40, 300, Double.NaN).along);
        near("progress kept", progress.progress(), 200, 1.5);
    }

    /** Same street out and back: the return leg must not be matched while still going out. */
    private static void outAndBack() {
        List<double[]> route = line(p(0, 0), p(0, 200), p(1, 0));
        RouteProgress progress = new RouteProgress(route);
        for (int y = 0; y <= 180; y += 10) {
            double[] here = p(0.5, y);
            progress.advanceTo(progress.match(here[0], here[1], 40, 300, 0).along);
        }
        near("outbound progress", progress.progress(), 180, 2);
        for (int y = 200; y >= 20; y -= 10) {
            double[] here = p(0.5, y);
            progress.advanceTo(progress.match(here[0], here[1], 40, 300, 180).along);
        }
        near("return progress", progress.progress(), 380, 3);
    }

    /** Old bug: remaining skipped one whole leg. */
    private static void remainingAndManeuverDistance() {
        List<double[]> route = line(p(0, 0), p(0, 200), p(3000, 200));
        RouteProgress progress = new RouteProgress(route);
        double[] here = p(0, 50);
        progress.advanceTo(progress.match(here[0], here[1], 40, 300, Double.NaN).along);
        near("remaining", progress.length() - progress.progress(), 3150, 5);
    }

    private static void locateManeuvers() {
        List<double[]> route = line(p(0, 0), p(0, 100), p(100, 100), p(100, 0), p(0, 0), p(0, 100), p(-100, 100));
        RouteProgress progress = new RouteProgress(route);
        double[] along = progress.locate(line(p(0, 0), p(0, 100), p(100, 100), p(100, 0), p(0, 0), p(0, 100), p(-100, 100)), null);
        near("loop m1", along[1], 100, 1.5);
        near("loop m4", along[4], 400, 2);
        near("loop m5", along[5], 500, 2);
        near("loop m6", along[6], 600, 2);
        double[] hinted = progress.locate(line(p(0, 100)), new int[] { 5 });
        near("hint", hinted[0], 500, 2);
    }

    private static void simulationWithNoise() {
        List<double[]> route = line(p(0, 0), p(0, 400), p(300, 400), p(300, 900));
        RouteProgress truth = new RouteProgress(route);
        RouteProgress tracker = new RouteProgress(route);
        Random random = new Random(7);
        double lateral = 0;
        double maxLateral = 0;
        double lastProgress = 0;
        boolean monotonic = true;
        for (double along = 0; along <= truth.length(); along += 5.0) {
            lateral = Math.max(-6, Math.min(6, lateral * 0.7 + random.nextGaussian() * 2.0));
            double[] point = truth.pointAt(along, lateral);
            RouteProgress.Match match = tracker.match(point[0], point[1], 40, 200, point[2]);
            maxLateral = Math.max(maxLateral, match.lateral);
            tracker.advanceTo(match.along);
            if (tracker.progress() < lastProgress) monotonic = false;
            lastProgress = tracker.progress();
        }
        check("sim lateral under 7 m", maxLateral < 7, "max " + maxLateral);
        check("sim monotonic", monotonic, "");
        near("sim reaches end", tracker.progress(), truth.length(), 8);
        double[] right = new RouteProgress(line(p(0, 0), p(0, 100))).pointAt(50, 10);
        double[] expected = p(10, 50);
        near("pointAt right side", Geo.meters(right[0], right[1], expected[0], expected[1]), 0, 0.5);
    }

    private static void plannerAlerts() {
        BandPlanner planner = new BandPlanner(Profile.BIKE);
        Step turn = new Step("turn", "right", "Carrer Major", 0, 0, 100, 0, -1);
        Step next = new Step("turn", "left", "", 0, 0, 100, 0, -1);
        BandPlanner.Message first = planner.onGuidance(0, turn, 600, next, 300, 2000, 8);
        check("step alert", first != null && "step".equals(first.kind), String.valueOf(first == null ? null : first.kind));
        check("no repeat", planner.onGuidance(0, turn, 400, next, 300, 1800, 7) == null, "");
        BandPlanner.Message near = planner.onGuidance(0, turn, 75, next, 100, 1500, 6);
        check("approach alert", near != null && "approach".equals(near.kind), "");
        check("approach mentions next", near != null && near.text.contains("Then LEFT"), near == null ? "" : near.text);
        check("approach once", planner.onGuidance(0, turn, 40, next, 100, 1450, 6) == null, "");
        BandPlanner.Message close = planner.onGuidance(1, next, 90, null, 0, 1400, 6);
        check("close maneuver goes straight to approach", close != null && "approach".equals(close.kind), "");
        check("reroute once", planner.onOffRoute() != null && planner.onOffRoute() == null, "");
        planner.newRoute();
        check("reroute rearmed by new route", planner.onOffRoute() != null, "");
        check("gps lost once", planner.onGpsLost() != null && planner.onGpsLost() == null, "");
        BandPlanner.Message arrive = planner.onArrive("Mercadona, la Vall d'Uixó");
        check("arrive", arrive.title.contains("ARRIVED"), arrive.title);
        check("text short", first.text.length() <= BandPlanner.MAX_TEXT && first.title.length() <= BandPlanner.MAX_TITLE, first.title + " | " + first.text);
        check("words in title", first.title.contains("RIGHT"), first.title);
    }

    private static void texts() {
        Step roundabout = new Step("roundabout", "right", "Avinguda de l'Agricultor", 0, 0, 0, 2, -1);
        check("roundabout word", "ROUNDABOUT 2".equals(ManeuverText.word(roundabout)), ManeuverText.word(roundabout));
        check("roundabout phrase", ManeuverText.phrase(roundabout).startsWith("Roundabout: exit 2"), ManeuverText.phrase(roundabout));
        check("silent new name", ManeuverText.silent(new Step("new name", "straight", "", 0, 0, 0, 0, -1)), "");
        check("uturn not silent", !ManeuverText.silent(new Step("continue", "uturn", "", 0, 0, 0, 0, -1)), "");
        check("distance km", "1.2 km".equals(ManeuverText.distance(1234)), ManeuverText.distance(1234));
        check("distance m", "350 m".equals(ManeuverText.distance(347)), ManeuverText.distance(347));
        check("profile default", Profile.from("nada") == Profile.BIKE, "");
        check("profile car", Profile.from("car") == Profile.CAR, "");
    }
}
