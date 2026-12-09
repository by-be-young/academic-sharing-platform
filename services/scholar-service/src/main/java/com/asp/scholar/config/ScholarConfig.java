package com.asp.scholar.config;

import com.asp.scholar.claim.ClaimService;
import com.asp.scholar.evidence.EvidenceService;
import com.asp.scholar.grant.GrantRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ScholarConfig {

    @Bean
    public EvidenceService evidenceService() {
        return new EvidenceService();
    }

    @Bean
    public GrantRegistry grantRegistry() {
        return new GrantRegistry();
    }

    @Bean
    public ClaimService claimService(EvidenceService evidence, GrantRegistry grants) {
        return new ClaimService(evidence, grants);
    }
}
