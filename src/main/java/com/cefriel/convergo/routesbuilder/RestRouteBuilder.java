package com.cefriel.convergo.routesbuilder;

import org.apache.camel.Exchange;
import org.apache.camel.LoggingLevel;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.http.base.HttpOperationFailedException;
import org.apache.camel.model.rest.RestBindingMode;
import org.apache.camel.model.rest.RestParamType;

import com.cefriel.convergo.Utils;


public class RestRouteBuilder extends RouteBuilder {

	@Override
	public void configure() throws Exception {
		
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
		
		
		restConfiguration()
			.component("jetty")	         
	        .dataFormatProperty("prettyPrint", "true")
	        .contextPath(Utils.REST_SERVER_CONTEXT_PATH)
	        .host(Utils.REST_SERVER_HOST_NAME)
	        .port(Utils.REST_SERVER_HOST_PORT)
	        .apiContextPath("/api_doc")    //To generate yaml openapi http://{servername}:{port}/api/v1/api_doc/openapi.yaml
	        .apiProperty("api.description", "Description of the Convergo converter API")
	        .apiProperty("api.title", "Convergo Converter API")
	        .apiProperty("api.version", "1.0");
		
		rest("/convergo")
		 	.bindingMode(RestBindingMode.auto)
		 	//Vehicle position end-point (siri-vm)
		 	.get(Utils.REST_PATH_SIRI_VEHICLE_POSITION + "/" + Utils.REST_GTFS_OPERATOR_PATH)
				 .routeId("get_vehicle_position")
				 .param()
		 	 		.name(Utils.REST_GTFS_OPERATOR_PARAM)
		 	 		.type(RestParamType.path)
		 	 		.required(true)
					.description("Identifier of the GTFS data operator related to <b>Vehicle positions</b> to be converted to the SIRI standard. Must be equivalent to the map name with operator-specific data")
					.dataType("string")
				 .endParam()
				 .param()
					 .name(Utils.REST_SIRI_GTFS_PARAM)
					 .type(RestParamType.query)
					 .required(false)
				     .defaultValue("false")
					 .description("Specifies whether to access GTFS feeds to enrich SIRI output.")
				 .endParam()
				.to("direct:processGtfs")
		 
			//Trip update end-point (siri-et)
		 	.get(Utils.REST_PATH_SIRI_TRIP_UPDATE + "/" + Utils.REST_GTFS_OPERATOR_PATH)
		 		.bindingMode(RestBindingMode.auto)
		 		.routeId("get_trip_update")
		 		.param()
		 	 		.name(Utils.REST_GTFS_OPERATOR_PARAM)
		 	 		.type(RestParamType.path)
		 	 		.required(true)
		 	 		.description("Identifier of the GTFS data operator related to <b>Trip updates</b> to be converted to the SIRI standard. Must be equivalent to the map name with operator-specific data")
					.dataType("string")
				.endParam()
				.param()
					.name(Utils.REST_SIRI_GTFS_PARAM)
					.type(RestParamType.query)
					.required(false)
					.defaultValue("false")
					.description("Specifies whether to access GTFS feeds to enrich SIRI output.")
				.endParam()
				.to("direct:processGtfs")
		 	
			//Service alert end-point (siri-sx)
		 	.get(Utils.REST_PATH_SIRI_SERVICE_ALERT + "/" + Utils.REST_GTFS_OPERATOR_PATH)
		 		.bindingMode(RestBindingMode.auto)
		 		.routeId("get_service_alert")		 		
		 		.param()
		 	 		.name(Utils.REST_GTFS_OPERATOR_PARAM)
		 	 		.type(RestParamType.path)
		 	 		.required(true)
		 	 		.description("Identifier of the GTFS data operator related to <b>Service alerts</b> to be converted to the SIRI standard. Must be equivalent to the map name with operator-specific data")
					.dataType("string")
				.endParam()
				.param()
					.name(Utils.REST_SIRI_GTFS_PARAM)
					.type(RestParamType.query)
					.required(false)
					.defaultValue("false")
					.description("Specifies whether to access GTFS feeds to enrich SIRI output.")
				.endParam()
				.to("direct:processGtfs")
		 
			
			//Upload GTFS feeds and start conversion
			.post(Utils.REST_PATH_NETEX_CONVERSION + Utils.REST_GTFS_OPERATOR_PATH)
				.routeId("post_upload_gtfs_feeds")
				.bindingMode(RestBindingMode.off)
				.consumes("application/octet-stream")
				.param()
		 	 		.name(Utils.REST_GTFS_OPERATOR_PARAM)
		 	 		.type(RestParamType.path)
		 	 		.required(true)
		 	 		.description("Identifier of the GTFS data operator for which GTFS feeds are being loaded")
					.dataType("string")
				.endParam()
				.param()
					.name(Utils.REST_NETEX_CONVERSION_SPLIT_QUERY_PARAM)
					.type(RestParamType.query)
					.required(false)
					.defaultValue("false")
					.description("Specifies the type of conversion: Specify ["+ Utils.NETEX_SPLIT_STRATEGY_FRAMES +"] for a conversion split by frames; "
							   + "Specify ["+ Utils.NETEX_SPLIT_STRATEGY_LINES +"] for a conversion split by lines; "
							   + "Leave empty for a single conversion (default).")
				.endParam()
		    	.to("direct:processGtfsFeeds")
		 
		    //Retrieve the netex conversion if ready otherwise return conversion status
		 	.get(Utils.REST_PATH_RETRIEVE_NETEX_CONVERSION + Utils.REST_NETEX_CONVERSION_ID_PATH)
		 		.routeId("get_converted_netex")
		 		.bindingMode(RestBindingMode.off)
		 		.param()
		 	 		.name(Utils.REST_NETEX_CONVERSION_ID_PARAM)
		 	 		.type(RestParamType.path)
		 	 		.required(true)
		 	 		.description("Conversion identifier to retrieve the NeTEx conversion result")
					.dataType("string")
				.endParam()
		    	.to("direct:retrieveNetexConverted");

	}
}
