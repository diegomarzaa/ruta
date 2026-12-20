package com.diego.bandnav;

final class Step {
    final String type;
    final String modifier;
    final String street;
    final double lat;
    final double lon;
    final double distance;
    final int exit;
    final int shapeIndex;

    Step(String type, String modifier, String street, double lat, double lon,
         double distance, int exit, int shapeIndex) {
        this.type = type == null ? "continue" : type;
        this.modifier = modifier == null ? "straight" : modifier;
        this.street = street == null ? "" : street;
        this.lat = lat;
        this.lon = lon;
        this.distance = distance;
        this.exit = exit;
        this.shapeIndex = shapeIndex;
    }

    Step withStreetAndDistance(String newStreet, double newDistance) {
        return new Step(type, modifier, newStreet, lat, lon, newDistance, exit, shapeIndex);
    }
}
