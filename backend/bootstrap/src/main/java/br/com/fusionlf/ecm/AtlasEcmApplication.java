package br.com.fusionlf.ecm;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication(scanBasePackages = {"br.com.fusionlf.ecm", "br.com.fusionlf.atlas.ecm"})
public class AtlasEcmApplication {

	public static void main(String[] args) {
		SpringApplication.run(AtlasEcmApplication.class, args);
	}

}
