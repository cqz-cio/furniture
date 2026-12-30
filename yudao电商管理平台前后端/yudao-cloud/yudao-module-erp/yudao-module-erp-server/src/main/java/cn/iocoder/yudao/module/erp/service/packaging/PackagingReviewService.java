package cn.iocoder.yudao.module.erp.service.packaging;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@ConditionalOnProperty(name = "yudao.packaging-operations.enabled", havingValue = "true")
public class PackagingReviewService {
    private final JdbcTemplate db;
    private final long configured;
    private final PackagingPublicationService publication;
    private final PackagingMediaService media;

    public PackagingReviewService(JdbcTemplate db, PackagingPublicationService publication, PackagingMediaService media, @Value("${yudao.packaging-catalog.tenant-id}") long configured) {
        this.db=db;
        this.configured=configured;
        this.publication=publication;
        this.media=media;
    }

    static void check(boolean ok, String message) {
        if (!ok) throw new ServiceException(422,message);
    }

    long tenant() {
        if (configured < 2 || configured != TenantContextHolder.getRequiredTenantId())
            throw new ServiceException(403,"未接入该包装站");
        return configured;
    }

    static long actor() {
        Long id=SecurityFrameworkUtils.getLoginUserId();
        if (id==null) throw new ServiceException(403,"请使用有权限的 ERP 账号");
        return id;
    }

    void lockCatalog() {
        db.queryForObject("SELECT revision FROM erp_packaging_catalog WHERE tenant_id=? FOR UPDATE",Long.class,tenant());
    }

    void record(String type, long target, int version, String action, String note) {
        db.update("""
                INSERT INTO erp_packaging_review_log(tenant_id,target,object_id,version,action,note,actor)
                VALUES(?,?,?,?,?,?,?)""",tenant(),type,target,version,action,note,actor());
    }

    public record Evidence(long productId, int specVersion, String image, String rights, String supply,
                           String state, int revision, long actor, String updated) {}
    public record Change(@Positive long productId, @Positive int specVersion, @NotBlank String image,
                         @PositiveOrZero int revision, @NotNull @Pattern(regexp="submit|approve|return") String action,
                         @Size(max=400) String rights, @Size(max=400) String supply, @Size(max=300) String note) {}

    public List<Evidence> evidence() {
        return db.query("""
                SELECT e.product_id,e.spec_version,e.image_key,e.rights_ref,e.supply_ref,e.state,e.revision,
                       e.actor,DATE_FORMAT(e.updated_at,'%Y-%m-%d %H:%i')
                FROM erp_packaging_evidence e JOIN erp_packaging_variant v ON e.product_id=v.product_id
                  AND e.tenant_id=v.tenant_id AND e.spec_version=v.spec_version
                WHERE e.tenant_id=?""", (r,i)->new Evidence(r.getLong(1),r.getInt(2),r.getString(3),r.getString(4),
                r.getString(5),r.getString(6),r.getInt(7),r.getLong(8),r.getString(9)),tenant());
    }

    public List<Map<String,Object>> history(String type,long id) {
        check("file".equals(type)||"item".equals(type),"未知的记录类型");
        return db.queryForList("""
                SELECT version,action,note,actor,DATE_FORMAT(created_at,'%Y-%m-%d %H:%i:%s') AS stamp
                FROM erp_packaging_review_log WHERE tenant_id=? AND target=? AND object_id=?
                ORDER BY id DESC LIMIT 30""",tenant(),type,id);
    }

    @Transactional(rollbackFor=Exception.class)
    public void change(Change input) {
        lockCatalog();
        long owner=tenant(),id=input.productId();
        Integer current=db.queryForObject("""
                SELECT COUNT(*) FROM erp_packaging_variant WHERE tenant_id=? AND product_id=?
                AND spec_version=? AND BINARY image_key=? AND sku IS NOT NULL AND TRIM(sku)<>''""",
                Integer.class,owner,id,input.specVersion(),input.image());
        check(Integer.valueOf(1).equals(current),"请先补齐货号，并刷新核对当前商品版本和图片");
        List<Evidence> rows=evidence();
        Evidence previous=rows.stream().filter(x->x.productId()==id).findFirst().orElse(null);
        if ((previous==null?0:previous.revision())!=input.revision())
            throw new ServiceException(409,"凭证已更新，请刷新后再核对");
        String action=input.action(),note=Objects.toString(input.note(),"").strip();
        if ("submit".equals(action)) {
            boolean pending=previous!=null && "pending".equals(previous.state()) && previous.image().equals(input.image());
            check(!pending,"已在审核中");
            publication.invalidate(id,input.specVersion(),true);
            String rights=Objects.toString(input.rights(),"").strip(),supply=Objects.toString(input.supply(),"").strip();
            check(!rights.isBlank()&&!supply.isBlank(),"请分别填写图权和供货凭证编号");
            media.ensure(input.image(),rights);
            db.update("""
                    INSERT INTO erp_packaging_evidence(tenant_id,product_id,spec_version,image_key,rights_ref,supply_ref,state,revision,actor)
                    VALUES(?,?,?,?,?,?,'pending',1,?) ON DUPLICATE KEY UPDATE image_key=VALUES(image_key),
                    rights_ref=VALUES(rights_ref),supply_ref=VALUES(supply_ref),state='pending',revision=revision+1,
                    actor=VALUES(actor)""",owner,id,input.specVersion(),input.image(),rights,supply,actor());
            note="图片 "+input.image()+" · 图权 "+rights+" · 供货 "+supply;
        } else {
            check(previous!=null && previous.image().equals(input.image()) && "pending".equals(previous.state()),"凭证未处于待审核状态");
            boolean approve="approve".equals(action);
            if (publication.enabled() && approve) check(previous.actor()!=actor(),"不能审核本人提交的凭证");
            check(approve||!note.isBlank(),"请说明退回原因");
            db.update("""
                    UPDATE erp_packaging_evidence SET state=?,revision=revision+1,actor=?
                    WHERE tenant_id=? AND product_id=? AND spec_version=?""",
                    approve?"approved":"returned",actor(),owner,id,input.specVersion());
        }
        record("item",id,input.specVersion(),action,note);
    }
}
