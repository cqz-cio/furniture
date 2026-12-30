package cn.iocoder.yudao.module.erp.service.packaging;

import cn.iocoder.yudao.framework.tenant.config.TenantProperties;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/** No packaging feature enabled means no extra configuration, tenant or database reads. */
@Component
public class PackagingTenantBinding implements SmartInitializingSingleton {
    private static final String SITE = "yudao.website-inquiry.sites.packaging.";
    private static final String CATALOG = "yudao.packaging-catalog.";
    private static final Set<Long> RESERVED = Set.of(1L, 121L, 122L, 162L, 163L, 164L);
    private final Environment env;
    private final TenantProperties properties;
    private final JdbcTemplate db;

    public PackagingTenantBinding(Environment env, TenantProperties properties, JdbcTemplate db) {
        this.env = env;
        this.properties = properties;
        this.db = db;
    }

    static void requireDedicated(long tenant, long catalog, Set<Long> denied, List<String> keys) {
        if (tenant < 2 || RESERVED.contains(tenant) || tenant != catalog || !denied.contains(tenant)) {
            throw new IllegalStateException("Packaging requires one dedicated tenant with platform visits disabled");
        }
        if (keys.stream().anyMatch(k -> !k.matches("[A-Za-z0-9_-]{32,128}"))
                || keys.stream().distinct().count() != keys.size()) {
            throw new IllegalStateException("Packaging service credentials must be valid and distinct");
        }
    }

    private boolean on(String property) {
        return env.getProperty(property, Boolean.class, false);
    }

    @Override
    public void afterSingletonsInstantiated() {
        boolean inquiry = on(SITE + "enabled");
        boolean catalog = on(CATALOG + "enabled");
        boolean operations = on("yudao.packaging-operations.enabled");
        boolean publish = on(CATALOG + "publication-enabled");
        if (!inquiry && !catalog && !operations && !publish) return;
        long tenant = env.getProperty(SITE + "tenant-id", Long.class, 0L);
        long owner = env.getProperty(CATALOG + "tenant-id", Long.class, 0L);
        // Keep the older, explicitly named demo DB usable without enabling its publishing path.
        if (!publish && tenant == 164 && (!catalog || owner == tenant)
                && "packaging_inquiry_lab".equals(db.queryForObject("SELECT DATABASE()", String.class))
                && Integer.valueOf(1).equals(db.queryForObject("""
                SELECT COUNT(*) FROM system_tenant WHERE id=164 AND code='PACKLAB'
                AND name='Packaging Lab' AND deleted=0""", Integer.class))) return;
        if (!inquiry || !catalog || !operations || !publish || !on(SITE + "case-management-enabled")) {
            throw new IllegalStateException("Incomplete dedicated packaging site binding");
        }
        var keys = new java.util.ArrayList<>(List.of(env.getProperty(SITE + "shared-secret", ""),
                env.getProperty(CATALOG + "secret", "")));
        for (String key : List.of("local-proof-secret", "local-operations-secret")) {
            String value = env.getProperty("yudao.website-inquiry." + key, "");
            if (!value.isBlank()) keys.add(value);
        }
        requireDedicated(tenant, owner, properties.getPlatformVisitDeniedTenantIds(), keys);
        if (!Integer.valueOf(1).equals(db.queryForObject("""
                SELECT COUNT(*) FROM system_tenant t
                JOIN system_tenant_package p ON p.id=t.package_id AND p.deleted=0 AND p.status=0
                WHERE t.id=? AND BINARY t.code='PACKB2B' AND t.business_mode='B2B'
                AND t.status=0 AND t.deleted=0 AND t.expire_time>CURRENT_TIMESTAMP
                AND NOT EXISTS(SELECT 1 FROM system_tenant x
                  WHERE x.package_id=t.package_id AND x.deleted=0 AND x.id<>t.id)""", Integer.class, tenant))) {
            throw new IllegalStateException("Packaging tenant or its dedicated package is not active");
        }
    }
}
