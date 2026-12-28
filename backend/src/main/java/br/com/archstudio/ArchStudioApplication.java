package br.com.archstudio;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ArchStudioApplication {
    public static void main(String[] args) {
        SpringApplication.run(ArchStudioApplication.class, args);
    }
}
