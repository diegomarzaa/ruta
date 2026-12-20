package com.diego.bandnav;

enum Profile {
    FOOT("foot", "Walk", "routed-foot", "foot", "pedestrian", 1.3, 35, 10, 25, 20, 1.4),
    BIKE("bike", "Bike", "routed-bike", "bike", "bicycle", 4.5, 45, 8, 80, 25, 5.0),
    CAR("car", "Car", "routed-car", "driving", "auto", 11.0, 60, 6, 250, 40, 13.9);

    final String id;
    final String label;
    final String osrmService;
    final String osrmProfile;
    final String valhallaCosting;
    /** m/s, only used when the router gives no duration. */
    final double fallbackSpeed;
    final double offRouteMeters;
    final int offRouteSeconds;
    final double approachMeters;
    final double arriveMeters;
    /** m/s used by the simulation and to size the matching window. */
    final double simSpeed;

    Profile(String id, String label, String osrmService, String osrmProfile, String valhallaCosting,
            double fallbackSpeed, double offRouteMeters, int offRouteSeconds,
            double approachMeters, double arriveMeters, double simSpeed) {
        this.id = id;
        this.label = label;
        this.osrmService = osrmService;
        this.osrmProfile = osrmProfile;
        this.valhallaCosting = valhallaCosting;
        this.fallbackSpeed = fallbackSpeed;
        this.offRouteMeters = offRouteMeters;
        this.offRouteSeconds = offRouteSeconds;
        this.approachMeters = approachMeters;
        this.arriveMeters = arriveMeters;
        this.simSpeed = simSpeed;
    }

    static Profile from(String id) {
        if (id != null) {
            for (Profile profile : values()) {
                if (profile.id.equals(id)) return profile;
            }
        }
        return BIKE;
    }
}
