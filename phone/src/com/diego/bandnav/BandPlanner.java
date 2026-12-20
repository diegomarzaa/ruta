package com.diego.bandnav;

/** Decides which wearable alert to send and when. No Android code, so it runs in desktop tests. */
final class BandPlanner {
    static final int MAX_TITLE = 32;
    static final int MAX_TEXT = 120;

    static final class Message {
        final String kind;
        final String title;
        final String text;

        Message(String kind, String title, String text) {
            this.kind = kind;
            this.title = ManeuverText.limit(title, MAX_TITLE);
            this.text = ManeuverText.limit(text, MAX_TEXT);
        }
    }

    private final Profile profile;
    private int lastIndex = -1;
    private boolean approachSent;
    private boolean rerouteSent;
    private boolean gpsLostSent;
    private boolean failureSent;

    BandPlanner(Profile profile) {
        this.profile = profile;
    }

    void newRoute() {
        lastIndex = -1;
        approachSent = false;
        rerouteSent = false;
        failureSent = false;
    }

    /**
     * Called on every position. index identifies the next maneuver; toNext is the
     * along-route distance to it. after/afterGap describe the maneuver that follows.
     */
    Message onGuidance(int index, Step next, double toNext, Step after, double afterGap,
                       double remaining, int minutes) {
        if (index != lastIndex) {
            lastIndex = index;
            approachSent = false;
            if (toNext <= profile.approachMeters * 1.5) {
                approachSent = true;
                return approach(next, toNext, after, afterGap);
            }
            return step(next, toNext, remaining, minutes);
        }
        if (!approachSent && toNext <= profile.approachMeters) {
            approachSent = true;
            return approach(next, toNext, after, afterGap);
        }
        return null;
    }

    /** Current guidance again, without changing state (used when the screen turns off). */
    Message repeat(Step next, double toNext, Step after, double afterGap, double remaining, int minutes) {
        if (toNext <= profile.approachMeters * 1.5) return approach(next, toNext, after, afterGap);
        return step(next, toNext, remaining, minutes);
    }

    Message onArrive(String destination) {
        String place = destination == null || destination.isEmpty() ? "your destination" : destination;
        return new Message("arrive", "■ ARRIVED", "You have arrived at " + place);
    }

    Message onOffRoute() {
        if (rerouteSent) return null;
        rerouteSent = true;
        return new Message("reroute", "↻ REROUTING", "Off route. Finding another.");
    }

    Message onGpsLost() {
        if (gpsLostSent) return null;
        gpsLostSent = true;
        return new Message("gps", "NO GPS", "Using the last position");
    }

    void onGpsBack() {
        gpsLostSent = false;
    }

    Message onRouteFailed() {
        if (failureSent) return null;
        failureSent = true;
        return new Message("failure", "NO ROUTE", "No connection. Retrying");
    }

    private Message step(Step next, double toNext, double remaining, int minutes) {
        String title = ManeuverText.distance(toNext) + " " + ManeuverText.arrow(next) + " " + ManeuverText.word(next);
        String text = ManeuverText.phrase(next) + "\n" + ManeuverText.distance(remaining) + " left · " + minutes + " min";
        return new Message("step", title, text);
    }

    private Message approach(Step next, double toNext, Step after, double afterGap) {
        String title = ManeuverText.distance(toNext) + " " + ManeuverText.arrow(next) + " " + ManeuverText.word(next);
        String text = ManeuverText.phrase(next);
        if (after != null && afterGap <= profile.approachMeters * 2) {
            text += "\nThen " + ManeuverText.word(after);
        }
        return new Message("approach", title, text);
    }
}
