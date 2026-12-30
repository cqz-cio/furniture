package cn.iocoder.yudao.module.erp.service.packaging;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Keep a native editor from bypassing versioning, even while the site reader is paused. */
@Component
@RequiredArgsConstructor
public class PackagingMasterGuard {
    private final JdbcTemplate db;

    public enum Kind { PRODUCT, CATEGORY, UNIT }

    public void requireUnlinked(Kind kind, Long id) {
        String sql = switch (kind) {
            case PRODUCT -> "SELECT COUNT(*) FROM erp_packaging_variant WHERE tenant_id=? AND product_id=?";
            case CATEGORY -> "SELECT COUNT(*) FROM erp_packaging_category WHERE tenant_id=? AND category_id=?";
            case UNIT -> """
                    SELECT COUNT(*) FROM erp_packaging_variant v JOIN erp_product p
                    ON v.tenant_id=p.tenant_id AND v.product_id=p.id WHERE p.tenant_id=? AND p.unit_id=?""";
        };
        if (db.queryForObject(sql, Integer.class, TenantContextHolder.getRequiredTenantId(), id) > 0) {
            throw new ServiceException(400, "该档案已关联包装商品库，请在包装商品库维护规格和启停状态");
        }
    }
}
