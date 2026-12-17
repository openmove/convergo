package com.cefriel.convergo;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.apache.camel.CamelContext;
import org.apache.commons.io.FileUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.cefriel.template.TemplateMap;
import com.cefriel.util.ChimeraResourceBean;

public class Utils {

	private static Logger log = LoggerFactory.getLogger(Utils.class);
	
	//Generic
	public static final String CONVERSION_ID_NAME_SEPARATOR = "_";
	public static final String CONVERSION_REQUEST_TYPE_SPLIT = "split";
		
	//Folder paths
	private static final String TEMPLATE_FOLDER_PATH = "templates/";	
	public static final String EXTERNAL_MAPS_FOLDER_PATH = "./config/";
		
	//Rest API 
	public static final String REST_SERVER_HOST_NAME ="0.0.0.0";
	public static final String REST_SERVER_HOST_PORT ="8080";
	public static final String REST_SERVER_CONTEXT_PATH ="/api/v1";
	public static final String REST_PATH_SIRI_VEHICLE_POSITION = "/siri-vm";
	public static final String REST_PATH_SIRI_TRIP_UPDATE = "/siri-et";
	public static final String REST_PATH_SIRI_SERVICE_ALERT = "/siri-sx";
	public static final String REST_PATH_NETEX_CONVERSION = "/gtfs/feed/upload/";
	public static final String REST_PATH_RETRIEVE_NETEX_CONVERSION = "/netex/";
	public static final String REST_GTFS_OPERATOR_PARAM = "feed";
	public static final String REST_GTFS_OPERATOR_PATH = "{" + REST_GTFS_OPERATOR_PARAM + "}";
	public static final String REST_NETEX_CONVERSION_ID_PARAM = "conversionId";
	public static final String REST_NETEX_CONVERSION_ID_PATH = "{" + REST_NETEX_CONVERSION_ID_PARAM + "}";
	public static final String REST_NETEX_CONVERSION_SPLIT_QUERY_PARAM = CONVERSION_REQUEST_TYPE_SPLIT;
	public static final String REST_SIRI_GTFS_PARAM = "gtfs";

	public static final String NETEX_SPLIT_STRATEGY_FRAMES = "frames";
	public static final String NETEX_SPLIT_STRATEGY_LINES = "lines";
	
	//Rest status code
	public static final int HTTP_STATUS_CODE_SUCCESS = 200;
	public static final int HTTP_STATUS_CODE_BAD_REQUEST = 400;
	public static final int HTTP_STATUS_CODE_NOT_FOUND = 404;
	public static final int HTTP_STATUS_CODE_INTERNAL_SERVER_ERROR = 500;
	
	//Map keys
	public static final String MAP_KEY_GTFS_URL_UPDATE = "gtfs_url_trip_update";
	public static final String MAP_KEY_GTFS_URL_ALERT = "gtfs_url_alert";
	public static final String MAP_KEY_GTFS_URL_VEHICLE = "gtfs_url_vehicle";
	public static final String MAP_KEY_GTFS_URL_AUTH_REQUIRED = "auth_required";
	public static final String MAP_KEY_GTFS_URL_AUTH_TOKEN = "api_token";
	
	//Convergo Function
	public static final String CONVERGO_FUNCTION_BEAN_NAME = "ConvergoFunctions";
	public static final String CONVERGO_FUNCTION_FILE_NAME = CONVERGO_FUNCTION_BEAN_NAME+".java";
	public static final String CONVERGO_FUNCTION_CHIMERA_QUERY_PATH = "&customFunctions=#bean:" + CONVERGO_FUNCTION_BEAN_NAME;	
	
	//Templates files
	//SIRI
	public static final String TEMPLATE_SIRI_VEHICLE_BEAN_NAME = "siri-vm";
	public static final String TEMPLATE_SIRI_VEHICLE_FILE_NAME = TEMPLATE_SIRI_VEHICLE_BEAN_NAME + ".vm";
	public static final String TEMPLATE_SIRI_ALERT_BEAN_NAME = "siri-sx";
	public static final String TEMPLATE_SIRI_ALERT_FILE_NAME = TEMPLATE_SIRI_ALERT_BEAN_NAME + ".vm";
	public static final String TEMPLATE_SIRI_TRIP_BEAN_NAME = "siri-et";
	public static final String TEMPLATE_SIRI_TRIP_FILE_NAME = TEMPLATE_SIRI_TRIP_BEAN_NAME + ".vm";
	//NETEX
	public static final String TEMPLATE_NETEX_BEAN_NAME = "netex";
	public static final String TEMPLATE_NETEX_FILE_NAME = TEMPLATE_NETEX_BEAN_NAME + ".vm";
	//Map
	public static final String MAP_COMMON_FILE_PATH = "map_";
	public static final String MAP_FILE_EXTENSION = ".txt";
	
	//Properties camel
	public static final String CAMEL_GLOBAL_VARIABLE_CONVERSION_STATUS_MAP = "conversionStatusMap";
	
	public static final String CAMEL_PROPERTY_TEMPLATE_SELECTION = "template_to_execute";
	public static final String CAMEL_PROPERTY_GTFS_URL = "gtfs_url";
	public static final String CAMEL_PROPERTY_OPERATOR_MAP_BEAN_NAME = "operator_map_bean";
	public static final String CAMEL_PROPERTY_OPERATOR_MAP_NETEX_BEAN_NAME = "operator_map_netex_bean";
	public static final String CAMEL_PROPERTY_TEMPLATE_MAP_BEAN = "template_map_bean";
	public static final String CAMEL_PROPERTY_NETEX_CONVERSION_ID = "conversion_id";
	public static final String CAMEL_PROPERTY_NETEX_CONVERSION_REQUEST_TYPE = "conversion-type";
	public static final String CAMEL_PROPERTY_NETEX_CONVERSION_FOLDER = "netex-output";

	public static final String CAMEL_HEADER_FRAME_FILENAME = "frame_filename";
	
	//Netex conversion status
	public static final String NETEX_CONVERSION_STATUS_PROGRESS = "In conversione";
	public static final String NETEX_CONVERSION_STATUS_CONVERTED =  "Convertito";
	public static final String NETEX_CONVERTED_STATUS_ERROR = "Errore";

	//Mappings variables
	public static final String NETEX_FILTER_ROUTE_PARAMETER = "routeParameter";
	public static final String NETEX_CONTROL_VARIABLE_SERVICE_FRAME = "addServiceFrame";
	public static final String NETEX_CONTROL_VARIABLE_TIME_TABLE_FRAME = "addTimeTableFrame";
	public static final String[] NETEX_FRAMES = new String[] {"addServiceCalendarFrame", "addResourceFrame",
			"addSiteFrame", NETEX_CONTROL_VARIABLE_SERVICE_FRAME, NETEX_CONTROL_VARIABLE_TIME_TABLE_FRAME, "addFareFrame"};
	public static final String GTFS_ROUTES_FILE = "routes.txt";
	public static final String SIRI_ENRICH_WITH_GTFS_VARIABLE = "enrich_with_gtfs";

	public static void loadChimeraBeans(CamelContext context) {
		String appTemplateFolder = context.resolvePropertyPlaceholders("{{app.template.folder}}");
		
		try {
			log.info("LOADING CHIMERA BEANS....");
			setChimeraResourceBean(context, TEMPLATE_FOLDER_PATH + TEMPLATE_SIRI_VEHICLE_FILE_NAME, appTemplateFolder, TEMPLATE_SIRI_VEHICLE_FILE_NAME, TEMPLATE_SIRI_VEHICLE_BEAN_NAME);
			setChimeraResourceBean(context, TEMPLATE_FOLDER_PATH + TEMPLATE_SIRI_ALERT_FILE_NAME, appTemplateFolder, TEMPLATE_SIRI_ALERT_FILE_NAME, TEMPLATE_SIRI_ALERT_BEAN_NAME);
			setChimeraResourceBean(context, TEMPLATE_FOLDER_PATH + TEMPLATE_SIRI_TRIP_FILE_NAME, appTemplateFolder, TEMPLATE_SIRI_TRIP_FILE_NAME , TEMPLATE_SIRI_TRIP_BEAN_NAME);
			setChimeraResourceBean(context, TEMPLATE_FOLDER_PATH + TEMPLATE_NETEX_FILE_NAME, appTemplateFolder, TEMPLATE_NETEX_FILE_NAME, TEMPLATE_NETEX_BEAN_NAME);
			setChimeraResourceBean(context, null, null, null, CONVERGO_FUNCTION_BEAN_NAME);

			log.info("CHIMERA BEAN LOADING COMPLETED!");
		} 
		catch (IOException e) {
			log.error("Failed loading chimera beans", e);
		}
	}
	
	/**
	 * Initialize the global variable to store netex conversion status
	 * @param camelContext
	 */
	public static void initGlobalVariableConversionStatus(CamelContext camelContext) {
		Map<String, ConversionStatus> conversionStatusMap = new ConcurrentHashMap<String,ConversionStatus>();
		camelContext.getRegistry().bind(CAMEL_GLOBAL_VARIABLE_CONVERSION_STATUS_MAP, conversionStatusMap); 
	}
	
	/**
	 * Check if netex file already exists
	 * @Param context Camel context reference
	 * @param fileName Name of the file to check 
	 * @return Boolean value True if file exists False if file not exists
	 */
	public static Boolean checkConversionFileExist(CamelContext context, String fileName) {
		String basePath = context.resolvePropertyPlaceholders("{{app.netex.conversion.folder}}");		
		return new File(basePath+"/"+fileName).exists();
	}
	
	/**
	 * Function used to save the gtfs feed of an operator
	 * @param is Input stream containing the file
	 * @param folder Folder where to save the file
	 * @param fileName Name of the file
	 * @return True if success, False if fail
	 */
	// TODO Add here files pre-processing if needed to avoid multiple executions in the template file
	public static boolean saveGtfsFeeds(InputStream is, String folder, String fileName) {
		try {
			File fileToCheck = new File(folder+fileName);
			String logStr = "";
			
			if(fileToCheck.exists()) {
				FileUtils.delete(fileToCheck);
				logStr = "Replaced file: ";
			}
			else {
				logStr = "Uploaded file: ";
			}
			
			copyFile(is, folder, fileName);
			log.info(logStr + folder + fileName);
			return true;
		}
		catch(Exception e) {
			log.error("Failed saving gtfs feeds file " + fileName,e);		
			return false;
		}
	}
	
	/** Use upload defaults only when the directory or map entry is genuinely absent. */
	public static TemplateMap getNetexConfig(String feed) throws IOException {
		// The same name is a path segment, a Camel file URI component and part of XML IDs.
		// Camel skips hidden archives on download, so a leading period is invalid too.
		if (feed == null || !feed.matches("[A-Za-z0-9_-][A-Za-z0-9._-]{0,199}")) {
			throw new IllegalArgumentException("Invalid feed identifier");
		}
		Path directory = Path.of(EXTERNAL_MAPS_FOLDER_PATH);
		Path file = directory.resolve(MAP_COMMON_FILE_PATH + feed + MAP_FILE_EXTENSION);
		// Follow working symlinks, but never treat a dangling link as a missing configuration.
		if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)
				|| (Files.isDirectory(directory) && Files.notExists(file, LinkOption.NOFOLLOW_LINKS))) {
			log.info("No map for feed {}. Using NeTEx defaults with feed_id={}", feed, feed);
			return new TemplateMap(Map.of("feed_id", feed));
		}
		if (!Files.isRegularFile(file)) {
			throw new IOException("Expected a regular feed configuration file");
		}

		// TemplateMap's stream constructor silently skips malformed lines.
		TemplateMap map = new TemplateMap(Map.of());
		try (var reader = Files.newBufferedReader(file)) {
			int lineNumber = 0;
			String line;
			while ((line = reader.readLine()) != null) {
				lineNumber++;
				if (line.isBlank() || line.stripLeading().startsWith("#")) {
					continue;
				}
				String[] pair = line.split(":", 2);
				if (pair.length != 2 || pair[0].isBlank()) {
					throw new IOException("Expected a key:value entry at line " + lineNumber);
				}
				if (pair[1].isEmpty() && !pair[0].equals("feed_id")) {
					continue;
				}
				if (pair[1].isBlank() || map.putIfAbsent(pair[0], pair[1]) != null) {
					throw new IOException("Invalid or duplicate feed configuration entry at line " + lineNumber);
				}
			}
		}
		if (!map.containsKey("feed_id")) {
			throw new IOException("Missing feed_id");
		}
		return map;
	}

	/**
	 * Retrieve the configuration map for the specified operator
	 * @param operatorId: Id of the operator to retrieve the map configuration from
	 * @param baseMapFileName: static part of the map file name which can be map_ or map_netex_
	 * @return instance of TemplateMap (HashMap<String>,<String>)
	 */
	public static TemplateMap getConfigFromMap(String operatorId, String baseMapFileName){
		if (operatorId == null || operatorId.isBlank() || operatorId.equals(".") || operatorId.equals("..")
				|| operatorId.contains("/") || operatorId.contains("\\")) {
			return null;
		}
		Path mapFilePath = Paths.get(EXTERNAL_MAPS_FOLDER_PATH + baseMapFileName + operatorId + MAP_FILE_EXTENSION);
		try (InputStream input = Files.newInputStream(mapFilePath)) {
			return new TemplateMap(input, false);
		} catch (Exception e) {
			log.error("Error: Unable to find map file for the feed " + operatorId, e);
			return null;
		}
	}
	
	/**
	 * Record which is parsed as a json and used in the rest errors response 
	 */
	public record RestResponse(int status_code, String message, String details) {}
	
	/**
	 * Record containing the conversion status and eventually error message
	 */
	public record ConversionStatus(String status, String conversionInfo) {}
		
	
	private static void setChimeraResourceBean(CamelContext context, String templatePath, String runtimeFolder, String fileName, String beanName) throws IOException {			
		ClassLoader classLoader;		
		InputStream is;
		
		if(templatePath != null) {
			//String templateFolderRuntime = context.resolvePropertyPlaceholders("{{app.template.folder}}");
			classLoader = ClassLoader.getSystemClassLoader();
			is = classLoader.getResourceAsStream(templatePath);
			File templateFile;
			
			if(is != null) {
				templateFile = setTemplateFile(is, runtimeFolder, fileName);
				Path relative = Path.of("").toAbsolutePath().relativize(templateFile.toPath().toAbsolutePath());
				context.getRegistry().bind(beanName, new ChimeraResourceBean("file://" + relative, null));
				log.info("Loading bean for " + templatePath + ": SUCCESS!");
			}
			else {
				log.warn("Loading bean for the " + templatePath + ": FAILED (File not found!)");
			}
		}
		else {
			context.getRegistry().bind(beanName, new ConvergoFunctions());
			log.info("Loading " + CONVERGO_FUNCTION_BEAN_NAME + ": SUCCESS!");
		}
	}
	
	
	/*
	 *Save template files in a local folder created after application startup
	 */
	private static File setTemplateFile(InputStream is, String templateFolder, String fileName) throws IOException {
		try {
			File file = copyFile(is, templateFolder, fileName);
			return file;
		}
		catch(Exception e) {
			log.error("Failed saving template file " + fileName,e);
			return null;
		}
	}
	
	/**
	 * Function used to execute the file saving on the specified directory and fileName
	 * @param is Input stream containing the file
	 * @param folder Folder where to save the file
	 * @param fileName Name of the file
	 * @return File copied
	 */
	private static File copyFile(InputStream is, String folder, String fileName) throws IOException {
		File file = new File(folder + "/" + fileName);
		FileUtils.copyInputStreamToFile(is, file);
		return file;
	}
		
}
