package cn.iocoder.yudao.module.erp.service.packaging;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static cn.iocoder.yudao.module.erp.service.packaging.PackagingCatalogRules.*;
import static cn.iocoder.yudao.module.erp.service.packaging.PackagingReviewService.*;

/** Writes, withdrawals and automatic invalidations all run under the same tenant catalogue lock. */
@Service
@ConditionalOnProperty(name="yudao.packaging-catalog.enabled", havingValue="true")
public class PackagingPublicationService {
    private final JdbcTemplate db;
    private final long owner;
    private final boolean enabled;
    private final PackagingReadiness readiness;
    private final PackagingMediaService media;

    public PackagingPublicationService(JdbcTemplate db, PackagingReadiness readiness, PackagingMediaService media,
            @Value("${yudao.packaging-catalog.tenant-id}") long owner,
            @Value("${yudao.packaging-catalog.publication-enabled:false}") boolean enabled) {
        this.db = db;
        this.readiness = readiness;
        this.media = media;
        this.owner = owner;
        this.enabled = enabled;
    }

    public boolean enabled() { return enabled; }

    public record Action(@Positive long productId, @Positive int specVersion, @NotBlank String sku,
                         @NotBlank String image, @Positive int evidenceRevision, @Positive long catalogRevision,
                         @NotBlank @Pattern(regexp="publish|offline") String action) {}
    public record Release(long productId, int version, String sku, String image, int evidenceRevision,
                          long revision, long actor, String stamp) {}
    private record Candidate(String key, int version, String sku, String image, boolean active, int evidence,
                             boolean approved, long reviewer, long submitter) {}

    static final String LIVE = """
            FROM erp_packaging_publication r
            JOIN erp_packaging_variant v ON v.tenant_id=r.tenant_id AND v.product_id=r.product_id
              AND v.spec_version=r.spec_version AND BINARY v.image_key=BINARY r.image_key
              AND BINARY v.sku=BINARY r.sku AND TRIM(v.sku)<>''
            JOIN erp_packaging_evidence e ON e.tenant_id=r.tenant_id AND e.product_id=r.product_id
              AND e.spec_version=r.spec_version AND BINARY e.image_key=BINARY r.image_key
              AND e.revision=r.evidence_revision AND e.state='approved' AND TRIM(e.rights_ref)<>'' AND TRIM(e.supply_ref)<>''
            JOIN erp_product p ON p.tenant_id=r.tenant_id AND p.id=r.product_id AND p.deleted=0 AND p.status=0
            JOIN erp_product_category k ON k.tenant_id=p.tenant_id AND k.id=p.category_id AND k.deleted=0 AND k.status=0
            JOIN erp_product_unit u ON u.tenant_id=p.tenant_id AND u.id=p.unit_id AND u.deleted=0 AND u.status=0
            """;

    private void guard() {
        if (!enabled || TenantContextHolder.getRequiredTenantId() != owner)
            throw new ServiceException(403, "未启用该租户的商品发布");
    }

    public List<Release> releases() {
        if (!enabled) return List.of();
        guard();
        return db.query("""
                SELECT r.product_id,r.spec_version,r.sku,r.image_key,r.evidence_revision,r.released_revision,
                       r.released_by,DATE_FORMAT(r.released_at,'%Y-%m-%d %H:%i:%s')
                """ + LIVE + " WHERE r.tenant_id=? ORDER BY r.product_id",
                (r,i) -> new Release(r.getLong(1),r.getInt(2),r.getString(3),r.getString(4),r.getInt(5),
                        r.getLong(6),r.getLong(7),r.getString(8)), owner);
    }

    // The reader receives a complete published set. There are no draft items, private evidence or actor IDs.
    Map<String,Object> reader(Snapshot all) {
        guard();
        return project(all, releases());
    }

    static Map<String,Object> project(Snapshot all, List<Release> live) {
        Set<Long> categories = all.categories().stream().filter(Category::enabled).map(Category::id).collect(Collectors.toSet());
        Map<Long,Release> index = live.stream().collect(Collectors.toMap(Release::productId, r -> r));
        var items = all.items().stream().filter(i -> {
            Release r = index.get(i.id());
            return r != null && i.enabled() && categories.contains(i.categoryId()) && i.version()==r.version()
                    && !i.sku().isBlank() && i.image().equals(r.image()) && i.sku().equals(r.sku());
        }).toList();
        Set<Long> ids = items.stream().map(Item::id).collect(Collectors.toSet());
        var pairs = all.pairs().stream().filter(p -> ids.contains(p.a()) && ids.contains(p.b()))
                .map(Pair::forReader).toList();
        return Map.of("site", all.site(), "tenant", all.tenant(), "revision", all.revision(),
                "categories", all.categories().stream().filter(Category::enabled).toList(),
                "items", items, "pairs", pairs, "scope", "published-v1",
                "releases", items.stream().map(i -> Map.of("id",i.id(),"version",i.version(),"sku",i.sku(),
                        "image",i.image(),"revision",index.get(i.id()).revision())).toList());
    }

    static void requireReviewers(long submitter, long reviewer, long publisher) {
        check(submitter > 0 && reviewer > 0 && submitter != reviewer, "凭证须由另一位同事审核");
        check(publisher > 0 && publisher != submitter && publisher != reviewer, "发布人须与提交人和审核人不同");
    }

    private Candidate candidate(long id) {
        return db.query("""
                SELECT v.item_key,v.spec_version,COALESCE(v.sku,''),v.image_key,
                    p.status=0 AND k.status=0 AND u.status=0,COALESCE(e.revision,0),
                    e.state='approved' AND TRIM(e.rights_ref)<>'' AND TRIM(e.supply_ref)<>'',e.actor,
                    (SELECT h.actor FROM erp_packaging_review_log h WHERE h.tenant_id=v.tenant_id AND h.object_id=v.product_id
                     AND h.target='item' AND h.version=v.spec_version AND h.action='submit' ORDER BY h.id DESC LIMIT 1)
                FROM erp_packaging_variant v
                JOIN erp_product p ON p.tenant_id=v.tenant_id AND p.id=v.product_id AND p.deleted=0
                JOIN erp_product_category k ON k.tenant_id=p.tenant_id AND k.id=p.category_id AND k.deleted=0
                JOIN erp_product_unit u ON u.tenant_id=p.tenant_id AND u.id=p.unit_id AND u.deleted=0
                LEFT JOIN erp_packaging_evidence e ON e.tenant_id=v.tenant_id AND e.product_id=v.product_id
                   AND e.spec_version=v.spec_version AND BINARY e.image_key=BINARY v.image_key
                WHERE v.tenant_id=? AND v.product_id=?""",
                (r,i) -> new Candidate(r.getString(1),r.getInt(2),r.getString(3),r.getString(4),
                        r.getBoolean(5),r.getInt(6),r.getBoolean(7),r.getLong(8),r.getLong(9)),owner,id)
                .stream().findFirst().orElseThrow(() -> new ServiceException(404,"找不到当前商品"));
    }

    @Transactional(rollbackFor=Exception.class)
    public long transition(Action input) {
        guard();
        long user = actor(), id = input.productId();
        long rev = db.queryForObject("SELECT COALESCE((SELECT revision FROM erp_packaging_catalog WHERE tenant_id=? FOR UPDATE),0)",
                Long.class,owner);
        if (rev != input.catalogRevision()) throw new ServiceException(409,"目录已更新，请刷新后操作");
        Candidate c = candidate(id);
        if (input.specVersion()!=c.version() || input.evidenceRevision()!=c.evidence()
                || !input.sku().equals(c.sku()) || !input.image().equals(c.image()))
            throw new ServiceException(409,"规格、货号、图片或凭证已更新，请重新核对");
        long next = Math.addExact(rev,1);
        if ("publish".equals(input.action())) {
            var result=readiness.inspect(id).stream().findFirst().orElseThrow(()->new ServiceException(404,"商品不存在"));
            check(result.blockers().isEmpty(),String.join("；",result.blockers()));
            if (PackagingImage.managed(c.image())) media.original(c.image());
            check(c.active() && !c.sku().isBlank() && c.approved(), "商品须启用、填写货号并通过图权和供货审核");
            requireReviewers(c.submitter(), c.reviewer(), user);
            check(!exists(id), "当前版本已发布");
            db.update("""
                    INSERT INTO erp_packaging_publication
                    (tenant_id,product_id,spec_version,sku,image_key,evidence_revision,released_revision,released_by)
                    VALUES(?,?,?,?,?,?,?,?)""",owner,id,c.version(),c.sku(),c.image(),c.evidence(),next,user);
        } else {
            check("offline".equals(input.action()) && remove(id), "当前版本尚未发布");
        }
        audit(id,c.version(),input.action(),user,"货号 "+c.sku()+" · 凭证版本 "+c.evidence());
        advance(c.key(),input.action(),user,next,Map.of("productId",id,"specVersion",c.version(),"evidenceRevision",c.evidence()));
        return next;
    }

    private boolean exists(long id) {
        return Integer.valueOf(1).equals(db.queryForObject(
                "SELECT COUNT(*) FROM erp_packaging_publication WHERE tenant_id=? AND product_id=?", Integer.class, owner,id));
    }
    private boolean remove(long id) {
        return db.update("DELETE FROM erp_packaging_publication WHERE tenant_id=? AND product_id=?",owner,id)==1;
    }

    // Specification edits already advance the catalogue. Resubmitting evidence must advance it here.
    void invalidate(long id, int version, boolean evidenceChanged) {
        if (!enabled) return;
        guard();
        if (!remove(id)) return;
        long user = actor();
        audit(id,version,"invalidate",user,evidenceChanged ? "凭证重新提交，自动下架" : "规格或分类状态变更，自动下架");
        if (evidenceChanged) {
            long rev = db.queryForObject("SELECT revision FROM erp_packaging_catalog WHERE tenant_id=?",Long.class,owner);
            advance(candidate(id).key(),"invalidate",user,Math.addExact(rev,1),Map.of("productId",id,"specVersion",version));
        }
    }

    private void audit(long id, int version, String op, long user, String note) {
        db.update("""
                INSERT INTO erp_packaging_review_log(tenant_id,target,object_id,version,action,note,actor)
                VALUES(?,'item',?,?,?,?,?)""",owner,id,version,op,note,user);
    }
    private void advance(String key, String op, long user, long next, Object detail) {
        db.update("INSERT INTO erp_packaging_revision(tenant_id,revision,operation,object_key,actor,detail) VALUES(?,?,?,?,?,?)",
                owner,next,op,key,user,JsonUtils.toJsonString(detail));
        db.update("UPDATE erp_packaging_catalog SET revision=? WHERE tenant_id=?",next,owner);
    }
}
