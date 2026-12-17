package com.cefriel.convergo.processors;

import org.apache.camel.Exchange;
import org.apache.camel.Processor;
import org.apache.camel.http.base.HttpOperationFailedException;

import com.cefriel.convergo.Utils;
import com.cefriel.convergo.Utils.RestResponse;
import com.cefriel.template.TemplateMap;
import com.google.gson.Gson;

public class ParseSiriUrlsProcessor implements Processor {

	@Override
	public void process(Exchange exchange) throws Exception {
		String camelHttoUriParts[] = exchange.getIn().getHeader("CamelHttpUri",String.class).split("/");	

		String operatorId = exchange.getIn().getHeader(Utils.REST_GTFS_OPERATOR_PARAM,String.class);
		
		TemplateMap map = Utils.getConfigFromMap(operatorId, Utils.MAP_COMMON_FILE_PATH);
		if (map == null) {
			throw new HttpOperationFailedException(exchange.getIn().getHeader("CamelHttpUri",String.class), 
												   Utils.HTTP_STATUS_CODE_NOT_FOUND, null, null, null, 
												   new Gson().toJson(new RestResponse(Utils.HTTP_STATUS_CODE_NOT_FOUND, "No map found for the specified feed!", "Specified feed ["+operatorId+"]")));
		}
		
		String gtfsSourceDataUrl ="";
		//Parse the camel uri to understand from which end-point is coming the request and select the corresponding bean template
		//CASE SIRI-VM
		if(Utils.REST_PATH_SIRI_VEHICLE_POSITION.contains(camelHttoUriParts[camelHttoUriParts.length -2])){
			//Set property chimera bean template 
			exchange.setProperty(Utils.CAMEL_PROPERTY_TEMPLATE_SELECTION, Utils.TEMPLATE_SIRI_VEHICLE_BEAN_NAME);
			
			gtfsSourceDataUrl= map.get(Utils.MAP_KEY_GTFS_URL_VEHICLE);
			if(gtfsSourceDataUrl==null || gtfsSourceDataUrl.equals("")) {
    			throw new HttpOperationFailedException(exchange.getIn().getHeader("CamelHttpUri",String.class), 
						   Utils.HTTP_STATUS_CODE_NOT_FOUND, null, null, null, 
						   new Gson().toJson(new RestResponse(Utils.HTTP_STATUS_CODE_NOT_FOUND, "No URL specified in the map for retrieving GTFS data related to Vehicle Position!", "Specified feed ["+operatorId+"]")));
			}
			
			//Set property gtfs endpoint url for vehicle positions
		 	exchange.setProperty(Utils.CAMEL_PROPERTY_GTFS_URL, gtfsSourceDataUrl);
		}
		//CASE SIRI-ET
		else if(Utils.REST_PATH_SIRI_TRIP_UPDATE.contains(camelHttoUriParts[camelHttoUriParts.length -2])){
			//Set property chimera bean template 
			exchange.setProperty(Utils.CAMEL_PROPERTY_TEMPLATE_SELECTION, Utils.TEMPLATE_SIRI_TRIP_BEAN_NAME);
			
			gtfsSourceDataUrl= map.get(Utils.MAP_KEY_GTFS_URL_UPDATE);
			if(gtfsSourceDataUrl==null || gtfsSourceDataUrl.equals("")) {
    			throw new HttpOperationFailedException(exchange.getIn().getHeader("CamelHttpUri",String.class), 
						   Utils.HTTP_STATUS_CODE_NOT_FOUND, null, null, null, 
						   new Gson().toJson(new RestResponse(Utils.HTTP_STATUS_CODE_NOT_FOUND, "No URL specified in the map for retrieving GTFS data related to Trip Update!", "Specified feed ["+operatorId+"]")));
			}	    			

			//Set property gtfs endpoint url for trip updates
			exchange.setProperty(Utils.CAMEL_PROPERTY_GTFS_URL, gtfsSourceDataUrl);	    			
		}
		//CASE SIRI-SX
		else if(Utils.REST_PATH_SIRI_SERVICE_ALERT.contains(camelHttoUriParts[camelHttoUriParts.length -2])){
			//Set property chimera bean template 
			exchange.setProperty(Utils.CAMEL_PROPERTY_TEMPLATE_SELECTION, Utils.TEMPLATE_SIRI_ALERT_BEAN_NAME);
			
			gtfsSourceDataUrl = map.get(Utils.MAP_KEY_GTFS_URL_ALERT);
			if(gtfsSourceDataUrl==null || gtfsSourceDataUrl.equals("")) {
    			throw new HttpOperationFailedException(exchange.getIn().getHeader("CamelHttpUri",String.class), 
						   Utils.HTTP_STATUS_CODE_NOT_FOUND, null, null, null, 
						   new Gson().toJson(new RestResponse(Utils.HTTP_STATUS_CODE_NOT_FOUND, "No URL specified in the map for retrieving GTFS data related to Service Alert!", "Specified feed ["+operatorId+"]")));
			}	
			//Set property gtfs endpoint url for service alerts
			exchange.setProperty(Utils.CAMEL_PROPERTY_GTFS_URL, gtfsSourceDataUrl);	 
		}  
		
		
		//Set authentication required property
		Boolean autRequired = Boolean.valueOf(map.get(Utils.MAP_KEY_GTFS_URL_AUTH_REQUIRED));
		exchange.setProperty(Utils.MAP_KEY_GTFS_URL_AUTH_REQUIRED, autRequired);
		
		//If authentication is required set api token property
		if(autRequired) {
			exchange.setProperty(Utils.MAP_KEY_GTFS_URL_AUTH_TOKEN, map.get(Utils.MAP_KEY_GTFS_URL_AUTH_TOKEN));
		}
			    		
		
		if ("true".equalsIgnoreCase(exchange.getMessage().getHeader(Utils.REST_SIRI_GTFS_PARAM, String.class))) {
			map.put(Utils.SIRI_ENRICH_WITH_GTFS_VARIABLE, "true");
		}
		exchange.setProperty(Utils.REST_GTFS_OPERATOR_PARAM, operatorId);
		exchange.setProperty(Utils.CAMEL_PROPERTY_TEMPLATE_MAP_BEAN, map);
	}
}
