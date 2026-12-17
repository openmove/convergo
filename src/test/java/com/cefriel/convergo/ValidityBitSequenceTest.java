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
