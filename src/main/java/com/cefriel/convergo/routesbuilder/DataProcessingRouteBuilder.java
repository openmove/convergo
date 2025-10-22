package com.cefriel.convergo.routesbuilder;

import java.io.File;
import java.io.InputStream;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.cefriel.convergo.ConvergoFunctions;
import com.cefriel.util.ResourceAccessor;
import org.apache.camel.Exchange;
import org.apache.camel.LoggingLevel;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.http.base.HttpOperationFailedException;
import org.apache.camel.model.dataformat.ZipFileDataFormat;

import com.cefriel.convergo.Utils;
import com.cefriel.convergo.Utils.ConversionStatus;
import com.cefriel.convergo.Utils.RestResponse;
import com.cefriel.convergo.processors.GtfsParserProcessor;
import com.cefriel.convergo.processors.ParseSiriUrlsProcessor;
import com.cefriel.convergo.processors.ZipFolderProcessor;
import com.cefriel.template.TemplateMap;
import com.cefriel.util.ChimeraResourceBean;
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
        
		from("direct:processGtfs")    
	    	.routeId("gtfs_processing")
	    	.process(new ParseSiriUrlsProcessor())
			.process(exchange -> {
						// Set option to enrich with GTFS data
						String mapBeanName = exchange.getProperty(Utils.CAMEL_PROPERTY_OPERATOR_MAP_BEAN_NAME, String.class);
						ChimeraResourceBean crb = exchange.getContext().getRegistry().lookupByNameAndType(mapBeanName, ChimeraResourceBean.class);
						TemplateMap templateMap = new TemplateMap(ResourceAccessor.open(crb, exchange), false);

						String gtfsParam = exchange.getMessage().getHeader(Utils.REST_SIRI_GTFS_PARAM, String.class);
						if (gtfsParam.equalsIgnoreCase("true"))
							templateMap.put(Utils.SIRI_ENRICH_WITH_GTFS_VARIABLE, "true");

						String templateMapBeanName = mapBeanName + "-" + exchange.getExchangeId();
						exchange.setProperty(Utils.CAMEL_PROPERTY_TEMPLATE_MAP_BEAN, templateMapBeanName);
						exchange.getContext().getRegistry().bind(templateMapBeanName, templateMap);
					}
			)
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
			.toD("mapt://json?template=#bean:${exchangeProperty."+Utils.CAMEL_PROPERTY_TEMPLATE_SELECTION+"}" +
					"&templateMap=#bean:${exchangeProperty."+Utils.CAMEL_PROPERTY_TEMPLATE_MAP_BEAN+"}" +
					Utils.CONVERGO_FUNCTION_CHIMERA_QUERY_PATH +
					"&format=xml")			
			.setHeader(Exchange.CONTENT_TYPE, constant("application/xml"));
		
		/**
		 * EXTRACT GTFS FEED FROM ZIP FILE, SAVE THE FEEDS AND START THE ASYNC NETEX CONVERSION
		 */
		ZipFileDataFormat zipFile = new ZipFileDataFormat();
		zipFile.setUsingIterator("true");

		from("direct:processGtfsFeeds")
			.id("netexGtfsFeedProcessing")
			//Check if map exists for the specified feed
			.process(exchange->{
	        	String operatorId = exchange.getIn().getHeader(Utils.REST_GTFS_OPERATOR_PARAM, String.class);

				//Retrieve and set property of request conversion type
				String type = exchange.getIn().getHeader(Utils.REST_NETEX_CONVERSION_SPLIT_QUERY_PARAM, String.class);
				exchange.setProperty(Utils.CAMEL_PROPERTY_NETEX_CONVERSION_REQUEST_TYPE, type);

	    		TemplateMap map = Utils.getConfigFromMap(operatorId, Utils.MAP_COMMON_FILE_PATH);
	    		if (map == null) {
	    			throw new HttpOperationFailedException(exchange.getIn().getHeader("CamelHttpUri",String.class), 
	    												   Utils.HTTP_STATUS_CODE_NOT_FOUND, null, null, null, 
	    												   new Gson().toJson(new RestResponse(Utils.HTTP_STATUS_CODE_NOT_FOUND, "No map found for the specified feed!", "Specified feed ["+operatorId+"]")));
	    		}	
	    		
	    		if(exchange.getIn().getBody() == null) {
	    			throw new HttpOperationFailedException(exchange.getIn().getHeader("CamelHttpUri",String.class), 
	    												   Utils.HTTP_STATUS_CODE_BAD_REQUEST, null, null, null, 
	    												   new Gson().toJson(new RestResponse(Utils.HTTP_STATUS_CODE_BAD_REQUEST, "No GTFS feeds received!", "Check that you have sent a valid zip file with GTFS feeds!")));
	    		}
			})
			//Unzip feeds and save on file system
		    .unmarshal(zipFile)
		    .split(bodyAs(Iterator.class)).streaming()
		        .process(exchange -> {
		        	String operatorId = exchange.getIn().getHeader(Utils.REST_GTFS_OPERATOR_PARAM, String.class);		
		        	
					String feedFolder = exchange.getContext().resolvePropertyPlaceholders("{{app.gtfs.feed.folder}}");
		            String fileName = exchange.getIn().getHeader("zipFileName", String.class);		            
		            exchange.setProperty("fileName", fileName);
		            
		            InputStream fileContent = exchange.getIn().getBody(InputStream.class);
		            String uploadDirectory = feedFolder + "/" + operatorId + "/";
		            
		            Utils.saveGtfsFeeds(fileContent, uploadDirectory, fileName);
		        })
		    .end()
		    .process(exchange ->{
		    	String operatorId = exchange.getIn().getHeader(Utils.REST_GTFS_OPERATOR_PARAM, String.class);
		    	
	    		//Create chimera bean for the operator map
	    		String mapBeanName = Utils.MAP_COMMON_FILE_PATH + operatorId;
	    		String mapFile = Utils.EXTERNAL_MAPS_FOLDER_PATH + Utils.MAP_COMMON_FILE_PATH + operatorId + Utils.MAP_FILE_EXTENSION;	    
	    		if(exchange.getContext().getRegistry().lookupByName(mapBeanName) == null) {
	    			getContext().getRegistry().bind(mapBeanName, new ChimeraResourceBean("file://" + mapFile, null));	    		
	    		}
	    		exchange.setProperty(Utils.CAMEL_PROPERTY_OPERATOR_MAP_NETEX_BEAN_NAME, mapBeanName);

	            String conversionId = operatorId + Utils.CONVERSION_ID_NAME_SEPARATOR + new Date().getTime();

	            //Set netex conversion output folder
	            String outputFolder = exchange.getContext().resolvePropertyPlaceholders("{{app.netex.conversion.folder}}")
						+ "/" + operatorId + "/" + conversionId;

	            File outputFolderDir = new File(outputFolder);
				if (!outputFolderDir.exists()) {
					outputFolderDir.mkdirs();
				}	            
				exchange.setProperty(Utils.CAMEL_PROPERTY_NETEX_CONVERSION_FOLDER, outputFolder);
				
				//Set conversion status "PROGRESS" for the specific request
	            @SuppressWarnings("unchecked")
	            ConcurrentHashMap<String, Utils.ConversionStatus> map = exchange.getContext().getRegistry().lookupByNameAndType(Utils.CAMEL_GLOBAL_VARIABLE_CONVERSION_STATUS_MAP, ConcurrentHashMap.class);
                map.put(conversionId, new ConversionStatus(Utils.NETEX_CONVERSION_STATUS_PROGRESS,""));
	            exchange.setProperty(Utils.CAMEL_PROPERTY_NETEX_CONVERSION_ID, conversionId);
				
		    })
		    .wireTap("seda:executeNetexConversion")
		    .setHeader(Exchange.CONTENT_TYPE, constant("application/json"))
		    .setBody(simple(new Gson().toJson(new RestResponse(Utils.HTTP_STATUS_CODE_SUCCESS, 
		    												  "GTFS feeds for [${header."+Utils.REST_GTFS_OPERATOR_PARAM+"}] loaded correctly and conversion started. The conversion may take time. Check the status with the dedicated REST API using the conversion ID",
		    												  "${exchangeProperty."+Utils.CAMEL_PROPERTY_NETEX_CONVERSION_ID+"}"))));
				
		/**
		 * EXECUTE THE CONVERSION WITH MAPPING TEMPLATE
		 */
		from("seda:executeNetexConversion")
			.id("netexConversion")
			.setBody(simple(""))
			.onException(Exception.class)
		        .handled(true)
		        .setBody(simple("${exception.stacktrace}"))
		        .to("direct:logErrors")
		        .log(LoggingLevel.ERROR, "Specific Exception occurred: ${exception.stacktrace}")
		        .setHeader(Exchange.HTTP_RESPONSE_CODE, constant("500"))
		        .setBody(simple("Error occurred during netex conversion"))
		        .process(exchange ->{
		        	//Set error status on the conversion map for the conversion id that failed the netex conversion
		        	Exception caughtException = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
		        	String exceptionMessage =  caughtException != null ? caughtException.getMessage() : "No information available";		        	
		        	String conversionId = exchange.getProperty(Utils.CAMEL_PROPERTY_NETEX_CONVERSION_ID, String.class);   
		        	@SuppressWarnings("unchecked")
					ConcurrentHashMap<String, ConversionStatus> map = exchange.getContext().getRegistry().lookupByNameAndType(Utils.CAMEL_GLOBAL_VARIABLE_CONVERSION_STATUS_MAP, ConcurrentHashMap.class);
	                map.put(conversionId, new ConversionStatus(Utils.NETEX_CONVERTED_STATUS_ERROR, exceptionMessage));
		        })
		    .end()		    
		    .choice()
			//CASE SPLIT CONVERSION by FRAMES
			.when(simple("${exchange.getProperty('" + Utils.CAMEL_PROPERTY_NETEX_CONVERSION_REQUEST_TYPE + "')} == '"+ Utils.NETEX_SPLIT_STRATEGY_FRAMES + "'"))
				.log("Starting split netex conversion for each frame for id: [${exchangeProperty." + Utils.CAMEL_PROPERTY_NETEX_CONVERSION_ID + "}]")
				.process(exchange -> {
							String mapBeanName = exchange.getProperty(Utils.CAMEL_PROPERTY_OPERATOR_MAP_NETEX_BEAN_NAME, String.class);
							ChimeraResourceBean crb = exchange.getContext().getRegistry().lookupByNameAndType(mapBeanName, ChimeraResourceBean.class);
							TemplateMap templateMap = new TemplateMap(ResourceAccessor.open(crb, exchange), false);

							for(String frame : Utils.NETEX_FRAMES)
								templateMap.put(frame, "false");

							String templateMapBeanName = mapBeanName + "-" + exchange.getExchangeId();
							exchange.setProperty(Utils.CAMEL_PROPERTY_TEMPLATE_MAP_BEAN, templateMapBeanName);
							exchange.getContext().getRegistry().bind(templateMapBeanName, templateMap);

							exchange.getMessage().setBody(Utils.NETEX_FRAMES);
						}
				)
				.split(body())
					.process(exchange -> {
						String frame = exchange.getIn().getBody(String.class);
						String templateMapBeanName = exchange.getProperty(Utils.CAMEL_PROPERTY_TEMPLATE_MAP_BEAN, String.class);
						TemplateMap templateMap = exchange.getContext().getRegistry().lookupByNameAndType(templateMapBeanName, TemplateMap.class);
						for(String f : Utils.NETEX_FRAMES)
							templateMap.put(f, "false");
						templateMap.put(frame, "true");
						exchange.getContext().getRegistry().bind(templateMapBeanName, templateMap);

						String frameFilename = frame.replace("add", "");
						exchange.getIn().setHeader(Utils.CAMEL_HEADER_FRAME_FILENAME, frameFilename);
					})
					.log("Starting conversion for frame: [${header." + Utils.CAMEL_HEADER_FRAME_FILENAME + "}]")
					.toD("mapt://?template=#bean:" + Utils.TEMPLATE_NETEX_BEAN_NAME +
							"&templateMap=#bean:${exchangeProperty."+Utils.CAMEL_PROPERTY_TEMPLATE_MAP_BEAN+"}" +
							Utils.CONVERGO_FUNCTION_CHIMERA_QUERY_PATH +
							"&trimTemplate=true" +
							"&fileName=${exchangeProperty." + Utils.CAMEL_PROPERTY_NETEX_CONVERSION_FOLDER + "}/${header." + Utils.CAMEL_HEADER_FRAME_FILENAME + "}.xml"
							+ "&format=xml")
				.end()
			.endChoice()
			// CASE SPLIT CONVERSION by LINE
			.when(simple("${exchange.getProperty('" + Utils.CAMEL_PROPERTY_NETEX_CONVERSION_REQUEST_TYPE + "')} == '"+ Utils.NETEX_SPLIT_STRATEGY_LINES + "'"))
				.log("Starting split netex conversion for each line for id: [${exchangeProperty." + Utils.CAMEL_PROPERTY_NETEX_CONVERSION_ID + "}]")
				.process(exchange -> {
					String mapBeanName = exchange.getProperty(Utils.CAMEL_PROPERTY_OPERATOR_MAP_NETEX_BEAN_NAME, String.class);
					ChimeraResourceBean crb = exchange.getContext().getRegistry().lookupByNameAndType(mapBeanName, ChimeraResourceBean.class);
					TemplateMap templateMap = new TemplateMap(ResourceAccessor.open(crb, exchange), false);

					templateMap.put("addServiceFrame", "false");
					templateMap.put("addTimeTableFrame", "false");

					String templateMapBeanName = mapBeanName + "-" + exchange.getExchangeId();
					exchange.setProperty(Utils.CAMEL_PROPERTY_TEMPLATE_MAP_BEAN, templateMapBeanName);
					exchange.getContext().getRegistry().bind(templateMapBeanName, templateMap);
				})
				.log("Starting conversion for commons")
				.toD("mapt://?template=#bean:" + Utils.TEMPLATE_NETEX_BEAN_NAME +
						"&templateMap=#bean:${exchangeProperty."+Utils.CAMEL_PROPERTY_TEMPLATE_MAP_BEAN+"}" +
						Utils.CONVERGO_FUNCTION_CHIMERA_QUERY_PATH +
						"&trimTemplate=true" +
						"&fileName=${exchangeProperty." + Utils.CAMEL_PROPERTY_NETEX_CONVERSION_FOLDER + "}/commons.xml"
						+ "&format=xml")
				.process(exchange -> {
							String operatorId = exchange.getIn().getHeader(Utils.REST_GTFS_OPERATOR_PARAM, String.class);
							String feedsFolder = exchange.getContext().resolvePropertyPlaceholders("{{app.gtfs.feed.folder}}");
							List<Map<String, String>> routes = ConvergoFunctions.getDataframeFromCSV(feedsFolder + "/" + operatorId + "/" + Utils.GTFS_ROUTES_FILE);
							Map<String, Map<String, String>> routesMap = ConvergoFunctions.getMap(routes, "route_id");
							exchange.getMessage().setBody(routesMap.keySet());
						}
				)
				.split(body())
					.process(exchange -> {
						String routeId = exchange.getIn().getBody(String.class);
						String templateMapBeanName = exchange.getProperty(Utils.CAMEL_PROPERTY_TEMPLATE_MAP_BEAN, String.class);
						TemplateMap templateMap = exchange.getContext().getRegistry().lookupByNameAndType(templateMapBeanName, TemplateMap.class);
						for(String f : Utils.NETEX_FRAMES)
							templateMap.put(f, "false");
						templateMap.put(Utils.NETEX_CONTROL_VARIABLE_SERVICE_FRAME, "true");
						templateMap.put(Utils.NETEX_CONTROL_VARIABLE_TIME_TABLE_FRAME, "true");
						templateMap.put(Utils.NETEX_FILTER_ROUTE_PARAMETER, routeId);
						exchange.getContext().getRegistry().bind(templateMapBeanName, templateMap);

						String lineFilename = "line-" + routeId.replace(":", "_").replace("/", "_").replace(" ", "_");
						exchange.getIn().setHeader(Utils.CAMEL_HEADER_FRAME_FILENAME, lineFilename);
					})
					.log("Starting conversion for line: [${header." + Utils.CAMEL_HEADER_FRAME_FILENAME + "}]")
					.toD("mapt://?template=#bean:" + Utils.TEMPLATE_NETEX_BEAN_NAME +
							"&templateMap=#bean:${exchangeProperty."+Utils.CAMEL_PROPERTY_TEMPLATE_MAP_BEAN+"}" +
							Utils.CONVERGO_FUNCTION_CHIMERA_QUERY_PATH +
							"&trimTemplate=true" +
							"&fileName=${exchangeProperty." + Utils.CAMEL_PROPERTY_NETEX_CONVERSION_FOLDER + "}/${header." + Utils.CAMEL_HEADER_FRAME_FILENAME + "}.xml"
							+ "&format=xml")
				.end()
			.endChoice()
			//CASE NORMAL CONVERSION
			.otherwise()
				.log("Starting netex conversion with id: [${exchangeProperty."+Utils.CAMEL_PROPERTY_NETEX_CONVERSION_ID+"}]")
				.toD("mapt://?template=#bean:" + Utils.TEMPLATE_NETEX_BEAN_NAME  +
						"&keyValuePairs=#bean:" + "${exchangeProperty." + Utils.CAMEL_PROPERTY_OPERATOR_MAP_NETEX_BEAN_NAME+"}"
						+ Utils.CONVERGO_FUNCTION_CHIMERA_QUERY_PATH +
						"&trimTemplate=true" +
						"&fileName=${exchangeProperty." + Utils.CAMEL_PROPERTY_NETEX_CONVERSION_FOLDER + "}/${exchangeProperty." + Utils.CAMEL_PROPERTY_NETEX_CONVERSION_ID + "}.xml"
						+ "&format=xml")
				.endChoice()
			.end()
			.log("Success creating NeTEx file with conversion with id: [${exchangeProperty." + Utils.CAMEL_PROPERTY_NETEX_CONVERSION_ID + "}]")
			.delay(1000)
			.process(new ZipFolderProcessor())
			.log("ZIP file saved successfully to: ${exchangeProperty."+Utils.CAMEL_PROPERTY_NETEX_CONVERSION_FOLDER+"}.zip")
			.log("Success creating netex conversion zip file for the conversion with id: [${exchangeProperty." + Utils.CAMEL_PROPERTY_NETEX_CONVERSION_ID+"}]")
			.process(exchange -> {
				//Set conversion status to true for the specified conversion id
				String key = exchange.getProperty(Utils.CAMEL_PROPERTY_NETEX_CONVERSION_ID, String.class);
				@SuppressWarnings("unchecked")
				ConcurrentHashMap<String, ConversionStatus> map = exchange.getContext().getRegistry().lookupByNameAndType(Utils.CAMEL_GLOBAL_VARIABLE_CONVERSION_STATUS_MAP, ConcurrentHashMap.class);
				map.put(key, new ConversionStatus(Utils.NETEX_CONVERSION_STATUS_CONVERTED,""));
			});
		
		/**
		 * RETRIEVE THE CONVERSION STATUS OR THE NETEX CONVERTED FILE IF READY
		 */
		from("direct:retrieveNetexConverted")
			.id("retrieveNetexConverted")
			.process(exchange ->{
				String conversionId = exchange.getIn().getHeader(Utils.REST_NETEX_CONVERSION_ID_PARAM,String.class);
				
				@SuppressWarnings("unchecked")
				ConcurrentHashMap<String, Utils.ConversionStatus> conversionMap = exchange.getContext().getRegistry().lookupByNameAndType(Utils.CAMEL_GLOBAL_VARIABLE_CONVERSION_STATUS_MAP, ConcurrentHashMap.class);
				if(conversionMap.containsKey(conversionId)) {
					ConversionStatus conversionStatus = conversionMap.get(conversionId);
					exchange.setProperty("status", conversionStatus.status());					
				}
				else {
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
				 	.process(exchange ->{
				 		String conversionId = exchange.getIn().getHeader(Utils.REST_NETEX_CONVERSION_ID_PARAM,String.class);
				 		@SuppressWarnings("unchecked")
						ConcurrentHashMap<String, Utils.ConversionStatus> conversionMap = exchange.getContext().getRegistry().lookupByNameAndType(Utils.CAMEL_GLOBAL_VARIABLE_CONVERSION_STATUS_MAP, ConcurrentHashMap.class);
				 		ConversionStatus conversionStatus = conversionMap.get(conversionId);
				 		exchange.setProperty("conversionError", conversionStatus.conversionInfo());
				 	})
				 	.setBody(simple(new Gson().toJson(new RestResponse(Utils.HTTP_STATUS_CODE_INTERNAL_SERVER_ERROR, "The NeTEx conversion with conversion ID: [${header." + Utils.REST_NETEX_CONVERSION_ID_PARAM + "}] has failed", "Error: [${exchangeProperty.conversionError}]"))))
				 	.removeHeaders("*")
				 	.setHeader(Exchange.HTTP_RESPONSE_CODE, constant(Utils.HTTP_STATUS_CODE_INTERNAL_SERVER_ERROR))
				 	.setHeader(Exchange.CONTENT_TYPE, constant("application/json"))
				//Conversion success
				.otherwise()	
					.process(exchange ->{
						//Retrieve operator id from conversion id
						String conversionId = exchange.getIn().getHeader(Utils.REST_NETEX_CONVERSION_ID_PARAM,String.class);
						String operatorId =  conversionId.split(Utils.CONVERSION_ID_NAME_SEPARATOR)[0];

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
}
