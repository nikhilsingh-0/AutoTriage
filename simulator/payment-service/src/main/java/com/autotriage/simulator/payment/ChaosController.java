package com.autotriage.simulator.payment;

import com.autotriage.simulator.payment.dto.ChaosStatusResponse;
import com.autotriage.simulator.payment.dto.FailureMode;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/chaos")
public class ChaosController {

    private final FailureModeState failureModeState;

    public ChaosController(FailureModeState failureModeState) {
        this.failureModeState = failureModeState;
    }

    @GetMapping
    public ChaosStatusResponse getStatus() {
        return failureModeState.getStatus();
    }

    @PostMapping("/{scenario}")
    public ChaosStatusResponse setScenario(@PathVariable String scenario) {
        FailureMode mode = FailureMode.valueOf(scenario.toUpperCase().trim());
        failureModeState.setMode(mode);
        return failureModeState.getStatus();
    }

    @PostMapping("/reset")
    public ChaosStatusResponse reset() {
        failureModeState.setMode(FailureMode.NORMAL);
        return failureModeState.getStatus();
    }
}
