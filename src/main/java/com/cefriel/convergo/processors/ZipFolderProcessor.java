package com.cefriel.convergo.processors;

import com.cefriel.convergo.Utils;
import org.apache.camel.Exchange;
import org.apache.camel.Processor;
import org.apache.commons.io.FileUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class ZipFolderProcessor implements Processor {

    @Override
    public void process(Exchange exchange) throws Exception {
        Path directory = Path.of(exchange.getProperty(Utils.CAMEL_PROPERTY_NETEX_CONVERSION_FOLDER, String.class));
        String conversionId = exchange.getProperty(Utils.CAMEL_PROPERTY_NETEX_CONVERSION_ID, String.class);
        // Keep partial archives in the conversion's own directory until the ZIP has closed.
        Path pending = directory.resolve(conversionId + ".zip");
        try {
            zip(directory, pending);
            Files.move(pending, directory.resolveSibling(pending.getFileName()));
        } finally {
            FileUtils.deleteDirectory(directory.toFile());
        }
    }

    static void zip(Path directory, Path pending) throws IOException {
        try (var zip = new ZipOutputStream(Files.newOutputStream(pending, StandardOpenOption.CREATE_NEW));
             var files = Files.walk(directory)) {
            var entries = files.filter(Files::isRegularFile).filter(path -> !path.equals(pending)).iterator();
            while (entries.hasNext()) {
                Path file = entries.next();
                zip.putNextEntry(new ZipEntry(file.getFileName().toString()));
                Files.copy(file, zip);
                zip.closeEntry();
            }
        }
    }
}
