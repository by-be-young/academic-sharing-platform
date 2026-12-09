package com.asp.scholar;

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
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.nio.file.Path;
import java.util.UUID;

/** 测试夹具：H2（MySQL 兼容模式）+ 建表 + 装配服务。 */
public final class TestSupport {

    private TestSupport() {
    }

    public static JdbcTemplate jdbc() {
        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:scholar" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        new ResourceDatabasePopulator(new ClassPathResource("db/claim-schema.sql")).execute(ds);
        return new JdbcTemplate(ds);
    }

    public static Services services(JdbcTemplate jdbc, Path storageRoot) {
        ObjectStorage storage = new LocalObjectStorage(storageRoot);
        EvidenceService evidence = new EvidenceService(new EvidenceRepository(jdbc), storage);
        GrantRegistry grants = new GrantRegistry(new GrantRepository(jdbc));
        ClaimService claims = new ClaimService(new ClaimRepository(jdbc), grants, evidence);
        AppealService appeals = new AppealService(new AppealRepository(jdbc), claims, evidence, grants);
        return new Services(claims, evidence, grants, appeals);
    }

    public record Services(ClaimService claims, EvidenceService evidence, GrantRegistry grants,
                           AppealService appeals) {
    }
}
