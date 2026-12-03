package com.nosql.routing;

import com.nosql.routing.service.DgraphSetupService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class CampusRoutingApplication {

    public static void main(String[] args) {
        SpringApplication.run(CampusRoutingApplication.class, args);
    }

    /**
     * Hỗ trợ chạy các tác vụ quản trị Dgraph qua tham số dòng lệnh:
     * --set-schema, --seed, --backup, --restore
     */
    @Bean
    public ApplicationRunner cliRunner(DgraphSetupService setupService) {
        return (ApplicationArguments args) -> {
            if (args.containsOption("set-schema")) {
                setupService.setSchema(true);
            }
            if (args.containsOption("seed")) {
                setupService.seedData();
            }
            if (args.containsOption("backup")) {
                setupService.exportJsonBackup("backup_data.json");
            }
            if (args.containsOption("restore")) {
                setupService.restore();
            }
        };
    }
}
