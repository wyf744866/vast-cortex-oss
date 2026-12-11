package cn.com.vastbase.vastcortex;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(scanBasePackages = "cn.com.vastbase.vastcortex")
@EnableScheduling
public class VastCortexApplication {

    public static void main(String[] args) {
        SpringApplication.run(VastCortexApplication.class, args);
    }
}
