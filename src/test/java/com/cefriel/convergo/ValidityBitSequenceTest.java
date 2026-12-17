package com.cefriel.convergo;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ValidityBitSequenceTest {
    private static final List<String> DAILY = List.of("1", "1", "1", "1", "1", "1", "1");
    private static final List<String> WEEKDAYS = List.of("1", "1", "1", "1", "1", "0", "0");

    private final ConvergoFunctions functions = new ConvergoFunctions();

    @Test
    void includesAllSevenDaysWithoutExceptions() {
        assertEquals("1111111", functions.getValidityBitSequence(
                "DAILY", DAILY, "20270104", "20270110", null));
    }

    @Test
    void removesServiceOnTheLastDay() {
        assertEquals("1111110", functions.getValidityBitSequence(
                "DAILY", DAILY, "20270104", "20270110",
                List.of(Map.of("date", "20270110", "exception_type", "2"))));
    }

    @Test
    void onlyAdditionsForThisServiceExtendThePeriod() {
        assertEquals("10110111101", functions.getValidityBitSequence(
                "DAILY", DAILY, "20270104", "20270110", List.of(
                        Map.of("service_id", "DAILY", "date", "20270112", "exception_type", "1"),
                        Map.of("service_id", "DAILY", "date", "20270106", "exception_type", "2"),
                        Map.of("service_id", "DAILY", "date", "20270102", "exception_type", "1"),
                        Map.of("service_id", "DAILY", "date", "20270101", "exception_type", "2"),
                        Map.of("service_id", "OTHER", "date", "20270113", "exception_type", "1"))));
    }

    @Test
    void datesOnlyServicesHaveIndependentPeriodsAndNoRecurringWeekdays() {
        var calendar = GtfsCalendar.from(List.of(), List.of(
                Map.of("service_id", "A", "date", "20280301", "exception_type", "1"),
                Map.of("service_id", "B", "date", "20280303", "exception_type", "1"),
                Map.of("service_id", "A", "date", "20280228", "exception_type", "1"),
                Map.of("service_id", "B", "date", "20280305", "exception_type", "2")));

        assertEquals("20280228", calendar.startDate());
        assertEquals("20280303", calendar.endDate());
        assertEquals(List.of(
                new GtfsCalendar.Service("A", "20280228", "20280301", "", "101"),
                new GtfsCalendar.Service("B", "20280303", "20280303", "", "1")), calendar.services());
    }

    @Test
    void resumesTheRegularScheduleAfterAnException() {
        assertEquals("1101111", functions.getValidityBitSequence(
                "DAILY", DAILY, "20270104", "20270110",
                List.of(Map.of("date", "20270106", "exception_type", "2"))));
    }

    @Test
    void addsServiceOnTheLastDayWithoutAffectingEarlierDays() {
        assertEquals("101", functions.getValidityBitSequence(
                "WEEKDAYS", WEEKDAYS, "20270108", "20270110",
                List.of(Map.of("date", "20270110", "exception_type", "1"))));
    }

    @Test
    void followsTheWeeklyScheduleAcrossSundayAndMonday() {
        assertEquals("001", functions.getValidityBitSequence(
                "WEEKDAYS", WEEKDAYS, "20270109", "20270111", List.of()));
    }

    @Test
    void emitsExactlyOneBitForASingleDayWithOrWithoutAnException() {
        assertEquals("0", functions.getValidityBitSequence(
                "WEEKDAYS", WEEKDAYS, "20270110", "20270110", null));
        assertEquals("1", functions.getValidityBitSequence(
                "WEEKDAYS", WEEKDAYS, "20270110", "20270110",
                List.of(Map.of("date", "20270110", "exception_type", "1"))));
    }
}
