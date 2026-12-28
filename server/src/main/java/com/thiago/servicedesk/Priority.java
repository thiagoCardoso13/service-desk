package com.thiago.servicedesk;

import java.time.Duration;

/** Declared from most to least urgent. A working day is 9 hours. */
public enum Priority {
    P1(1, 4),
    P2(4, 9),
    P3(9, 27),
    P4(18, 45);

    final Duration response;
    final Duration resolution;

    Priority(int responseHours, int resolutionHours) {
        this.response = Duration.ofHours(responseHours);
        this.resolution = Duration.ofHours(resolutionHours);
    }
}
