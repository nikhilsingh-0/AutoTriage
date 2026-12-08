package com.autotriage.api;

import com.autotriage.AutoTriageApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(
        classes = AutoTriageApplication.class,
        properties = {
                "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration,org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration",
                "autotriage.ai.enabled=false"
        }
)
@ActiveProfiles("test")
class AutoTriageApplicationTests {

//    @Test
//    void contextLoads() {
//    }
}
