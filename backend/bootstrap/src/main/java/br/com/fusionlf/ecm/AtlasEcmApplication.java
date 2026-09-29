package br.com.fusionlf.ecm;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.web.config.EnableSpringDataWebSupport;
import org.springframework.scheduling.annotation.EnableScheduling;

import static org.springframework.data.web.config.EnableSpringDataWebSupport.PageSerializationMode.VIA_DTO;

@EnableScheduling
@EnableSpringDataWebSupport(pageSerializationMode = VIA_DTO)
@SpringBootApplication(scanBasePackages = {"br.com.fusionlf.ecm", "br.com.fusionlf.atlas.ecm"})
public class AtlasEcmApplication {

	public static void main(String[] args) {
		SpringApplication.run(AtlasEcmApplication.class, args);
	}

}
