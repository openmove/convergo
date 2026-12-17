package com.cefriel.convergo.processors;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import org.apache.camel.Exchange;
import org.apache.camel.Processor;
import org.apache.commons.io.FileUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.cefriel.component.MaptTemplateBean;
import com.cefriel.convergo.ConvergoFunctions;
import com.cefriel.convergo.Utils;
import com.cefriel.rdf.MaptTemplateProcessor;
import com.cefriel.template.TemplateMap;
import com.cefriel.util.ChimeraResourceBean;

/** A dedicated static feed takes precedence over the last successful upload for SIRI. */
public class SiriGtfs implements Processor {
    private static final Logger LOG = LoggerFactory.getLogger(SiriGtfs.class);
    private static final List<String> TABLES = List.of("routes.txt", "stops.txt", "trips.txt", "stop_times.txt");

    private static final List<String> SIRI_URLS = List.of(Utils.MAP_KEY_GTFS_URL_VEHICLE,
            Utils.MAP_KEY_GTFS_URL_UPDATE, Utils.MAP_KEY_GTFS_URL_ALERT);

    private final Path feeds;
    private final ConcurrentHashMap<String, ReentrantReadWriteLock> locks = new ConcurrentHashMap<>();

    public SiriGtfs(Path feeds) {
        this.feeds = feeds;
    }

    private Path staticFeed(TemplateMap map) {
        return feeds.resolve(map.get("feed_id").toLowerCase(Locale.ROOT));
    }

    private ReentrantReadWriteLock lockFor(String feed) {
        return locks.computeIfAbsent(feed, ignored -> new ReentrantReadWriteLock());
    }

    void publish(GtfsUpload upload) throws IOException {
        TemplateMap map = upload.config();
        if (SIRI_URLS.stream().allMatch(key -> map.getOrDefault(key, "").isBlank())
                || Files.isDirectory(staticFeed(map))) {
            return;
        }

        Path snapshots = feeds.resolve(".siri").resolve(upload.feed());
        Files.createDirectories(snapshots);
        // Stage on the snapshot filesystem. Only the final directory rename needs the write lock.
        Path staged = Files.createTempDirectory(snapshots, ".pending-");
        try {
            for (String table : TABLES) {
                Path file = upload.input().resolve(table);
                if (Files.exists(file)) {
                    Files.move(file, staged.resolve(table));
                }
            }
            publishSnapshot(upload, snapshots, staged);
        } finally {
            FileUtils.deleteDirectory(staged.toFile());
        }
    }

    private void publishSnapshot(GtfsUpload upload, Path snapshots, Path staged) throws IOException {
        var lock = lockFor(upload.feed()).writeLock();
        lock.lock();
        try {
            Path previous = latest(snapshots);
            // An older upload may finish after a newer one.
            if (previous != null && Long.parseLong(previous.getFileName().toString()) >= upload.timestamp()) {
                return;
            }
            Files.move(staged, snapshots.resolve(Long.toString(upload.timestamp())));
            if (previous != null) {
                try {
                    FileUtils.deleteDirectory(previous.toFile());
                } catch (IOException e) {
                    LOG.warn("Unable to remove old SIRI snapshot {}", previous, e);
                }
            }
        } finally {
            lock.unlock();
        }
    }

    private Path latest(Path snapshots) throws IOException {
        if (!Files.isDirectory(snapshots)) {
            return null;
        }
        try (var versions = Files.list(snapshots)) {
            return versions.filter(path -> path.getFileName().toString().matches("[0-9]+"))
                    .max(Comparator.comparingLong(path -> Long.parseLong(path.getFileName().toString())))
                    .orElse(null);
        }
    }

    @Override
    public void process(Exchange exchange) throws Exception {
        TemplateMap map = exchange.getProperty(Utils.CAMEL_PROPERTY_TEMPLATE_MAP_BEAN, TemplateMap.class);
        if (!map.containsKey(Utils.SIRI_ENRICH_WITH_GTFS_VARIABLE)) {
            render(exchange, map);
            return;
        }

        String feed = exchange.getProperty(Utils.REST_GTFS_OPERATOR_PARAM, String.class);
        // Pin one version across all CSV reads, including when a new conversion finishes.
        var lock = lockFor(feed).readLock();
        lock.lock();
        try {
            // Select a directory once. Never fill gaps in a mounted timetable from an upload.
            Path configured = staticFeed(map);
            Path snapshot = Files.isDirectory(configured) ? null : latest(feeds.resolve(".siri").resolve(feed));
            map.put("gtfsDirectory", (snapshot == null ? configured : snapshot).toString());
            render(exchange, map);
        } finally {
            lock.unlock();
        }
    }

    private void render(Exchange exchange, TemplateMap map) throws Exception {
        String template = exchange.getProperty(Utils.CAMEL_PROPERTY_TEMPLATE_SELECTION, String.class);
        MaptTemplateBean options = new MaptTemplateBean();
        options.setTemplate(exchange.getContext().getRegistry().lookupByNameAndType(template, ChimeraResourceBean.class));
        options.setTemplateMap(map);
        options.setCustomFunctions(new ConvergoFunctions());
        options.setFormat("xml");
        options.setFir(true);
        MaptTemplateProcessor.execute(exchange, options, "json", MaptTemplateProcessor.templateExecutor(exchange, options));
    }
}
