package com.cefriel.convergo;

import java.nio.file.Path;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Resolve operator references before any frame or route filtering. */
public record GtfsOperators(List<Map<String, String>> agencies, List<Map<String, String>> routes, ZoneId timezone) {
    private static final Logger LOG = LoggerFactory.getLogger(GtfsOperators.class);

    static GtfsOperators read(Path directory, Map<String, String> config) {
        var agencies = ConvergoFunctions.getDataframeFromCSV(directory.resolve("agency.txt").toString());
        if (agencies.isEmpty()) {
            throw new IllegalArgumentException("agency.txt must contain at least one agency");
        }

        Map<String, String> operators = new HashMap<>();
        var identifiers = new HashSet<String>();
        var timezones = new HashSet<String>();
        for (var agency : agencies) {
            String id = agency.get("agency_id");
            if (blank(id)) {
                if (agencies.size() != 1 || blank(config.get("feed_id"))) {
                    throw new IllegalArgumentException("Missing agency_id in agency.txt");
                }
                id = config.get("feed_id");
                agency.put("agency_id", id);
            }
            String identifier = option(config, id + "_vat", id);
            if (operators.put(id, identifier) != null) {
                throw new IllegalArgumentException("Duplicate agency_id in agency.txt: " + id);
            }
            if (!identifiers.add(identifier)) {
                throw new IllegalArgumentException("Duplicate operator identifier: " + identifier);
            }
            agency.put("technical_identifier", identifier);
            agency.put("agency_organisation_type", option(config, id + "_organisation_type", "operator"));

            String zone = agency.get("agency_timezone");
            if (!blank(zone)) {
                timezones.add(zone);
            }
        }
        String timezone = config.get("timezone");
        if (blank(timezone)) {
            if (timezones.size() > 1) {
                throw new IllegalArgumentException("Conflicting agency_timezone values in agency.txt");
            }
            timezone = timezones.stream().findFirst().orElse("Europe/Rome");
        } else if (timezones.size() > 1) {
            LOG.warn("Conflicting agency_timezone values for feed {}. Using configured timezone {}",
                    config.get("feed_id"), timezone);
        }
        ZoneId zone = ZoneId.of(timezone);

        var routes = ConvergoFunctions.getDataframeFromCSV(directory.resolve(Utils.GTFS_ROUTES_FILE).toString());
        var routeIds = new HashSet<String>();
        for (var route : routes) {
            String routeId = route.get("route_id");
            if (blank(routeId) || !routeIds.add(routeId)) {
                throw new IllegalArgumentException("Missing or duplicate route_id in routes.txt: " + routeId);
            }
            String id = route.get("agency_id");
            if (blank(id) && agencies.size() == 1) {
                id = agencies.get(0).get("agency_id");
            }
            String operator = operators.get(id);
            if (operator == null) {
                throw new IllegalArgumentException("Missing or unknown agency_id in routes.txt for route " + routeId);
            }
            route.put("operator_id", operator);
        }
        return new GtfsOperators(agencies, routes, zone);
    }

    private static String option(Map<String, String> config, String key, String fallback) {
        String value = config.get(key);
        return blank(value) ? fallback : value;
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
