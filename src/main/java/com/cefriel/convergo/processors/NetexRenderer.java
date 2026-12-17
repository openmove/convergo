package com.cefriel.convergo.processors;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import com.cefriel.convergo.ConvergoFunctions;
import com.cefriel.convergo.Utils;
import com.cefriel.template.TemplateExecutor;
import com.cefriel.template.TemplateMap;
import com.cefriel.template.io.xml.XMLFormatter;

/** A single Chimera mapping context per conversion, with fresh options for each output. */
final class NetexRenderer {
    private final TemplateExecutor executor = new TemplateExecutor(true, false, false, new XMLFormatter());
    private final GtfsUpload upload;
    private final ConvergoFunctions functions;
    private final Path template;

    NetexRenderer(GtfsUpload upload, Path source) throws Exception {
        this.upload = upload;
        this.functions = new ConvergoFunctions(upload.input());
        // Chimera writes <template>.tmp.vm when trimming. Never share that scratch file.
        Path copy = Files.copy(source, upload.workspace().resolve(Utils.TEMPLATE_NETEX_FILE_NAME));
        Path trimmed = executor.trimTemplate(copy);
        // Velocity's file loader resolves names relative to the working directory.
        template = Path.of("").toAbsolutePath().relativize(trimmed.toAbsolutePath());
    }

    void render() throws Exception {
        Files.createDirectory(upload.output());
        if (Utils.NETEX_SPLIT_STRATEGY_FRAMES.equals(upload.split())) {
            for (String frame : Utils.NETEX_FRAMES) {
                TemplateMap map = withoutFrames();
                map.put(frame, "true");
                render(frame.substring("add".length()), map);
            }
        } else if (Utils.NETEX_SPLIT_STRATEGY_LINES.equals(upload.split())) {
            TemplateMap commons = new TemplateMap(upload.config());
            commons.put(Utils.NETEX_CONTROL_VARIABLE_SERVICE_FRAME, "false");
            commons.put(Utils.NETEX_CONTROL_VARIABLE_TIME_TABLE_FRAME, "false");
            render("commons", commons);

            var routes = ConvergoFunctions.getDataframeFromCSV(upload.input().resolve(Utils.GTFS_ROUTES_FILE).toString());
            for (String route : ConvergoFunctions.getMap(routes, "route_id").keySet()) {
                TemplateMap map = withoutFrames();
                map.put(Utils.NETEX_CONTROL_VARIABLE_SERVICE_FRAME, "true");
                map.put(Utils.NETEX_CONTROL_VARIABLE_TIME_TABLE_FRAME, "true");
                map.put(Utils.NETEX_FILTER_ROUTE_PARAMETER, route);
                render("line-" + route.replaceAll("[:/\\\\ ]", "_"), map);
            }
        } else {
            render(upload.id(), new TemplateMap(upload.config()));
        }
    }

    private TemplateMap withoutFrames() {
        TemplateMap map = new TemplateMap(upload.config());
        for (String frame : Utils.NETEX_FRAMES) {
            map.put(frame, "false");
        }
        return map;
    }

    private void render(String name, TemplateMap map) throws Exception {
        map.put("gtfsDirectory", upload.input().toString());
        executor.executeMapping(Map.of(), template, upload.output().resolve(name + ".xml"), functions, map);
    }
}
