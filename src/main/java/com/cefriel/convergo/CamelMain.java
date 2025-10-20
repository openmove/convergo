package com.cefriel.convergo;

import org.apache.camel.main.BaseMainSupport;
import org.apache.camel.main.Main;
import org.apache.camel.main.MainListener;
import org.apache.camel.main.MainListenerSupport;

import com.cefriel.convergo.routesbuilder.DataProcessingRouteBuilder;
import com.cefriel.convergo.routesbuilder.RestRouteBuilder;


public class CamelMain {
	
	public static void main(String[] args) throws Exception {
		Main main = new Main();  
		
		main.addMainListener((MainListener) new MainListenerSupport() {
			@Override
			public void beforeStart(BaseMainSupport main) {
				Utils.loadChimeraBeans(main.getCamelContext());
				Utils.initGlobalVariableConversionStatus(main.getCamelContext());
			}
		});
		
		main.configure().addRoutesBuilder(DataProcessingRouteBuilder.class);
		
        main.configure().addRoutesBuilder(RestRouteBuilder.class);

		main.run(args);
	}
}