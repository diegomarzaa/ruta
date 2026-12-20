package com.diego.bandnav;

import java.util.List;

final class RouteProgress {
    static final class Match {
        final double along;
        final double lateral;

        Match(double along, double lateral) {
            this.along = along;
            this.lateral = lateral;
        }
    }

    private final double[] lat;
    private final double[] lon;
    private final double[] cum;
    private double progress;

    RouteProgress(List<double[]> line) {
        int n = line.size();
        lat = new double[n];
        lon = new double[n];
        cum = new double[n];
        for (int i = 0; i < n; i++) {
            lat[i] = line.get(i)[0];
            lon[i] = line.get(i)[1];
            if (i > 0) cum[i] = cum[i - 1] + Geo.meters(lat[i - 1], lon[i - 1], lat[i], lon[i]);
        }
    }

    double length() {
        return cum.length == 0 ? 0 : cum[cum.length - 1];
    }

    double progress() {
        return progress;
    }

    void setProgress(double meters) {
        progress = Math.max(0, Math.min(meters, length()));
    }

    void advanceTo(double along) {
        if (along > progress) progress = Math.min(along, length());
    }

    double alongAtIndex(int index) {
        if (cum.length == 0) return 0;
        return cum[Math.max(0, Math.min(index, cum.length - 1))];
    }

    /**
     * Best projection of a position onto the route, searched only between
     * progress - behind and progress + ahead so loops and out-and-back legs
     * cannot make the position jump to another part of the route.
     * heading is the travel bearing in degrees, or NaN when unknown.
     */
    Match match(double la, double lo, double behind, double ahead, double heading) {
        int n = cum.length;
        if (n == 0) return new Match(0, Double.MAX_VALUE);
        if (n == 1) return new Match(0, Geo.meters(la, lo, lat[0], lon[0]));
        double from = Math.max(0, progress - behind);
        double to = progress + ahead;
        double kx = Geo.metersPerDegreeLon(la);
        double ky = Geo.metersPerDegreeLat();
        double bestScore = Double.MAX_VALUE;
        double bestAlong = progress;
        double bestLateral = Double.MAX_VALUE;
        for (int i = segmentAt(from); i < n - 1 && cum[i] <= to; i++) {
            double ax = (lon[i] - lo) * kx;
            double ay = (lat[i] - la) * ky;
            double dx = (lon[i + 1] - lo) * kx - ax;
            double dy = (lat[i + 1] - la) * ky - ay;
            double len2 = dx * dx + dy * dy;
            double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / len2));
            double px = ax + t * dx;
            double py = ay + t * dy;
            double lateral = Math.sqrt(px * px + py * py);
            double along = cum[i] + t * (cum[i + 1] - cum[i]);
            if (along < from || along > to) continue;
            double score = lateral;
            score += along >= progress ? 0.02 * (along - progress) : 0.3 * (progress - along);
            if (!Double.isNaN(heading) && len2 > 0) {
                double bearing = Math.toDegrees(Math.atan2(dx, dy));
                if (Geo.angleGap(bearing, heading) > 100) score += 40;
            }
            if (score < bestScore) {
                bestScore = score;
                bestAlong = along;
                bestLateral = lateral;
            }
        }
        return new Match(bestAlong, bestLateral);
    }

    /**
     * Along-route distance of each point, searched forward from the previous
     * one. A hint >= 0 is a known vertex index and is used as is.
     */
    double[] locate(List<double[]> points, int[] hints) {
        double[] result = new double[points.size()];
        int n = cum.length;
        if (n < 2) return result;
        int seg = 0;
        for (int k = 0; k < points.size(); k++) {
            if (hints != null && hints[k] >= 0 && hints[k] < n) {
                result[k] = cum[hints[k]];
                seg = Math.min(hints[k], n - 2);
                continue;
            }
            double la = points.get(k)[0];
            double lo = points.get(k)[1];
            double kx = Geo.metersPerDegreeLon(la);
            double ky = Geo.metersPerDegreeLat();
            double bestLateral = Double.MAX_VALUE;
            double bestAlong = cum[seg];
            int bestSeg = seg;
            for (int i = seg; i < n - 1; i++) {
                double ax = (lon[i] - lo) * kx;
                double ay = (lat[i] - la) * ky;
                double dx = (lon[i + 1] - lo) * kx - ax;
                double dy = (lat[i + 1] - la) * ky - ay;
                double len2 = dx * dx + dy * dy;
                double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / len2));
                double px = ax + t * dx;
                double py = ay + t * dy;
                double lateral = Math.sqrt(px * px + py * py);
                if (lateral < bestLateral) {
                    bestLateral = lateral;
                    bestAlong = cum[i] + t * (cum[i + 1] - cum[i]);
                    bestSeg = i;
                }
                if (lateral < 2.0) break;
            }
            result[k] = Math.max(bestAlong, k > 0 ? result[k - 1] : 0);
            seg = bestSeg;
        }
        return result;
    }

    /** Point at an along-route distance, shifted sideways (positive = right). Returns lat, lon, bearing. */
    double[] pointAt(double along, double lateral) {
        int n = cum.length;
        if (n == 0) return new double[] { 0, 0, 0 };
        if (n == 1) return new double[] { lat[0], lon[0], 0 };
        along = Math.max(0, Math.min(along, length()));
        int i = segmentAt(along);
        double span = cum[i + 1] - cum[i];
        double t = span <= 0 ? 0 : (along - cum[i]) / span;
        double la = lat[i] + t * (lat[i + 1] - lat[i]);
        double lo = lon[i] + t * (lon[i + 1] - lon[i]);
        double kx = Geo.metersPerDegreeLon(la);
        double ky = Geo.metersPerDegreeLat();
        double dx = (lon[i + 1] - lon[i]) * kx;
        double dy = (lat[i + 1] - lat[i]) * ky;
        double bearing = Math.toDegrees(Math.atan2(dx, dy));
        double norm = Math.sqrt(dx * dx + dy * dy);
        if (norm > 0 && lateral != 0) {
            double rx = dy / norm;
            double ry = -dx / norm;
            lo += rx * lateral / kx;
            la += ry * lateral / ky;
        }
        return new double[] { la, lo, (bearing + 360.0) % 360.0 };
    }

    private int segmentAt(double along) {
        int n = cum.length;
        if (n < 2) return 0;
        int low = 0;
        int high = n - 2;
        while (low < high) {
            int mid = (low + high + 1) >>> 1;
            if (cum[mid] <= along) low = mid;
            else high = mid - 1;
        }
        return low;
    }
}
