package barchouse_backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

// @EnableAsync lets email alerts send in the background
@SpringBootApplication
@EnableAsync
public class BarchouseBackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(BarchouseBackendApplication.class, args);
	}

}
