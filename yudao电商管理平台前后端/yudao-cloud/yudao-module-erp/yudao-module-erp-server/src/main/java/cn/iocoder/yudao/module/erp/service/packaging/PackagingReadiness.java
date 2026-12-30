package cn.iocoder.yudao.module.erp.service.packaging;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.nio.file.*;
import java.util.*;

/** ERP-only check results. The exact same rules run again under the publication lock. */
@Service
@ConditionalOnProperty(name="yudao.packaging-catalog.enabled",havingValue="true")
public class PackagingReadiness {
    private final JdbcTemplate db;
    private final long owner;
    private final String directory;
    public PackagingReadiness(JdbcTemplate db,@Value("${yudao.packaging-catalog.tenant-id}") long owner,
                              @Value("${yudao.packaging-catalog.preview-directory:}") String directory) {
        this.db=db;
        this.owner=owner;
        this.directory=directory;
    }

    public record Result(long productId,int version,List<String> blockers,List<String> warnings,String mediaRights) {}
    record Facts(long id,int version,boolean active,String sku,boolean translated,boolean hasSize,
                 boolean packKnown,boolean imageOk,String mediaRights,String rights,String supply,String review,
                 boolean submitterIndependent,boolean small) {}

    static Result check(Facts row) {
        var errors=new ArrayList<String>();
        var notes=new ArrayList<String>();
        if (!row.active()) errors.add("请启用商品、所属分类和计量单位");
        if (row.sku().isBlank()) errors.add("请补齐公开货号");
        if (!row.translated()) errors.add("请补齐中英文品名、材质、说明及所属分类信息");
        if (!row.imageOk()) errors.add("商品图不可用，请从本租户素材库重新选图");
        if (row.rights().isBlank()) errors.add("缺少当前版本的图片授权凭证");
        else if (!row.mediaRights().isBlank() && !row.mediaRights().equals(row.rights()))
            errors.add("图片授权编号与素材记录不一致");
        if (row.supply().isBlank()) errors.add("缺少当前版本的供货记录");
        switch (row.review()) {
            case "approved" -> { if (!row.submitterIndependent()) errors.add("请由其他同事独立审核凭证"); }
            case "pending" -> errors.add("等待审核人核对凭证");
            case "returned" -> errors.add("凭证已退回，请补充后重新送审");
            default -> { if (!row.rights().isBlank() && !row.supply().isBlank()) errors.add("请提交当前版本凭证审核"); }
        }
        if (!row.hasSize()) notes.add("尺寸或容量待补充");
        if (!row.packKnown()) notes.add("箱规未知，前台不提供按箱换算");
        if (row.small()) notes.add("图片长边不足 600 像素，建议补充清晰原图");
        return new Result(row.id(),row.version(),List.copyOf(errors),List.copyOf(notes),row.mediaRights());
    }

    private boolean builtIn(String image) {
        if (!PackagingCatalogRules.IMAGES.contains(image) || directory.isBlank()) return false;
        Path path=Path.of(directory).resolve(image+".webp");
        if (!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)) return false;
        try (var stream=Files.newInputStream(path)) {
            byte[] bytes=stream.readNBytes(16);
            if (bytes.length!=16 || Files.size(path)<20) return false;
            return new String(bytes,0,4,java.nio.charset.StandardCharsets.US_ASCII).equals("RIFF")
                    && new String(bytes,8,7,java.nio.charset.StandardCharsets.US_ASCII).equals("WEBPVP8");
        } catch (java.io.IOException missing) {
            return false;
        }
    }

    public List<Result> inspect(Long productId) {
        if (owner<2 || TenantContextHolder.getRequiredTenantId()!=owner)
            throw new ServiceException(403,"请使用包装站所属租户");
        String sql="""
            SELECT v.product_id,v.spec_version,COALESCE(v.sku,'') sku,v.image_key,
              (p.status=0 AND k.status=0 AND u.status=0) active,
              (TRIM(p.name)<>'' AND TRIM(v.name_en)<>'' AND TRIM(v.material_zh)<>'' AND TRIM(v.material_en)<>''
                AND TRIM(v.description_zh)<>'' AND TRIM(v.description_en)<>'' AND TRIM(k.name)<>''
                AND TRIM(c.name_en)<>'' AND TRIM(c.slug)<>'') translated,
              (TRIM(v.capacity)<>'' OR (TRIM(p.standard)<>'' AND TRIM(v.size_en)<>'')) has_size,
              v.pieces_per_carton>0 pack_known,COALESCE(e.rights_ref,'') rights_ref,COALESCE(e.supply_ref,'') supply_ref,
              COALESCE(e.state,'') review_state,COALESCE(m.rights_ref,'') media_ref,
              (m.image_key=CONCAT('pkg-',LEFT(m.digest,40)) AND OCTET_LENGTH(m.picture)>0) has_image,
              GREATEST(m.pixel_width,m.pixel_height)<600 small_image,
              (e.actor<>(SELECT h.actor FROM erp_packaging_review_log h WHERE h.tenant_id=v.tenant_id
                AND h.target='item' AND h.object_id=v.product_id AND h.version=v.spec_version
                AND h.action='submit' ORDER BY h.id DESC LIMIT 1)) independent
            FROM erp_packaging_variant v
            LEFT JOIN erp_product p ON p.tenant_id=v.tenant_id AND p.id=v.product_id AND p.deleted=0
            LEFT JOIN erp_product_category k ON k.tenant_id=v.tenant_id AND k.id=p.category_id AND k.deleted=0
            LEFT JOIN erp_packaging_category c ON c.tenant_id=v.tenant_id AND c.category_id=p.category_id
            LEFT JOIN erp_product_unit u ON u.tenant_id=v.tenant_id AND u.id=p.unit_id AND u.deleted=0
            LEFT JOIN erp_packaging_evidence e ON e.tenant_id=v.tenant_id AND e.product_id=v.product_id
                  AND e.spec_version=v.spec_version AND BINARY e.image_key=BINARY v.image_key
            LEFT JOIN erp_packaging_image m ON m.tenant_id=v.tenant_id AND m.image_key=BINARY v.image_key AND m.archived=0
            WHERE v.tenant_id=?
            """;
        return db.query(sql+(productId==null?" ORDER BY v.product_id":" AND v.product_id=?"),
                (r,i)->check(new Facts(r.getLong("product_id"),r.getInt("spec_version"),r.getBoolean("active"),
                r.getString("sku"),r.getBoolean("translated"),r.getBoolean("has_size"),r.getBoolean("pack_known"),
                r.getBoolean("has_image") || builtIn(r.getString("image_key")),r.getString("media_ref"),
                r.getString("rights_ref"),r.getString("supply_ref"),r.getString("review_state"),
                r.getBoolean("independent"),r.getBoolean("small_image"))),
                productId==null?new Object[]{owner}:new Object[]{owner,productId});
    }
}
