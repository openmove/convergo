package com.cefriel.convergo.processors;

import org.apache.camel.Exchange;
import org.apache.camel.Processor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.cefriel.convergo.Utils;

import java.io.*;
import java.nio.file.*;
import java.util.zip.*;
import org.apache.commons.io.FileUtils;

public class ZipFolderProcessor implements Processor{
	
	private static Logger log = LoggerFactory.getLogger(ZipFolderProcessor.class);
	
	public void process(Exchange exchange) throws Exception {
       
        String inputDir = exchange.getProperty(Utils.CAMEL_PROPERTY_NETEX_CONVERSION_FOLDER, String.class);
        String conversionId = exchange.getProperty(Utils.CAMEL_PROPERTY_NETEX_CONVERSION_ID, String.class);

        String zipFileName = inputDir.replace(conversionId, "") + "/" + conversionId + ".zip";
       
        try (FileOutputStream fos = new FileOutputStream(zipFileName);
        		ZipOutputStream zos = new ZipOutputStream(fos)) {

            	Files.walk(Paths.get(inputDir))
                    .filter(path -> Files.isRegularFile(path))
                    .forEach(path -> {
                        try {
                           
                            ZipEntry zipEntry = new ZipEntry(path.getFileName().toString());
                            zos.putNextEntry(zipEntry);
                          
                            Files.copy(path, zos);
                           
                            zos.closeEntry();
                            
                            Files.delete(path);
                        } catch (IOException e) {
                           log.error("Unable to retrieve files for id " + conversionId);
                        }
                    });
        } catch (IOException e) {
        	log.error("Unable to create zip file for id " + conversionId);
        }

        try {
        	FileUtils.deleteDirectory(new File (inputDir));
        }
        catch (Exception e) {
        	log.error("Unable to delete original files for id " + conversionId);
		}

    }
	
	
	

}

