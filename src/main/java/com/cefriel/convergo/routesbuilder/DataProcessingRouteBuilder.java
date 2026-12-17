package com.cefriel.convergo.routesbuilder;

import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Path;
import java.util.zip.ZipException;

import org.apache.camel.Exchange;
import org.apache.camel.LoggingLevel;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.http.base.HttpOperationFailedException;

import com.cefriel.convergo.Utils;
import com.cefriel.convergo.Utils.ConversionStatus;
import com.cefriel.convergo.Utils.RestResponse;
import com.cefriel.convergo.processors.GtfsParserProcessor;
import com.cefriel.convergo.processors.GtfsUpload;
import com.cefriel.convergo.processors.NetexConversionProcessor;
import com.cefriel.convergo.processors.ParseSiriUrlsProcessor;
import com.cefriel.convergo.processors.SiriGtfs;
import com.cefriel.template.TemplateMap;
import com.google.gson.Gson;
import com.google.transit.realtime.GtfsRealtime.FeedMessage;
public class DataProcessingRouteBuilder extends RouteBuilder{

	@Override
	public void configure() throws Exception {

		// Set the default error handler to log errors
		onException(HttpOperationFailedException.class)
	        .handled(true)
	        .setBody(simple("${exception.stacktrace}"))
	        .to("direct:logErrors")
	        .process(exchange->{
	        	HttpOperationFailedException httpException = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, HttpOperationFailedException.class);   		
	           	exchange.getIn().setBody(httpException.getResponseBody());	           
	        	exchange.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, String.valueOf(httpException.getStatusCode()));
	    	})	
	        .setHeader(Exchange.CONTENT_TYPE, constant("application/json"))
	        .log(LoggingLevel.ERROR,"Exception occurred:\n${exception.stacktrace}");  
		
		onException(Exception.class)
			.handled(true)
			.setBody(simple("${exception.stacktrace}"))
	        .to("direct:logErrors")
	        .process(exchange->{
	        	Exception exception = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);	                   		
	        	exchange.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, "500");
	        	exchange.getIn().setBody(exception.getMessage());
	    	})
	        .setHeader(Exchange.CONTENT_TYPE, constant("text/plain"))
	        .log(LoggingLevel.ERROR,"Exception occurred:\n${exception.stacktrace}");
		
		from("direct:logErrors")
			.routeId("log_errors")
			.setHeader("errorfilePath", simple("${date:now:yyyy_MM_dd}/errors.txt"))
			.to("file:{{app.error.folder}}/?fileName=${header.errorfilePath}&fileExist=Append&appendChars=\\\\n");
        
		SiriGtfs siri = new SiriGtfs(Path.of(getContext().resolvePropertyPlaceholders("{{app.gtfs.feed.folder}}")));
		from("direct:processGtfs")
	    	.routeId("gtfs_processing")
	    	.process(new ParseSiriUrlsProcessor())
	    	.removeHeaders("*")
	    	.setHeader(Exchange.HTTP_METHOD, constant("GET"))
	    	//Check if token is required for the GTFS data request
	    	.choice()	
			    .when(simple("${exchangeProperty."+Utils.MAP_KEY_GTFS_URL_AUTH_REQUIRED+"} == 'true'"))
			    .setHeader("Authorization", simple("${exchangeProperty."+Utils.MAP_KEY_GTFS_URL_AUTH_TOKEN+"}")) 
			.end()
			.toD("${exchangeProperty."+Utils.CAMEL_PROPERTY_GTFS_URL+"}")			
			.unmarshal().protobuf(FeedMessage.getDefaultInstance())
			.process(new GtfsParserProcessor())
			.convertBodyTo(String.class)
			.log("Starting lifting process...")
			.process(siri)
			.setHeader(Exchange.CONTENT_TYPE, constant("application/xml"));

		// Submit only the prepared job. The HTTP exchange and upload stream stay on this route.
		ProducerTemplate conversions = getContext().createProducerTemplate();
		getContext().addService(conversions);
		from("direct:processGtfsFeeds")
			.id("netexGtfsFeedProcessing")
			.process(exchange -> {
				String operatorId = exchange.getIn().getHeader(Utils.REST_GTFS_OPERATOR_PARAM, String.class);
				TemplateMap map;
				try {
					// Jetty strips path parameters from {feed}, so "a;b" would silently select feed "a".
					String uri = exchange.getIn().getHeader(Exchange.HTTP_URI, String.class);
					if (uri != null && uri.contains(";")) {
						throw new IllegalArgumentException("Unexpected path parameter");
					}
					map = Utils.getNetexConfig(operatorId);
				} catch (IllegalArgumentException e) {
					throw uploadError(exchange, Utils.HTTP_STATUS_CODE_BAD_REQUEST, "Invalid feed identifier!",
							"Use 1-200 ASCII letters, digits, underscores, periods or hyphens. The first character cannot be a period.");
				} catch (IOException | SecurityException e) {
					log.error("Cannot load NeTEx map for feed {}", operatorId, e);
					throw uploadError(exchange, Utils.HTTP_STATUS_CODE_INTERNAL_SERVER_ERROR, "Invalid feed configuration!",
							"Check the feed map format, feed_id and read permissions.");
				}

				InputStream body = exchange.getMessage().getBody(InputStream.class);
				if (body == null) {
					throw invalidArchive(exchange);
				}
				GtfsUpload upload = GtfsUpload.prepare(exchange, map);
				try {
					upload.extract(body);
					conversions.sendBody("seda:executeNetexConversion?failIfNoConsumers=true", upload);
				} catch (Exception e) {
					GtfsUpload.statuses(exchange).remove(upload.id());
					upload.close();
					if (e instanceof ZipException || e instanceof EOFException || e instanceof FileAlreadyExistsException) {
						throw invalidArchive(exchange);
					}
					throw e;
				}

				exchange.setProperty(Utils.CAMEL_PROPERTY_NETEX_CONVERSION_ID, upload.id());
			})
		    .setHeader(Exchange.CONTENT_TYPE, constant("application/json"))
		    .setBody(simple(new Gson().toJson(new RestResponse(Utils.HTTP_STATUS_CODE_SUCCESS, 
		    												  "GTFS feeds for [${header."+Utils.REST_GTFS_OPERATOR_PARAM+"}] loaded correctly and conversion started. The conversion may take time. Check the status with the dedicated REST API using the conversion ID",
		    												  "${exchangeProperty."+Utils.CAMEL_PROPERTY_NETEX_CONVERSION_ID+"}"))));
				
		/**
		 * EXECUTE THE CONVERSION WITH MAPPING TEMPLATE
		 */
		from("seda:executeNetexConversion")
			.id("netexConversion")
			.process(new NetexConversionProcessor(siri));

		/**
		 * RETRIEVE THE CONVERSION STATUS OR THE NETEX CONVERTED FILE IF READY
		 */
		from("direct:retrieveNetexConverted")
			.id("retrieveNetexConverted")
			.process(exchange ->{
				String conversionId = exchange.getIn().getHeader(Utils.REST_NETEX_CONVERSION_ID_PARAM,String.class);
				
				ConversionStatus conversionStatus = GtfsUpload.statuses(exchange).get(conversionId);
				if (conversionStatus != null) {
					exchange.setProperty("status", conversionStatus.status());
					exchange.setProperty("conversionError", conversionStatus.conversionInfo());
				} else {
					exchange.getIn().setHeader(Exchange.CONTENT_TYPE, constant("application/json"));
		    		throw new HttpOperationFailedException(exchange.getIn().getHeader("CamelHttpUri",String.class), 
	    												   Utils.HTTP_STATUS_CODE_NOT_FOUND, null, null, null, 
	    												   new Gson().toJson(new RestResponse(Utils.HTTP_STATUS_CODE_NOT_FOUND, "No conversion found!", "Specified conversion ID: ["+conversionId+"]")));	
				}
			})
			.choice()
				//Conversion in progress
				.when(simple("${exchange.getProperty('status')} == '"+Utils.NETEX_CONVERSION_STATUS_PROGRESS+"'"))	
					.setBody(simple(new Gson().toJson(new RestResponse(Utils.HTTP_STATUS_CODE_SUCCESS, "The NeTEx conversion is still in progress....", "Conversion ID: [${header." + Utils.REST_NETEX_CONVERSION_ID_PARAM + "}]"))))
				 	.removeHeaders("*")
				 	.setHeader(Exchange.CONTENT_TYPE, constant("application/json"))
				//Conversion error
			 	.when(simple("${exchange.getProperty('status')} == '"+Utils.NETEX_CONVERTED_STATUS_ERROR+"'"))
					.process(exchange -> {
						String id = exchange.getIn().getHeader(Utils.REST_NETEX_CONVERSION_ID_PARAM, String.class);
						exchange.getMessage().setBody(new Gson().toJson(new RestResponse(
								Utils.HTTP_STATUS_CODE_INTERNAL_SERVER_ERROR,
								"The NeTEx conversion with conversion ID: [" + id + "] has failed",
								"Error: [" + exchange.getProperty("conversionError") + "]")));
					})
				 	.removeHeaders("*")
				 	.setHeader(Exchange.HTTP_RESPONSE_CODE, constant(Utils.HTTP_STATUS_CODE_INTERNAL_SERVER_ERROR))
				 	.setHeader(Exchange.CONTENT_TYPE, constant("application/json"))
				//Conversion success
				.otherwise()	
					.process(exchange ->{
						//Retrieve operator id from conversion id
						String conversionId = exchange.getIn().getHeader(Utils.REST_NETEX_CONVERSION_ID_PARAM,String.class);
						String operatorId =  conversionId.substring(0, conversionId.lastIndexOf(Utils.CONVERSION_ID_NAME_SEPARATOR));

						String outputFolder = exchange.getContext().resolvePropertyPlaceholders("{{app.netex.conversion.folder}}") + "/" + operatorId;

						if(!new File(outputFolder).exists()) {
							throw new HttpOperationFailedException(exchange.getIn().getHeader("CamelHttpUri",String.class),
									   Utils.HTTP_STATUS_CODE_NOT_FOUND, null, null, null,
									   new Gson().toJson(new RestResponse(Utils.HTTP_STATUS_CODE_NOT_FOUND, "No conversion found!", "Specified conversion ID: ["+conversionId+"]")));
						}

						exchange.setProperty(Utils.CAMEL_PROPERTY_NETEX_CONVERSION_FOLDER, outputFolder);
					})
					.pollEnrich().simple("file:${exchangeProperty." + Utils.CAMEL_PROPERTY_NETEX_CONVERSION_FOLDER + "}?fileName=${header." + Utils.REST_NETEX_CONVERSION_ID_PARAM + "}.zip&noop=true&idempotent=false").timeout(5000)	           
					.setHeader(Exchange.FILE_NAME, simple("${header."  +Utils.REST_NETEX_CONVERSION_ID_PARAM + "}.zip"))
	                .setHeader("Content-Disposition", simple("attachment"))
	                .setHeader("Content-Type", constant("application/zip"))
					.setHeader(Exchange.HTTP_RESPONSE_CODE, constant(Utils.HTTP_STATUS_CODE_SUCCESS))
			.end();		
	}

	private static HttpOperationFailedException invalidArchive(Exchange exchange) {
		return uploadError(exchange, Utils.HTTP_STATUS_CODE_BAD_REQUEST, "No GTFS feeds received!",
				"Check that you have sent a valid zip file with GTFS feeds!");
	}

	private static HttpOperationFailedException uploadError(Exchange exchange, int status, String message, String details) {
		return new HttpOperationFailedException(exchange.getIn().getHeader("CamelHttpUri", String.class),
				status, null, null, null, new Gson().toJson(new RestResponse(status, message, details)));
	}
}
