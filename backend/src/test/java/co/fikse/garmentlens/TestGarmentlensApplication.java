package co.fikse.garmentlens;

import org.springframework.boot.SpringApplication;

public class TestGarmentlensApplication {

	public static void main(String[] args) {
		SpringApplication.from(GarmentlensApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
