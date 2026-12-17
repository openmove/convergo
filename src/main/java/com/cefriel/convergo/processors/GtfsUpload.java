package com.cefriel.convergo.processors;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ConcurrentMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;

import org.apache.camel.Exchange;
import org.apache.commons.io.FileUtils;

import com.cefriel.convergo.Utils;
import com.cefriel.convergo.Utils.ConversionStatus;
import com.cefriel.template.TemplateMap;

/** Owns the files from the start of extraction until the asynchronous conversion finishes. */
public record GtfsUpload(String feed, long timestamp, String split, TemplateMap config,
                         Path workspace, Path archive) implements AutoCloseable {

    public String id() {
        return feed + Utils.CONVERSION_ID_NAME_SEPARATOR + timestamp;
    }

    public Path input() {
        return workspace.resolve("input");
    }

    public Path output() {
        return workspace.resolve("output");
    }

    @SuppressWarnings("unchecked")
    public static ConcurrentMap<String, ConversionStatus> statuses(Exchange exchange) {
        return exchange.getContext().getRegistry().lookupByNameAndType(
                Utils.CAMEL_GLOBAL_VARIABLE_CONVERSION_STATUS_MAP, ConcurrentMap.class);
    }

    public static GtfsUpload prepare(Exchange exchange, TemplateMap config) throws IOException {
        String feed = exchange.getMessage().getHeader(Utils.REST_GTFS_OPERATOR_PARAM, String.class);
        String split = exchange.getMessage().getHeader(Utils.REST_NETEX_CONVERSION_SPLIT_QUERY_PARAM, String.class);
        Path feeds = Path.of(exchange.getContext().resolvePropertyPlaceholders("{{app.gtfs.feed.folder}}"));
        Path destination = Path.of(exchange.getContext().resolvePropertyPlaceholders("{{app.netex.conversion.folder}}"), feed);
        Files.createDirectories(feeds);
        Files.createDirectories(destination);

        ConcurrentMap<String, ConversionStatus> statuses = statuses(exchange);
        // Keep the public feed_timestamp format, including for arrivals in the same millisecond.
        for (long timestamp = System.currentTimeMillis(); ; timestamp++) {
            String id = feed + Utils.CONVERSION_ID_NAME_SEPARATOR + timestamp;
            Path archive = destination.resolve(id + ".zip");
            if (Files.exists(archive) || statuses.putIfAbsent(id,
                    new ConversionStatus(Utils.NETEX_CONVERSION_STATUS_PROGRESS, "")) != null) {
                continue;
            }

            try {
                Path workspace = Files.createTempDirectory(feeds, ".upload-");
                return new GtfsUpload(feed, timestamp, split, config, workspace, archive);
            } catch (IOException | RuntimeException e) {
                statuses.remove(id);
                throw e;
            }
        }
    }

    public void extract(InputStream source) throws IOException {
        Files.createDirectory(input());
        try (ZipInputStream zip = new ZipInputStream(source)) {
            ZipEntry entry = zip.getNextEntry();
            if (entry == null) {
                throw new ZipException("Empty or invalid GTFS archive");
            }
            do {
                String name = entry.getName();
                if (name.isBlank() || name.contains("/") || name.contains("\\")
                        || name.equals(".") || name.equals("..") || name.contains(":")) {
                    throw new ZipException("GTFS files must be at the root of the archive");
                }
                // Files.copy also rejects duplicate entries instead of overwriting them.
                Files.copy(zip, input().resolve(name));
            } while ((entry = zip.getNextEntry()) != null);
        }
    }

    @Override
    public void close() throws IOException {
        FileUtils.deleteDirectory(workspace.toFile());
    }
}
