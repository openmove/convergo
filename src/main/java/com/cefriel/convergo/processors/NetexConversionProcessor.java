package com.cefriel.convergo.processors;

import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.camel.Exchange;
import org.apache.camel.Processor;

import com.cefriel.convergo.Utils;
import com.cefriel.convergo.Utils.ConversionStatus;

public class NetexConversionProcessor implements Processor {
    private final SiriGtfs siri;

    public NetexConversionProcessor(SiriGtfs siri) {
        this.siri = siri;
    }

    @Override
    public void process(Exchange exchange) throws Exception {
        GtfsUpload upload = exchange.getMessage().getMandatoryBody(GtfsUpload.class);
        var statuses = GtfsUpload.statuses(exchange);
        boolean archived = false;
        try (upload) {
            Path template = Path.of(exchange.getContext().resolvePropertyPlaceholders("{{app.template.folder}}"),
                    Utils.TEMPLATE_NETEX_FILE_NAME);
            new NetexRenderer(upload, template).render();
            Path zip = upload.workspace().resolve(upload.id() + ".zip");
            ZipFolderProcessor.zip(upload.output(), zip);
            Files.move(zip, upload.archive());
            archived = true;
            siri.publish(upload);
        } catch (Exception e) {
            if (archived) {
                try {
                    Files.deleteIfExists(upload.archive());
                } catch (Exception cleanup) {
                    e.addSuppressed(cleanup);
                }
            }
            statuses.put(upload.id(), new ConversionStatus(Utils.NETEX_CONVERTED_STATUS_ERROR, e.getMessage()));
            throw e;
        }
        statuses.put(upload.id(), new ConversionStatus(Utils.NETEX_CONVERSION_STATUS_CONVERTED, ""));
    }
}
