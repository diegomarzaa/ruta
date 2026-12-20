package com.diego.bandnav;

final class Geo {
    private Geo() {}

    static double meters(double lat1, double lon1, double lat2, double lon2) {
        double r = 6371000.0;
        double p1 = Math.toRadians(lat1);
        double p2 = Math.toRadians(lat2);
        double dp = Math.toRadians(lat2 - lat1);
        double dl = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2)
                + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * r * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private static final double METERS_PER_DEGREE = 6371000.0 * Math.PI / 180.0;

    static double metersPerDegreeLon(double lat) {
        return METERS_PER_DEGREE * Math.cos(Math.toRadians(lat));
    }

    static double metersPerDegreeLat() {
        return METERS_PER_DEGREE;
    }

    static double angleGap(double a, double b) {
        double gap = Math.abs(a - b) % 360.0;
        return gap > 180.0 ? 360.0 - gap : gap;
    }
}
