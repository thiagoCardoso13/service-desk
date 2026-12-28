package com.thiago.servicedesk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.util.Random;
import org.junit.jupiter.api.Test;

class BusinessCalendarTest {
    private final BusinessCalendar calendar = new BusinessCalendar();

    private static Instant madrid(String local) {
        return LocalDateTime.parse(local).atZone(BusinessCalendar.ZONE).toInstant();
    }

    @Test
    void fridayEveningWorkContinuesOnMonday() {
        assertEquals(madrid("2027-01-18T10:00"), calendar.add(madrid("2027-01-15T17:00"), Duration.ofHours(2)));
    }

    @Test
    void holidaysAndGoodFridayDoNotCount() {
        assertFalse(calendar.isWorkingDay(LocalDate.parse("2027-01-06")));
        assertFalse(calendar.isWorkingDay(LocalDate.parse("2027-03-26")));
        assertTrue(calendar.isWorkingDay(LocalDate.parse("2027-03-29")));
        assertEquals(LocalDate.parse("2026-04-05"), BusinessCalendar.easterSunday(2026));
        assertEquals(LocalDate.parse("2027-03-28"), BusinessCalendar.easterSunday(2027));
        assertEquals(LocalDate.parse("2030-04-21"), BusinessCalendar.easterSunday(2030));
    }

    @Test
    void aWorkingDayIsNineHoursEitherSideOfAClockChange() {
        // the clocks go forward in the early hours of Sunday 28 March 2027
        assertEquals(Duration.ofHours(9),
                calendar.between(madrid("2027-03-25T00:00"), madrid("2027-03-26T00:00")));
        assertEquals(madrid("2027-03-29T09:30"),
                calendar.add(madrid("2027-03-25T17:30"), Duration.ofHours(1)));
    }

    @Test
    void reversedOrEmptyRangesAreZero() {
        Instant noon = madrid("2027-02-01T12:00");
        assertEquals(Duration.ZERO, calendar.between(noon, noon));
        assertEquals(Duration.ZERO, calendar.between(noon.plusSeconds(3600), noon));
        assertEquals(noon, calendar.add(noon, Duration.ZERO));
    }

    /** A slow, obvious reference: look at every minute and ask whether the office is open. */
    private long minutesOneByOne(Instant from, Instant to) {
        long count = 0;
        for (Instant m = from; m.isBefore(to); m = m.plusSeconds(60)) {
            ZonedDateTime local = m.atZone(BusinessCalendar.ZONE);
            if (calendar.isWorkingDay(local.toLocalDate())
                    && !local.toLocalTime().isBefore(BusinessCalendar.OPEN)
                    && local.toLocalTime().isBefore(BusinessCalendar.CLOSE)) {
                count++;
            }
        }
        return count;
    }

    @Test
    void agreesWithTheMinuteByMinuteReference() {
        int cases = Integer.getInteger("sla.cases", 1000);
        Random random = new Random(Long.getLong("sla.seed", 20261228L));
        Instant base = madrid("2026-01-01T00:00");
        for (int i = 0; i < cases; i++) {
            Instant from = base.plus(Duration.ofMinutes(random.nextInt(3 * 365 * 24 * 60)));
            Instant to = from.plus(Duration.ofMinutes(random.nextInt(12 * 24 * 60)));
            long expected = minutesOneByOne(from, to);
            String context = from + " to " + to;
            assertEquals(expected, calendar.between(from, to).toMinutes(), context);

            // add() is the inverse: the earliest instant with that much working time
            Instant reached = calendar.add(from, Duration.ofMinutes(expected));
            assertEquals(expected, calendar.between(from, reached).toMinutes(), context);
            if (expected > 0) {
                assertEquals(expected - 1, calendar.between(from, reached.minusSeconds(60)).toMinutes(), context);
            }
        }
    }
}
