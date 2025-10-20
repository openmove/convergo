package com.cefriel.convergo.processors;

import org.apache.camel.Exchange;
import org.apache.camel.Processor;
import com.google.transit.realtime.GtfsRealtime.FeedMessage;
import com.google.protobuf.util.JsonFormat;

public class GtfsParserProcessor implements Processor {

	@Override
	public void process(Exchange exchange) throws Exception {			
		FeedMessage fm = (FeedMessage) exchange.getIn().getBody();				
		String json = JsonFormat.printer().print(fm);
        exchange.getIn().setBody(json);
	}
}
