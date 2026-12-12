package com.autotriage.config;

import java.util.TimeZone;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class FlywayConfig {

    private static final Logger log = LoggerFactory.getLogger(FlywayConfig.class);

    static {
        if ("Asia/Calcutta".equals(TimeZone.getDefault().getID())) {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));
        }
    }

    @Bean
    public Flyway flyway(DataSource dataSource) {
        log.info("Initializing and executing Flyway database migration...");
        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .load();

        try {
            flyway.repair();
        } catch (Exception e) {
            log.warn("Flyway repair warning: {}", e.getMessage());
        }

        flyway.migrate();
        log.info("Flyway database migration completed successfully.");
        return flyway;
    }

    @Bean
    public static BeanFactoryPostProcessor entityManagerDependsOnFlywayPostProcessor() {
        return beanFactory -> {
            String[] targetBeanNames = new String[]{"entityManagerFactory", "default"};
            for (String beanName : targetBeanNames) {
                if (beanFactory.containsBeanDefinition(beanName)) {
                    beanFactory.getBeanDefinition(beanName).setDependsOn("flyway");
                }
            }
        };
    }
}
