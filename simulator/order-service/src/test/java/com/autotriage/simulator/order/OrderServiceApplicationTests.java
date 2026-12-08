package com.autotriage.simulator.order;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
        "simulator.payment-base-url=http://localhost:65531"
})
class OrderServiceApplicationTests {

    @Test
    void contextLoads() {
    }
}
