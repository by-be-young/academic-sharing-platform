package com.asp.scholar.config;

import com.asp.scholar.appeal.AppealService;
import com.asp.scholar.claim.ClaimService;
import com.asp.scholar.evidence.EvidenceService;
import com.asp.scholar.evidence.LocalObjectStorage;
import com.asp.scholar.evidence.ObjectStorage;
import com.asp.scholar.grant.GrantRegistry;
import com.asp.scholar.repo.AppealRepository;
import com.asp.scholar.repo.ClaimRepository;
import com.asp.scholar.repo.EvidenceRepository;
import com.asp.scholar.repo.GrantRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.nio.file.Path;

@Configuration
public class ScholarConfig {

    @Bean
    public ObjectStorage objectStorage(@Value("${asp.storage.root:${java.io.tmpdir}/asp-evidence}") String root) {
        return new LocalObjectStorage(Path.of(root));
    }

    @Bean
    public EvidenceService evidenceService(EvidenceRepository repository, ObjectStorage storage) {
        return new EvidenceService(repository, storage);
    }

    @Bean
    public GrantRegistry grantRegistry(GrantRepository repository) {
        return new GrantRegistry(repository);
    }

    @Bean
    public AppealService appealService(AppealRepository repository, ClaimService claims,
                                       EvidenceService evidence, GrantRegistry grants) {
        return new AppealService(repository, claims, evidence, grants);
    }

    @Bean
    public ClaimService claimService(ClaimRepository repository, GrantRegistry grants, EvidenceService evidence) {
        return new ClaimService(repository, grants, evidence);
    }
}
