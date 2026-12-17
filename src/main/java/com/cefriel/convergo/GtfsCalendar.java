package com.cefriel.convergo;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;

/** One calendar for all the NeTEx documents produced from a GTFS upload. */
public record GtfsCalendar(String startDate, String endDate, List<Service> services) {
    private static final List<String> DAYS = List.of(
            "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    public record Service(String id, String startDate, String endDate, String daysOfWeek, String bits) {}

    static GtfsCalendar read(Path directory) {
        return from(ConvergoFunctions.getDataframeFromCSV(directory.resolve("calendar.txt").toString()),
                ConvergoFunctions.getDataframeFromCSV(directory.resolve("calendar_dates.txt").toString()));
    }

    static GtfsCalendar from(List<Map<String, String>> weekly, List<Map<String, String>> dates) {
        // Preserve the order of weekly services, then append new IDs in calendar_dates order.
        Map<String, Schedule> schedules = new LinkedHashMap<>();
        for (var row : weekly) {
            var week = DAYS.stream().map(day -> row.get(day.toLowerCase(Locale.ROOT))).toList();
            schedules.put(row.get("service_id"), new Schedule(week, row.get("start_date"), row.get("end_date")));
        }
        for (var row : dates) {
            schedules.computeIfAbsent(row.get("service_id"), id -> new Schedule()).apply(row);
        }

        List<Service> services = new ArrayList<>();
        LocalDate first = null;
        LocalDate last = null;
        for (var entry : schedules.entrySet()) {
            Schedule schedule = entry.getValue();
            // A cancellation alone defines neither a service nor an endpoint.
            if (schedule.from == null) continue;
            if (first == null || schedule.from.isBefore(first)) first = schedule.from;
            if (last == null || schedule.to.isAfter(last)) last = schedule.to;
            services.add(schedule.toService(entry.getKey()));
        }
        return new GtfsCalendar(first == null ? "" : first.format(DATE),
                last == null ? "" : last.format(DATE), List.copyOf(services));
    }

    static String validityBits(String serviceId, List<String> week, String start, String end,
                               List<Map<String, String>> dates) {
        Schedule schedule = new Schedule(week, start, end);
        if (dates != null) {
            for (var date : dates) {
                if (Objects.equals(serviceId, date.getOrDefault("service_id", serviceId))) {
                    schedule.apply(date);
                }
            }
        }
        return schedule.bits();
    }

    /** The operating period can extend beyond the dates where the weekly rule applies. */
    private static final class Schedule {
        private final List<String> week;
        private final LocalDate weeklyStart;
        private final LocalDate weeklyEnd;
        private final Map<LocalDate, String> exceptions = new HashMap<>();
        private LocalDate from;
        private LocalDate to;

        Schedule() {
            week = List.of();
            weeklyStart = null;
            weeklyEnd = null;
        }

        Schedule(List<String> week, String start, String end) {
            this.week = week;
            weeklyStart = LocalDate.parse(start, DATE);
            weeklyEnd = LocalDate.parse(end, DATE);
            from = weeklyStart;
            to = weeklyEnd;
        }

        void apply(Map<String, String> exception) {
            LocalDate date = LocalDate.parse(exception.get("date"), DATE);
            boolean added = "1".equals(exception.get("exception_type"));
            exceptions.put(date, added ? "1" : "0");
            if (added) {
                if (from == null || date.isBefore(from)) from = date;
                if (to == null || date.isAfter(to)) to = date;
            }
        }

        String bits() {
            StringBuilder bits = new StringBuilder();
            for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
                boolean inWeeklyRange = weeklyStart != null && !day.isBefore(weeklyStart) && !day.isAfter(weeklyEnd);
                String regular = inWeeklyRange ? week.get(day.getDayOfWeek().getValue() - 1) : "0";
                bits.append(exceptions.getOrDefault(day, regular));
            }
            return bits.toString();
        }

        Service toService(String id) {
            StringJoiner names = new StringJoiner(" ");
            for (int i = 0; i < week.size(); i++) {
                if ("1".equals(week.get(i))) names.add(DAYS.get(i));
            }
            return new Service(id, from.format(DATE), to.format(DATE), names.toString(), bits());
        }
    }
}
