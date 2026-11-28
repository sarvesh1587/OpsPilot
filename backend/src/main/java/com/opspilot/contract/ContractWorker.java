package com.opspilot.contract;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Creates due AMC visit jobs every hour (off in tests: they call generateDue() themselves). */
@Component
@ConditionalOnProperty(name = "opspilot.contracts.worker.enabled", havingValue = "true", matchIfMissing = true)
class ContractWorker {

    private final ContractService contracts;

    ContractWorker(ContractService contracts) {
        this.contracts = contracts;
    }

    @Scheduled(fixedDelayString = "${opspilot.contracts.worker.interval:1h}", initialDelayString = "${opspilot.contracts.worker.initial-delay:1m}")
    void run() {
        contracts.generateDue();
    }
}
