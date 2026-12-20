package com.diego.bandnav;

final class ManeuverText {
    private ManeuverText() {}

    /** Maneuvers that are not worth a wearable alert: name changes and plain "keep going". */
    static boolean silent(Step step) {
        String type = step.type;
        String modifier = step.modifier;
        if ("depart".equals(type) || "notification".equals(type)) return true;
        boolean straightish = "straight".equals(modifier)
                || "slight left".equals(modifier) || "slight right".equals(modifier);
        if ("new name".equals(type)) return straightish;
        if ("continue".equals(type) || "use lane".equals(type)) return "straight".equals(modifier);
        return false;
    }

    static boolean roundabout(Step step) {
        return "roundabout".equals(step.type) || "rotary".equals(step.type);
    }

    static String arrow(Step step) {
        if ("arrive".equals(step.type)) return "■";
        if (roundabout(step)) return "↻";
        switch (step.modifier) {
            case "left": return "←";
            case "right": return "→";
            case "slight left": return "↖";
            case "slight right": return "↗";
            case "sharp left": return "↙";
            case "sharp right": return "↘";
            case "uturn": return "↩";
            default: return "↑";
        }
    }

    /** Short upper-case word so the turn is readable even if the watch font lacks arrows. */
    static String word(Step step) {
        String type = step.type;
        if ("arrive".equals(type)) return "ARRIVE";
        if (roundabout(step)) return step.exit > 0 ? "ROUNDABOUT " + step.exit : "ROUNDABOUT";
        if ("off ramp".equals(type)) return "EXIT" + side(step.modifier);
        if ("on ramp".equals(type)) return "RAMP" + side(step.modifier);
        if ("merge".equals(type)) return "MERGE" + side(step.modifier);
        if ("fork".equals(type)) return "KEEP" + side(step.modifier);
        if ("ferry".equals(type)) return "FERRY";
        switch (step.modifier) {
            case "left": return "LEFT";
            case "right": return "RIGHT";
            case "slight left": return "SLIGHT L";
            case "slight right": return "SLIGHT R";
            case "sharp left": return "SHARP L";
            case "sharp right": return "SHARP R";
            case "uturn": return "U-TURN";
            default: return "STRAIGHT";
        }
    }

    private static String side(String modifier) {
        if (modifier == null) return "";
        if (modifier.contains("left")) return " L";
        if (modifier.contains("right")) return " R";
        return "";
    }

    static String phrase(Step step) {
        String street = shortStreet(step.street);
        String by = street.isEmpty() ? "" : " onto " + street;
        String toward = street.isEmpty() ? "" : " toward " + street;
        String type = step.type;
        if ("arrive".equals(type)) return "Arrive";
        if (roundabout(step)) {
            return step.exit > 0 ? "Roundabout: exit " + step.exit + toward : "Roundabout" + toward;
        }
        if ("off ramp".equals(type)) return "Take the exit" + sideWord(step.modifier) + toward;
        if ("on ramp".equals(type)) return "Take the ramp" + sideWord(step.modifier) + toward;
        if ("merge".equals(type)) return "Merge" + by;
        if ("fork".equals(type)) return "Keep" + sideWord(step.modifier) + by;
        if ("end of road".equals(type)) return "At the end, " + turnWord(step.modifier) + by;
        if ("ferry".equals(type)) return "Ferry" + toward;
        if ("continue".equals(type) && "straight".equals(step.modifier)) return "Continue" + by;
        if ("new name".equals(type)) return "Continue" + by;
        return capital(turnWord(step.modifier)) + by;
    }

    private static String sideWord(String modifier) {
        if (modifier == null) return "";
        if (modifier.contains("left")) return " left";
        if (modifier.contains("right")) return " right";
        return "";
    }

    private static String turnWord(String modifier) {
        switch (modifier) {
            case "left": return "turn left";
            case "right": return "turn right";
            case "slight left": return "bear left";
            case "slight right": return "bear right";
            case "sharp left": return "turn sharp left";
            case "sharp right": return "turn sharp right";
            case "uturn": return "make a U-turn";
            default: return "continue straight";
        }
    }

    private static String capital(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    static String shortStreet(String street) {
        if (street == null) return "";
        String clean = street.trim();
        return clean.length() > 36 ? clean.substring(0, 35).trim() + "…" : clean;
    }

    static String distance(double meters) {
        if (meters < 0) meters = 0;
        if (meters < 100) return (Math.round(meters / 5.0) * 5) + " m";
        if (meters < 1000) return (Math.round(meters / 10.0) * 10) + " m";
        return String.format(java.util.Locale.US, "%.1f km", meters / 1000.0);
    }

    static String limit(String text, int max) {
        if (text == null) return "";
        return text.length() <= max ? text : text.substring(0, max - 1).trim() + "…";
    }
}
