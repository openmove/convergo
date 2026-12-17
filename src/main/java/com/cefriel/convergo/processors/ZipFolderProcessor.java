package com.cefriel.convergo.processors;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.apache.camel.Exchange;
import org.apache.camel.Processor;
import org.apache.commons.io.FileUtils;

import com.cefriel.convergo.Utils;

public class ZipFolderProcessor implements Processor {

    @Override
    public void process(Exchange exchange) throws IOException {
        Path input = Path.of(exchange.getProperty(Utils.CAMEL_PROPERTY_NETEX_CONVERSION_FOLDER, String.class));
        String id = exchange.getProperty(Utils.CAMEL_PROPERTY_NETEX_CONVERSION_ID, String.class);
        zip(input, input.resolveSibling(id + ".zip"));
        FileUtils.deleteDirectory(input.toFile());
    }

    static void zip(Path input, Path archive) throws IOException {
        try (var files = Files.list(input);
             var zip = new ZipOutputStream(Files.newOutputStream(archive, StandardOpenOption.CREATE_NEW))) {
            for (Path file : files.toList()) {
                zip.putNextEntry(new ZipEntry(file.getFileName().toString()));
                Files.copy(file, zip);
                zip.closeEntry();
            }
        }
    }
}
