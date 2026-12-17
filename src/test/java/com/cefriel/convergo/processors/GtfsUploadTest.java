package com.cefriel.convergo.processors;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;

import org.apache.camel.Exchange;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.builder.AdviceWith;
import org.apache.camel.component.seda.SedaComponent;
import org.apache.camel.impl.DefaultCamelContext;
import org.apache.camel.model.ToDynamicDefinition;
import org.apache.camel.support.DefaultExchange;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.xml.sax.InputSource;

import com.cefriel.convergo.Utils;
import com.cefriel.convergo.Utils.ConversionStatus;
import com.cefriel.convergo.routesbuilder.DataProcessingRouteBuilder;
import com.google.gson.JsonParser;
import com.google.transit.realtime.GtfsRealtime.FeedEntity;
import com.google.transit.realtime.GtfsRealtime.FeedHeader;
import com.google.transit.realtime.GtfsRealtime.FeedMessage;
import com.google.transit.realtime.GtfsRealtime.TripDescriptor;
import com.google.transit.realtime.GtfsRealtime.VehiclePosition;

class GtfsUploadTest {
    @TempDir Path root;
    private Path config;
    private String operator;
    private DefaultCamelContext context;
    private ProducerTemplate producer;
    private ConcurrentMap<String, ConversionStatus> statuses;

    @BeforeEach
    void startCamel() throws Exception {
        // The Docker build excludes local maps. Use a unique file alongside any existing configuration.
        Path maps = Files.createDirectories(Path.of(Utils.EXTERNAL_MAPS_FOLDER_PATH));
        config = Files.createTempFile(maps, "map_gtfs_test_", ".txt");
        operator = config.getFileName().toString().substring("map_".length()).replace(".txt", "");
        Files.writeString(config, """
                feed_id:%s
                country_code:IT
                local_code:piemonte
                gtfs_url_vehicle:https://example.invalid/vehicle
                """.formatted(operator));
        context = new DefaultCamelContext();
        Properties properties = new Properties();
        properties.setProperty("app.gtfs.feed.folder", root.resolve("feeds").toString());
        properties.setProperty("app.netex.conversion.folder", root.resolve("netex").toString());
        properties.setProperty("app.error.folder", root.resolve("errors").toString());
        properties.setProperty("app.template.folder", root.resolve("templates").toString());
        context.getPropertiesComponent().setOverrideProperties(properties);
        Utils.loadChimeraBeans(context);
        Utils.initGlobalVariableConversionStatus(context);
        statuses = GtfsUpload.statuses(new DefaultExchange(context));
        context.getComponent("seda", SedaComponent.class).setDefaultPollTimeout(50);
        context.addRoutes(new DataProcessingRouteBuilder());
        // Keep the real protobuf and SIRI processing, substituting only the remote GTFS-RT service.
        byte[] realtime = FeedMessage.newBuilder()
                .setHeader(FeedHeader.newBuilder().setGtfsRealtimeVersion("2.0").setTimestamp(1799328000))
                .addEntity(FeedEntity.newBuilder().setId("V").setVehicle(VehiclePosition.newBuilder()
                        .setTrip(TripDescriptor.newBuilder().setRouteId("METROU")).setTimestamp(1799328000)))
                .build().toByteArray();
        AdviceWith.adviceWith(context, "gtfs_processing", false, route ->
                route.weaveByType(ToDynamicDefinition.class).replace().setBody(route.constant(realtime)));
        context.start();
        producer = context.createProducerTemplate();
    }

    @AfterEach
    void closeCamel() throws Exception {
        try {
            if (context != null) {
                context.close();
            }
        } finally {
            if (config != null) {
                Files.deleteIfExists(config);
            }
        }
    }

    @Test
    void subsequentUploadDoesNotInheritCalendarExceptionsOrFares() throws Exception {
        var first = feed("First");
        first.put("calendar_dates.txt", "service_id,date,exception_type\nD,20270106,2\n");
        first.put("fare_attributes.txt", "fare_id,price,currency_type,payment_method,transfers,agency_id\nFARE_A,1.50,EUR,0,0,A\n");
        first.put("fare_rules.txt", "fare_id,route_id\nFARE_A,METROU\n");
        String id = upload(first, "");
        String xml = result(id).get(id + ".xml");
        assertTrue(xml.contains("<ValidDayBits>110"));
        assertTrue(xml.contains("FARE_A"));
        assertClean();

        String next = upload(feed("Second"), "");
        String clean = result(next).get(next + ".xml");
        assertTrue(clean.contains("<ValidDayBits>111"));
        assertTrue(clean.contains("Second"));
        assertFalse(clean.contains("FARE_A"));
        assertFalse(clean.contains("First"));
        byte[] download = producer.requestBodyAndHeader("direct:retrieveNetexConverted", null,
                Utils.REST_NETEX_CONVERSION_ID_PARAM, next, byte[].class);
        assertArrayEquals(Files.readAllBytes(archive(next)), download);
        try (var versions = Files.list(root.resolve("feeds/.siri").resolve(operator))) {
            var snapshots = versions.toList();
            assertEquals(1, snapshots.size());
            try (var files = Files.list(snapshots.get(0))) {
                assertEquals(Set.of("routes.txt", "stops.txt", "trips.txt", "stop_times.txt"),
                        Set.copyOf(files.map(file -> file.getFileName().toString()).toList()));
            }
        }
        assertClean();
    }

    @Test
    void simultaneousUploadsOfTheSameFeedReturnSeparateArchives() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var ready = new CyclicBarrier(2);
        try {
            var a = pool.submit(() -> {
                ready.await(5, TimeUnit.SECONDS);
                return upload(feed("Alpha"), "");
            });
            var b = pool.submit(() -> {
                ready.await(5, TimeUnit.SECONDS);
                return upload(feed("Beta"), "");
            });
            String alpha = a.get(10, TimeUnit.SECONDS);
            String beta = b.get(10, TimeUnit.SECONDS);
            assertNotEquals(alpha, beta);
            String first = result(alpha).get(alpha + ".xml");
            String second = result(beta).get(beta + ".xml");
            assertTrue(first.contains("Alpha") && !first.contains("Beta"));
            assertTrue(second.contains("Beta") && !second.contains("Alpha"));
            assertClean();
        } finally {
            pool.shutdownNow();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "frames", "lines"})
    void datesAloneDefineAServiceWithAnInactiveGap(String split) throws Exception {
        var files = feed("Sparse");
        files.remove("calendar.txt");
        files.put("calendar_dates.txt", "service_id,date,exception_type\nD,20270108,1\nD,20270106,1\n");
        assertCalendar(result(upload(files, split)), "2027-01-06", "2027-01-08",
                new Period("D", "2027-01-06", "2027-01-08", "101"));
    }

    @Test
    void singleAdditionDefinesAOneDayService() throws Exception {
        var files = feed("One day");
        files.remove("calendar.txt");
        files.put("calendar_dates.txt", "service_id,date,exception_type\nD,20270106,1\n");
        assertCalendar(result(upload(files, "")), "2027-01-06", "2027-01-06",
                new Period("D", "2027-01-06", "2027-01-06", "1"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "frames", "lines"})
    void weeklyExceptionsAndAdditionalServicesShareOneCalendar(String split) throws Exception {
        var files = feed("Mixed");
        files.merge("trips.txt", "METROU,EXTRA,T2,End,0\n", String::concat);
        files.merge("stop_times.txt", "T2,09:00:00,09:00:00,S1,1\nT2,09:10:00,09:10:00,S2,2\n", String::concat);
        files.put("calendar_dates.txt", """
                service_id,date,exception_type
                EXTRA,20270104,1
                D,20270110,2
                EXTRA,20270106,1
                """);
        assertCalendar(result(upload(files, split)), "2027-01-04", "2027-01-10",
                new Period("D", "2027-01-04", "2027-01-10", "1111110"),
                new Period("EXTRA", "2027-01-04", "2027-01-06", "101"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "frames", "lines"})
    void additionsExtendValidityWithoutExtendingTheWeeklyRule(String split) throws Exception {
        var files = feed("Extended");
        files.put("calendar_dates.txt", """
                service_id,date,exception_type
                D,20270112,1
                D,20270106,2
                D,20270102,1
                D,20270101,2
                D,20270113,2
                """);
        assertCalendar(result(upload(files, split)), "2027-01-02", "2027-01-12",
                new Period("D", "2027-01-02", "2027-01-12", "10110111101"));
    }

    private record Period(String service, String start, String end, String bits) {}

    private void assertCalendar(Map<String, String> archive, String start, String end, Period... periods)
            throws Exception {
        var parser = DocumentBuilderFactory.newInstance().newDocumentBuilder();
        var xpath = XPathFactory.newInstance().newXPath();
        // Split archives place journeys and their referenced day types in different documents.
        var combined = parser.newDocument();
        var root = combined.appendChild(combined.createElement("archive"));
        for (String xml : archive.values()) {
            var doc = parser.parse(new InputSource(new StringReader(xml)));
            assertTrue(xpath.evaluate("//ValidBetween/FromDate", doc).startsWith(start + "T00:00:00"));
            assertTrue(xpath.evaluate("//ValidBetween/ToDate", doc).startsWith(end + "T23:59:59"));
            root.appendChild(combined.importNode(doc.getDocumentElement(), true));
        }
        assertEquals(1, combined.getElementsByTagName("ServiceCalendar").getLength());
        assertEquals(start, xpath.evaluate("//ServiceCalendar/FromDate", combined));
        assertEquals(end, xpath.evaluate("//ServiceCalendar/ToDate", combined));
        for (String tag : Set.of("DayType", "UicOperatingPeriod", "DayTypeAssignment", "ServiceJourney")) {
            assertEquals(periods.length, combined.getElementsByTagName(tag).getLength(), tag);
        }
        for (int i = 0; i < periods.length; i++) {
            Period p = periods[i];
            String suffix = ":" + operator + ":" + p.service();
            String day = "IT:ITC1:DayType" + suffix;
            String period = "IT:ITC1:UicOperatingPeriod" + suffix;
            String path = "//UicOperatingPeriod[@id='" + period + "']";
            assertEquals(p.start() + "T00:00:00", xpath.evaluate(path + "/FromDate", combined));
            assertEquals(p.end() + "T23:59:59", xpath.evaluate(path + "/ToDate", combined));
            assertEquals(p.bits(), xpath.evaluate(path + "/ValidDayBits", combined));
            assertEquals(p.service(), xpath.evaluate("//DayType[@id='" + day + "']/Name", combined));
            String assignment = "//DayTypeAssignment[@order='" + (i + 1) + "']";
            assertEquals(day, xpath.evaluate(assignment + "/DayTypeRef/@ref", combined));
            assertEquals(period, xpath.evaluate(assignment + "/OperatingPeriodRef/@ref", combined));
            assertEquals("1", xpath.evaluate("count(//ServiceJourney/dayTypes/DayTypeRef[@ref='" + day + "'])", combined));
        }
        assertClean();
    }

    @Test
    void overlappingSplitsCanFinishInReverseOrderWithoutDeletingEachOthersFiles() throws Exception {
        CountDownLatch firstReady = new CountDownLatch(1);
        CountDownLatch resumeFirst = new CountDownLatch(1);
        AdviceWith.adviceWith(context, "netexConversion", false, route -> {
            route.replaceFromWith("seda:executeNetexConversion?concurrentConsumers=2");
            route.weaveAddFirst().process(exchange -> {
                GtfsUpload job = exchange.getMessage().getBody(GtfsUpload.class);
                if ("frames".equals(job.split())) {
                    firstReady.countDown();
                    if (!resumeFirst.await(20, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timeout waiting for the second conversion");
                    }
                }
            });
        });

        var older = feed("Older");
        older.put("calendar_dates.txt", "service_id,date,exception_type\nD,20270106,2\n");
        String first = upload(older, "frames");
        try {
            assertTrue(firstReady.await(5, TimeUnit.SECONDS));
            var newer = feed("Newer");
            newer.merge("routes.txt", "EXTRA,A,Extra,Another line,3\n", String::concat);
            String second = upload(newer, "lines");
            assertNotEquals(first, second);
            var lines = result(second);
            assertEquals(Set.of("commons.xml", "line-METROU.xml", "line-EXTRA.xml"), lines.keySet());
            assertTrue(lines.get("commons.xml").contains("<ValidDayBits>111"));
            assertTrue(lines.get("line-METROU.xml").contains("Newer"));
            assertFalse(lines.get("line-EXTRA.xml").contains("Newer"));
            assertTrue(lines.get("line-EXTRA.xml").contains("Another line"));
            assertEquals(Utils.NETEX_CONVERSION_STATUS_PROGRESS, statuses.get(first).status());
            assertTrue(siri().contains("<PublishedLineName>Newer</PublishedLineName>"));
        } finally {
            resumeFirst.countDown();
        }

        var frames = result(first);
        assertEquals(6, frames.size());
        assertTrue(frames.get("ServiceCalendarFrame.xml").contains("<ValidDayBits>110"));
        assertTrue(frames.get("ServiceFrame.xml").contains("Older"));
        assertFalse(frames.get("ServiceFrame.xml").contains("Newer"));
        assertTrue(siri().contains("<PublishedLineName>Newer</PublishedLineName>"));
        assertClean();
    }

    @Test
    void invalidEntryAfterValidTableCleansUpWithoutStartingAConversion() throws Exception {
        var files = feed("Partial");
        files.put("../outside.txt", "invalid");
        Exchange response = request(files, "");
        assertEquals(400, response.getMessage().getHeader(Exchange.HTTP_RESPONSE_CODE, Integer.class));
        assertTrue(statuses.isEmpty());
        assertClean();
    }

    @Test
    void failedQueueSubmissionCleansUpAndReleasesTheId() throws Exception {
        context.getRouteController().stopRoute("netexConversion");
        Exchange response = request(feed("Unqueued"), "");
        assertEquals(500, response.getMessage().getHeader(Exchange.HTTP_RESPONSE_CODE, Integer.class));
        assertTrue(statuses.isEmpty());
        assertClean();
    }

    @Test
    void netexOnlyMapRetainsNoStaticTables() throws Exception {
        Files.writeString(config, "feed_id:" + operator + "\nlocal_code:piemonte\n");
        result(upload(feed("Netex"), ""));
        assertFalse(Files.exists(root.resolve("feeds")));
        assertClean();
    }

    @Test
    void dedicatedSiriFeedTakesPrecedenceAndIsNeverUpdatedByAnUpload() throws Exception {
        Path directory = Files.createDirectories(root.resolve("feeds").resolve(operator));
        Path routes = directory.resolve("routes.txt");
        String current = feed("Current").get("routes.txt");
        Files.writeString(routes, current);
        String id = upload(feed("Future"), "");
        assertTrue(result(id).get(id + ".xml").contains("Future"));
        assertTrue(siri().contains("<PublishedLineName>Current</PublishedLineName>"));
        assertEquals(current, Files.readString(routes));
        assertFalse(Files.exists(directory.resolve("stops.txt")));
        assertFalse(Files.exists(root.resolve("feeds/.siri")));
        assertClean();
    }

    @Test
    void aNewStaticDirectoryOverridesAnExistingSnapshotEvenIfATableIsMissing() throws Exception {
        result(upload(feed("Fallback"), ""));
        assertTrue(siri().contains("<PublishedLineName>Fallback</PublishedLineName>"));
        Path directory = Files.createDirectories(root.resolve("feeds").resolve(operator));
        assertFalse(siri().contains("<PublishedLineName>"));
        Files.writeString(directory.resolve("routes.txt"), feed("Mounted").get("routes.txt"));
        assertTrue(siri().contains("<PublishedLineName>Mounted</PublishedLineName>"));
        assertClean();
    }

    @Test
    void failedConversionRemovesPartialOutputAndKeepsPreviousSiriData() throws Exception {
        result(upload(feed("Good"), ""));
        var invalid = feed("Invalid");
        invalid.put("feed_info.txt", "feed_start_date\nbad-date\n");
        String id = upload(invalid, "frames");
        assertEquals(Utils.NETEX_CONVERTED_STATUS_ERROR, awaitCompletion(id).status());
        assertFalse(Files.exists(archive(id)));
        assertTrue(siri().contains("<PublishedLineName>Good</PublishedLineName>"));
        assertClean();
    }

    private String siri() {
        Exchange exchange = producer.request("direct:processGtfs", request -> {
            request.getMessage().setHeader("CamelHttpUri", "/convergo/siri-vm/" + operator);
            request.getMessage().setHeader("feed", operator);
            request.getMessage().setHeader("gtfs", "true");
        });
        String body = exchange.getMessage().getBody(String.class);
        assertNull(exchange.getProperty(Exchange.EXCEPTION_CAUGHT), body);
        return body;
    }

    private Exchange request(Map<String, String> files, String split) throws IOException {
        byte[] zip = zip(files);
        return producer.request("direct:processGtfsFeeds", exchange -> {
            exchange.getMessage().setHeader("feed", operator);
            exchange.getMessage().setHeader("split", split);
            exchange.getMessage().setBody(zip);
        });
    }

    private String upload(Map<String, String> files, String split) throws IOException {
        Exchange response = request(files, split);
        String body = response.getMessage().getBody(String.class);
        assertNull(response.getProperty(Exchange.EXCEPTION_CAUGHT), body);
        String id = JsonParser.parseString(body).getAsJsonObject().get("details").getAsString();
        assertTrue(id.matches(operator + "_[0-9]+"), body);
        return id;
    }

    private ConversionStatus awaitCompletion(String id) throws InterruptedException {
        long deadline = System.nanoTime() + 15_000_000_000L;
        while (Utils.NETEX_CONVERSION_STATUS_PROGRESS.equals(statuses.get(id).status())) {
            assertTrue(System.nanoTime() < deadline, "Timed out waiting for " + id);
            Thread.sleep(10);
        }
        return statuses.get(id);
    }

    private Path archive(String id) {
        return root.resolve("netex").resolve(operator).resolve(id + ".zip");
    }

    private Map<String, String> result(String id) throws Exception {
        ConversionStatus status = awaitCompletion(id);
        assertEquals(Utils.NETEX_CONVERSION_STATUS_CONVERTED, status.status(), status.conversionInfo());
        Map<String, String> xml = new HashMap<>();
        try (ZipFile zip = new ZipFile(archive(id).toFile())) {
            for (ZipEntry file : zip.stream().toList()) {
                xml.put(file.getName(), new String(zip.getInputStream(file).readAllBytes(), UTF_8));
            }
        }
        return xml;
    }

    private void assertClean() throws IOException {
        try (var files = Files.walk(root)) {
            assertTrue(files.noneMatch(path -> path.getFileName().toString().startsWith(".pending-")));
        }
        try (var files = Files.list(root.resolve("netex").resolve(operator))) {
            assertTrue(files.allMatch(file -> file.toString().endsWith(".zip")));
        }
    }

    private static byte[] zip(Map<String, String> files) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var output = new ZipOutputStream(bytes)) {
            for (var entry : files.entrySet()) {
                output.putNextEntry(new ZipEntry(entry.getKey()));
                output.write(entry.getValue().getBytes(UTF_8));
                output.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private static Map<String, String> feed(String name) {
        Map<String, String> files = new LinkedHashMap<>();
        files.put("agency.txt", "agency_id,agency_name,agency_url,agency_timezone,agency_lang\nA,Agency,https://example.org,Europe/Rome,it\n");
        files.put("routes.txt", "route_id,agency_id,route_short_name,route_long_name,route_type\nMETROU,A," + name + ",Trip " + name + ",3\n");
        files.put("stops.txt", "stop_id,stop_name,stop_lat,stop_lon,location_type\nS1,Start,46.070,11.120,0\nS2,End,46.080,11.125,0\n");
        files.put("trips.txt", "route_id,service_id,trip_id,trip_headsign,direction_id\nMETROU,D,T1,End,0\n");
        files.put("stop_times.txt", "trip_id,arrival_time,departure_time,stop_id,stop_sequence\nT1,08:00:00,08:00:00,S1,1\nT1,08:10:00,08:10:00,S2,2\n");
        files.put("calendar.txt", "service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date\nD,1,1,1,1,1,1,1,20270104,20270110\n");
        return files;
    }
}
