package com.cefriel.convergo;
import com.cefriel.template.io.csv.CSVReader;
import com.cefriel.template.utils.TemplateFunctions;
import com.cefriel.template.io.Reader;

import java.io.File;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.time.ZonedDateTime;
import java.time.Instant;
import java.util.UUID;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Collection;

public class ConvergoFunctions extends TemplateFunctions {

    /**
     * Formatter for output date-time strings in ISO format without timezone.
     */
    public static DateTimeFormatter formatterOutput = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    /**
     * Formatter for output date-time strings in ISO format with timezone and milliseconds.
     */
    private static final DateTimeFormatter formatterOutputTimeZone = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX");

    /**
     * Formatter for compact date strings (yyyyMMdd).
     */
    DateTimeFormatter compactDateFormatter = DateTimeFormatter.ofPattern("yyyyMMdd");
    
    /**
     * Returns the region code for a given region name.
     * @param regionName The name of the region (e.g., "lombardia")
     * @return The region code (e.g., "ITC4"), or null if not found
     */
    public static String getRegionCode(String regionName) {
        if (regionName == null) return null;
        switch (regionName.toLowerCase()) {
            case "piemonte": return "ITC1";
            case "valle_d_aosta": return "ITC2";
            case "liguria": return "ITC3";
            case "lombardia": return "ITC4";
            case "trentino": return "ITH10";
            case "alto_adige": return "ITH20";
            case "veneto": return "ITH3";
            case "friuli_venezia_giulia": return "ITH4";
            case "emilia_romagna": return "ITH5";
            case "toscana": return "ITI1";
            case "umbria": return "ITI2";
            case "marche": return "ITI3";
            case "lazio": return "ITI4";
            case "abruzzo": return "ITF1";
            case "molise": return "ITF2";
            case "campania": return "ITF3";
            case "puglia": return "ITF4";
            case "basilicata": return "ITF5";
            case "calabria": return "ITF6";
            case "sicilia": return "ITG1";
            case "sardegna": return "ITG2";
            default: return regionName;
        }
    }

    /**
     * Returns the direction string ("inbound" or "outbound") for a given direction id ("1" or "0").
     * @param directionId The direction id as a string ("1" or "0")
     * @return The direction string ("inbound", "outbound"), "outbound" if the id is not recognized
     */
    public static String getDirection(String directionId) {
        if ("1".equals(directionId)) {
            return "inbound";
        } else
            return "outbound";
    }

    /**
     * Calculates the distance between two geographical coordinates using the Haversine formula.
     * @param lat1 Latitude of the first point
     * @param lon1 Longitude of the first point
     * @param lat2 Latitude of the second point
     * @param lon2 Longitude of the second point
     * @param inMeters If true, returns distance in meters; if false, returns distance in kilometers
     * @return The distance between the two points in the specified unit (meters or kilometers)
     */
    public double calculateDistance(String lat1, String lon1, String lat2, String lon2, boolean inMeters) {
    // Radius of the Earth in kilometers
    final double EARTH_RADIUS_KM = 6371.0;
        double lat1Rad = Math.toRadians(Double.parseDouble(lat1));
        double lat2Rad = Math.toRadians(Double.parseDouble(lat2));
        double deltaLat = lat2Rad - lat1Rad;
        double deltaLon = Math.toRadians(Double.parseDouble(lon2) - Double.parseDouble(lon1));
        double a = Math.sin(deltaLat / 2) * Math.sin(deltaLat / 2)
                + Math.cos(lat1Rad) * Math.cos(lat2Rad)
                * Math.sin(deltaLon / 2) * Math.sin(deltaLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        double distanceKm = EARTH_RADIUS_KM * c;
        return inMeters ? distanceKm * 1000 : distanceKm;
    }

    /**
     * Sorts a list of maps by a specified key, treating the values as integers if possible.
     * If the value cannot be parsed as an integer, it falls back to string comparison.
     * @param list The list of maps to sort
     * @param key The key to sort by
     * @return A new list sorted by the specified key
     */
    public static List<Map<String, String>> sortByKey(List<Map<String, String>> list, String key) {
        if (list == null || key == null) return Collections.emptyList();
        return list.stream()
                .sorted((m1, m2) -> {
                    String v1 = m1.get(key);
                    String v2 = m2.get(key);
                    if (v1 == null && v2 == null) return 0;
                    if (v1 == null) return -1;
                    if (v2 == null) return 1;
                    try {
                        Integer i1 = Integer.parseInt(v1);
                        Integer i2 = Integer.parseInt(v2);
                        return i1.compareTo(i2);
                    } catch (NumberFormatException e) {
                        return v1.compareTo(v2);
                    }
                })
                .toList();
    }

    /**
     * Escapes XML special characters in a string.
     * Replaces &, <, >, ", and ' with their corresponding XML entities.
     * @param input The input string to escape.
     * @return The escaped string safe for XML.
     */
    public static String escapeXml(String input) {
        if (input == null) return null;
        StringBuilder sb = new StringBuilder();
        for (char c : input.toCharArray()) {
            switch (c) {
                case '&': sb.append("&amp;"); break;
                case '<': sb.append("&lt;"); break;
                case '>': sb.append("&gt;"); break;
                case '"': sb.append("&quot;"); break;
                case '\'': sb.append("&apos;"); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }

    /**
     * Retrieve a dataframe from a CSV file
     * @param filePath Path to the CSV file
     * @return List of maps representing the dataframe, where each map corresponds to a row in the CSV
     */
    public static List<Map<String,String>> getDataframeFromCSV(String filePath) {
        try {
            File f = new File(filePath);
            Reader reader = new CSVReader(f);
            reader.setOutputFormat("xml");
            System.out.println("[Info] CSV file read: " + filePath);
            //reader.setOnlyDistinct(true);  Removed to preserve order of the rows
            return reader.getDataframe();
        } catch (Exception e) {
            System.out.println("[Warning] CSV file not found: " + e.getMessage());
            return Collections.emptyList();
        }
    }

    /**
     * Filters a dataframe (list of maps) based on a specified key and a collection of values.
     * @param dataframe The dataframe to filter
     * @param key The key to filter by
     * @param values The collection of values to match against
     * @return A new list containing only the rows where the specified key's value is in the provided collection
     */
    public static List<Map<String, String>> getFilteredDataframe(List<Map<String, String>> dataframe, String key, Collection<String> values) {
        if (dataframe == null || key == null || values == null || values.isEmpty()) {
            return Collections.emptyList();
        }
        List<Map<String, String>> filteredDataframe = new ArrayList<>();
        for (Map<String, String> row : dataframe) {
            String value = row.get(key);
            if (value != null && values.contains(value)) {
                filteredDataframe.add(row);
            }
        }
        return filteredDataframe;
    }

    /**
     * Calculates the validity bit sequence for a service over a date interval, considering exceptions.
     * @param serviceId Service identifier
     * @param weekdaysBitList List of binary values for weekdays [monday=0, ..., sunday=6]
     * @param startDate Start date in yyyyMMdd format
     * @param endDate End date in yyyyMMdd format
     * @param exceptionDays List of exception days from calendar_dates.txt
     * @return String containing the validity bit sequence for the interval
     */
    public String getValidityBitSequence(String serviceId, List<String> weekdaysBitList, String startDate, String endDate, List<Map<String, String>> exceptionDays){
        String validityBitSequence = "";
        LocalDate sartDateParsed = LocalDate.parse(startDate, compactDateFormatter);
        LocalDate endDateParsed = LocalDate.parse(endDate, compactDateFormatter);
        int dayOfWeekNumber;
        long diffInDays = ChronoUnit.DAYS.between(sartDateParsed, endDateParsed);
        //Added this code to handle cases where sartDateParsed = endDateParsed, which is evaluated as diff days = 0 with the result that validityBitSequence is not calculated
        diffInDays = (diffInDays != 0) ? diffInDays : 1;

        LocalDate day = sartDateParsed; 
        String exceptionType = null;
        for(int i=0; i<diffInDays; i++) {  
            //getDayOfWeek retuns values from 1 to 7 corresponding to the days from monday to sunday
            //the -1 is added to match the weekdaysBitList list size wich contains the validty for the weekdays starting from the index 0 = mondday; index 1 = tuesday and so on
            dayOfWeekNumber = day.getDayOfWeek().getValue() - 1;      
        
            if(exceptionDays != null) {
                for(Map<String, String> ex : exceptionDays) {
                    if(LocalDate.parse(ex.get("date"), compactDateFormatter).equals(day)){
                        exceptionType = ex.get("exception_type");                        
                        break;
                    }
                    else
                        exceptionType = null;
                }    
                if(exceptionType == null)
                    validityBitSequence += weekdaysBitList.get(dayOfWeekNumber);  
                else
                    validityBitSequence += (exceptionType.equals("2")) ? "0" : "1";
            }
            else
                validityBitSequence += weekdaysBitList.get(dayOfWeekNumber);
              
            day = day.plusDays(1);
        }

        return validityBitSequence;
    }

    /**
     * Given a Unix timestamp (seconds since epoch) and a time string (HH:mm:ss),
     * returns a new ISO date-time string with the time part replaced by the given time.
     * If HH >= 24, the date is incremented by one day and HH is reduced by 24.
     * @param unixTimestamp The date as a Unix timestamp (seconds since epoch)
     * @param timeStr The time string in format HH:mm:ss (can be >= 24)
     * @return ISO date-time string (yyyy-MM-dd'T'HH:mm:ss)
     */
    public static String setDateWithTime(String unixTimestamp, String timeStr) {
        if (unixTimestamp == null || timeStr == null) return null;
        try {
            long epochSeconds = Long.parseLong(unixTimestamp);
            ZoneId zone = ZoneId.systemDefault();
            LocalDate date = Instant.ofEpochSecond(epochSeconds).atZone(zone).toLocalDate();
            String[] timeParts = timeStr.split(":");
            int hour = Integer.parseInt(timeParts[0]);
            int minute = Integer.parseInt(timeParts[1]);
            int second = Integer.parseInt(timeParts[2]);
            if (hour >= 24) {
                date = date.plusDays(1);
                hour = hour - 24;
            }
            LocalTime time = LocalTime.of(hour, minute, second);
            LocalDateTime dateTime = LocalDateTime.of(date, time);
            ZonedDateTime zonedDateTime = dateTime.atZone(zone);
            return zonedDateTime.format(formatterOutputTimeZone);
        } catch (Exception e) {
            System.out.println("Error while processing datetime [" + unixTimestamp + "," + timeStr + "]: " + e.getMessage());
            return null;
        }
    }

    /**calculates the journey duration and returns it in the format PThhHmmMssS
     * @param arrivalTime arrival time to the last stop
     * @param departureTime departure time from the first stop
     */
    public static String getJourneyDuration(String arrivalTime, String departureTime) {
        try {
            if(arrivalTime != null && arrivalTime.length() > 0 && 
               departureTime != null && departureTime.length() > 0) {

                arrivalTime = normalizeTime(arrivalTime);
                departureTime = normalizeTime(departureTime);
                DateTimeFormatter formatter = DateTimeFormatter.ofPattern("HH:mm:ss");        
                
                LocalTime startTime = LocalTime.parse(departureTime, formatter);
                LocalTime endTime = LocalTime.parse(arrivalTime, formatter);
                
                Duration duration = Duration.between(startTime, endTime);

                // If the duration is negative, it means that the end time is the next day
                if (duration.isNegative()) {
                    //Add a day to handle the case of duration beyond midnight
                    duration = duration.plusDays(1);             
                }    
                long ore = duration.toHours();
                long minuti = duration.toMinutes() % 60;
                long secondi = duration.getSeconds() % 60;
                return String.format("PT%02dH%02dM%02dS", ore, minuti, secondi);
            }
            else{
                return "Not available";
            }
        }
        catch(DateTimeParseException ex){
            return "Invalid time specified";
        }

    }

    /**
     * Converts a string representing seconds into a duration string in the format PT#H#M#S.
     * @param secondsStr String representing the number of seconds.
     * @return Duration string in ISO-8601 format (e.g., PT1H2M3S), or null if input is invalid.
     */
    public static String getISODuration(String secondsStr) {
        try {
            long seconds = Long.parseLong(secondsStr);
            Duration duration = Duration.ofSeconds(seconds);
            long hours = duration.toHours();
            long minutes = duration.toMinutes() % 60;
            long secs = duration.getSeconds() % 60;
            return String.format("PT%dH%dM%dS", hours, minutes, secs);
        } catch (Exception e) {
            System.out.println("Error while processing duration [" + secondsStr + "]: " + e.getMessage());
            return null;
        }
    }

    /**
     * Converts the date string in a date wiht the time zone (yyyy-MM-dd'T'HH:mm:ss.SSSXXX) 
     * @param dateString String date to convert if null it the current date is taken must be in the format yyyymmdd
     * @param isTimeEndDay Boolean value that if false add to the date the time at the start of the daty "00:00:00.000" if true add the time at the end of the day "23:59:59.999"
     * @return String date converted
     */
    public static String getFormattedDateWithTimeZone(String dateString, boolean isTimeEndDay) {
        ZonedDateTime zonedDateTime;
        if (dateString != null && !dateString.isEmpty()) {
            DateTimeFormatter inputFormatter = DateTimeFormatter.ofPattern("yyyyMMdd");
            LocalDate localDate = LocalDate.parse(dateString, inputFormatter);
            if(isTimeEndDay) {
                LocalDateTime localDateTime = localDate.atTime(23, 59, 59, 999_000_000);
                zonedDateTime = localDateTime.atZone(ZoneId.systemDefault());
            }
            else {
                zonedDateTime = localDate.atStartOfDay(ZoneId.systemDefault()); 
            }
            
        } else {
            zonedDateTime = ZonedDateTime.now();
        }
        return zonedDateTime.format(formatterOutputTimeZone);
    }

    // Get current date with timeZone
    public static String getCurrentFormattedDateWithTimeZone() {
        ZonedDateTime now = ZonedDateTime.now(); // Data e ora attuale con fuso orario
        return now.format(formatterOutputTimeZone);
    }

    // Retrieve date shifted forward a number of years specified by the parameter yearsToShift
    public static String getDateYearShiftedWithTimeZone(String dateString, int yearsToShift) {
        ZonedDateTime dateTime = ZonedDateTime.parse(dateString, formatterOutputTimeZone);
        ZonedDateTime oneYearLater = dateTime.plus(yearsToShift, ChronoUnit.YEARS);
        return oneYearLater.format(formatterOutputTimeZone);
    }

    /**
     * Retrieve the date shifted by the ammount of seconds specified
     * @param dateString    String representing the date to shift, must be in the format yyyy-MM-dd'T'HH:mm:ss
     * @param secondToShift Number of second to shift the date forward 
     * @return              String representing the shifted data by the specified amount of seconds in the format yyyy-MM-dd'T'HH:mm:ss
     */
    public static String getShiftedDate(String dateString, long secondToShift){
        LocalDateTime date = LocalDateTime.parse(dateString, formatterOutput);
        LocalDateTime dateShifted = date.plusSeconds(secondToShift);
        return dateShifted.format(formatterOutput);
    }

    /**
     * Converts a Unix timestamp (in seconds) to an ISO date-time string in the system's default time zone.
     * @param timestamp The Unix timestamp as a string.
     * @return The formatted date-time string in ISO format, or null if the input is invalid.
     */
    public String unixDateToISO(String timestamp) {
        try {
            long unixTimestamp = Long.parseLong(timestamp);
            ZonedDateTime zonedDateTime = Instant.ofEpochSecond(unixTimestamp).atZone(ZoneId.systemDefault());
            return zonedDateTime.format(formatterOutputTimeZone);
        } catch(Exception e) {
            System.out.println("Error while processing unix timestamp [" + timestamp + "]: " + e.getMessage());
            return null;
        }
    }

    /**
     * Returns the current date-time string in ISO format with timezone.
     * @return Current date-time string with timezone
     */
    public String getTimestamp() {
        return ZonedDateTime.now().format(formatterOutputTimeZone);
    }

    /**
     * Returns a formatted date-time string for the given date and time components in ISO format with timezone.
     * @param year Year
     * @param month Month
     * @param dayOfMonth Day of month
     * @param hour Hour
     * @param minute Minute
     * @return Formatted date-time string with timezone
     */
    public String getFormattedDate(int year, int month, int dayOfMonth, int hour, int minute) {
        LocalDateTime dt = LocalDateTime.of(year, month, dayOfMonth, hour, minute);
        return dt.format(formatterOutputTimeZone);
    }

    /**
     * Converts a GTFS date string (yyyyMMdd) to ISO date format (yyyy-MM-dd).
     * @param dateString Date string in yyyyMMdd format
     * @return Date string in yyyy-MM-dd format
     */
    public String formatGTFSDate(String dateString) {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyyMMdd");
        DateTimeFormatter formatterOutput = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        return LocalDate.parse(dateString, formatter).format(formatterOutput);
    }
   
    /**
     * Truncates an ISO date-time string to only the date part (yyyy-MM-dd).
     * @param dateString ISO date-time string
     * @return Date part as string, or null if input is null
     */
    public static String truncateDateTime(String dateString) {    
        if (dateString != null)
            return dateString.split("T")[0];
        else
            return null;
    }

    /**
     * Checks if the stopHeadsign indicates a change of destination display.
     * @param stopHeadsign The stop headsign string
     * @return "true" if not null or empty, "false" otherwise
     */
    public static String isChangeOfDestinationDisplay(String stopHeadsign) {        
        if (stopHeadsign == null)
            return "false";
        if (stopHeadsign.equals(""))
            return "false";
        return "true";
    }

    /**
     * Returns "1" if the hour in the time string is >= 24, otherwise null.
     * @param timeParam Time string in HH:mm:ss format
     * @return "1" if hour >= 24, null otherwise
     */
    public static String getDayOffset(String timeParam) {    
        try {
            String[] date = timeParam.split(":");
            int hour = Integer.parseInt(date[0]);
            if (hour >= 24) {
                return "1";
            }
        } catch (NumberFormatException e) {
            return null;
        }
        return null;
    }

    /**
     * Normalizes a time string by reducing hours >= 24 to the next day and formatting as HH:mm:ss.
     * @param timeParam Time string in HH:mm:ss format
     * @return Normalized time string, or null if invalid
     */
    public static String normalizeTime(String timeParam) {
        try {
            String[] date = timeParam.split(":");
            int hour = Integer.parseInt(date[0]);
            if (hour >= 24) {
                String h = Integer.toString(hour-24);
                if (hour < 34)
                    h = "0" + h;
                return h + ":" + date[1] + ":" + date[2];
            }
        } catch (Exception e) {
            return null;
        }
        return timeParam;
    }

    /**
     * Generates a random UUID string.
     * @return Random UUID as string
     */
    public static String generateUUID() {
        UUID uuid = UUID.randomUUID();
        return uuid.toString();
    }

    /**
     * Returns the current Unix timestamp in seconds as a string.
     * @return Current Unix timestamp in seconds
     */
    public static String getCurrentUnixTimestamp() {  
        long unixTimestampSeconds = Instant.now().getEpochSecond();
        return String.valueOf(unixTimestampSeconds);
    }

}
