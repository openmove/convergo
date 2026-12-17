package com.cefriel.convergo.processors;

import com.cefriel.convergo.Utils;
import org.apache.camel.Exchange;
import org.apache.camel.impl.DefaultCamelContext;
import org.apache.camel.support.DefaultExchange;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ZipFolderProcessorTest {
    @TempDir
    Path output;

    @Test
    void createsOnlyTheRequestedArchive() throws Exception {
        Path other = Files.createDirectories(output.resolve("tu_2")).resolve("commons.xml");
        Files.writeString(other, "another conversion");
        try (var context = new DefaultCamelContext()) {
            new ZipFolderProcessor().process(conversion(context));
        }

        try (var zip = new ZipFile(output.resolve("tu_1.zip").toFile())) {
            assertEquals(1, zip.size());
            assertNotNull(zip.getEntry("commons.xml"));
        }
        assertFalse(Files.exists(output.resolve("tu_1")));
        assertEquals("another conversion", Files.readString(other));
    }

    @Test
    void removesPartialArchiveWhenAnEntryFails() throws Exception {
        try (var context = new DefaultCamelContext()) {
            Exchange exchange = conversion(context);
            // Both files would produce the same entry in the flat ZIP.
            Path nested = Files.createDirectory(output.resolve("tu_1/nested"));
            Files.writeString(nested.resolve("commons.xml"), "duplicate");
            assertThrows(IOException.class, () -> new ZipFolderProcessor().process(exchange));
        }
        assertFalse(Files.exists(output.resolve("tu_1.zip")));
        assertFalse(Files.exists(output.resolve("tu_1")));
    }

    @Test
    void propagatesArchiveFailureWithoutReplacingAnExistingResult() throws Exception {
        Path existing = Files.writeString(output.resolve("tu_1.zip"), "previous result");
        try (var context = new DefaultCamelContext()) {
            Exchange exchange = conversion(context);
            assertThrows(IOException.class, () -> new ZipFolderProcessor().process(exchange));
        }
        assertEquals("previous result", Files.readString(existing));
        assertFalse(Files.exists(output.resolve("tu_1")));
    }

    private Exchange conversion(DefaultCamelContext context) throws IOException {
        Path dir = Files.createDirectory(output.resolve("tu_1"));
        Files.writeString(dir.resolve("commons.xml"), "<PublicationDelivery/>");
        Exchange exchange = new DefaultExchange(context);
        exchange.setProperty(Utils.CAMEL_PROPERTY_NETEX_CONVERSION_ID, "tu_1");
        exchange.setProperty(Utils.CAMEL_PROPERTY_NETEX_CONVERSION_FOLDER, dir.toString());
        return exchange;
    }
}
