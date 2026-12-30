package cn.iocoder.yudao.module.erp.service.packaging;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

import static cn.iocoder.yudao.module.erp.service.packaging.PackagingCatalogRules.*;
import static cn.iocoder.yudao.module.erp.service.packaging.PackagingReviewService.actor;
import static cn.iocoder.yudao.module.erp.service.packaging.PackagingReviewService.check;

@Service
@ConditionalOnProperty(name="yudao.packaging-catalog.enabled",havingValue="true")
public class PackagingMediaService {
    private final JdbcTemplate db;
    private final long owner;
    private final boolean enabled;

    public PackagingMediaService(JdbcTemplate db,
            @Value("${yudao.packaging-catalog.tenant-id}") long owner,
            @Value("${yudao.packaging-catalog.publication-enabled:false}") boolean enabled) {
        this.db=db;
        this.owner=owner;
        this.enabled=enabled;
    }

    public record Asset(String key, String title, String rights, int width, int height, boolean archived,
                        String thumbnail, long creator, String uploaded, int uses) {}
    public record Photo(String mime, byte[] bytes) {}
    public record Page(int total, List<Asset> rows) {}
    public record Upload(String key, boolean reused) {}

    private void guard() {
        if (!enabled || owner<2 || TenantContextHolder.getRequiredTenantId()!=owner)
            throw new ServiceException(403,"该租户未开通包装商品素材库");
    }

    private void lock() {
        guard();
        db.queryForObject("SELECT revision FROM erp_packaging_catalog WHERE tenant_id=? FOR UPDATE", Long.class,owner);
    }

    private void event(String key,String operation) {
        db.update("INSERT INTO erp_packaging_image_event(tenant_id,image_key,operation,actor) VALUES(?,?,?,?)",
                owner,key,operation,actor());
    }

    static String field(String s,int max,String label) {
        String value=s==null?"":s.strip();
        require(!value.isBlank() && value.length()<=max && value.codePoints().noneMatch(Character::isISOControl),
                "请检查"+label+"，必填且不超过 "+max+" 个字符");
        return value;
    }

    @Transactional(rollbackFor=Exception.class)
    public Upload upload(String title,String rights,byte[] bytes) {
        guard();
        title=field(title,128,"素材名称");
        rights=field(rights,400,"图片授权凭证编号");
        var image=PackagingImage.decode(bytes);
        lock();
        var stored=db.queryForList("""
                SELECT image_key,rights_ref,archived+0 AS archived FROM erp_packaging_image
                WHERE tenant_id=? AND digest=?""",owner,image.digest());
        if (!stored.isEmpty()) {
            var row=stored.get(0);
            check(((Number)row.get("archived")).intValue()==0,"相同图片已归档，请先在素材库恢复");
            check(rights.equals(row.get("rights_ref")),"该图片已有其他授权记录，请核对原素材，不能覆盖");
            return new Upload((String)row.get("image_key"),true);
        }
        db.update("""
                INSERT INTO erp_packaging_image(tenant_id,image_key,title,rights_ref,digest,mime,pixel_width,
                  pixel_height,picture,thumbnail,created_by) VALUES(?,?,?,?,?,?,?,?,?,?,?)""",
                owner,image.key(),title,rights,image.digest(),image.mime(),image.width(),image.height(),
                image.data(),image.thumb(),actor());
        event(image.key(),"upload");
        return new Upload(image.key(),false);
    }

    private static String dataUrl(byte[] thumbnail) {
        return "data:image/jpeg;base64,"+Base64.getEncoder().encodeToString(thumbnail);
    }

    @Transactional(readOnly=true)
    public Page page(String query,boolean archived,int page) {
        guard();
        require(page>0 && page<=100000 && query.length()<=128,"请检查页码或搜索内容");
        String condition=" WHERE m.tenant_id=? AND m.archived=? AND (LOCATE(?,m.title)>0 OR LOCATE(?,m.image_key)>0)";
        String q=query.strip();
        int total=db.queryForObject("SELECT COUNT(*) FROM erp_packaging_image m"+condition,Integer.class,owner,archived,q,q);
        var rows=db.query("""
                SELECT m.image_key,m.title,m.rights_ref,m.pixel_width,m.pixel_height,m.archived,m.thumbnail,
                   m.created_by,DATE_FORMAT(m.created_at,'%Y-%m-%d %H:%i'),
                   (SELECT COUNT(*) FROM erp_packaging_variant v WHERE v.tenant_id=m.tenant_id AND BINARY v.image_key=m.image_key)
                FROM erp_packaging_image m""" + condition+" ORDER BY m.created_at DESC,m.image_key LIMIT 12 OFFSET ?",
                (r,i)->new Asset(r.getString(1),r.getString(2),r.getString(3),r.getInt(4),r.getInt(5),r.getBoolean(6),
                   dataUrl(r.getBytes(7)),r.getLong(8),r.getString(9),r.getInt(10)),owner,archived,q,q,(page-1)*12);
        return new Page(total,rows);
    }

    void previews(Map<String,String> result) {
        guard();
        db.query("""
                SELECT m.image_key,m.thumbnail FROM erp_packaging_image m WHERE m.tenant_id=? AND m.archived=0
                  AND EXISTS(SELECT 1 FROM erp_packaging_variant v WHERE v.tenant_id=m.tenant_id AND BINARY v.image_key=m.image_key)
                """, r->{result.put(r.getString(1),dataUrl(r.getBytes(2)));},owner);
    }

    @Transactional(rollbackFor=Exception.class)
    public void archive(String key,boolean archived) {
        lock();
        require(PackagingImage.managed(key),"请选择本租户上传的图片");
        check(!archived || db.queryForObject("""
            SELECT COUNT(*) FROM erp_packaging_variant WHERE tenant_id=? AND BINARY image_key=?""",
                Integer.class,owner,key)==0,"仍有商品使用该图片，请先更换图片，再归档");
        if (db.update("UPDATE erp_packaging_image SET archived=? WHERE tenant_id=? AND image_key=? AND archived<>?",
                archived,owner,key,archived)!=1) throw new ServiceException(409,"素材不存在或状态已更新");
        event(key,archived?"archive":"restore");
    }

    void ensure(String key, String proof) {
        if (IMAGES.contains(key)) return;
        guard();
        check(PackagingImage.managed(key),"请选择可用的商品图");
        var found=db.queryForList("SELECT rights_ref FROM erp_packaging_image WHERE tenant_id=? AND image_key=? AND archived=0",
                String.class,owner,key);
        check(found.size()==1,"图片不存在、已归档或不属于本租户");
        check(proof==null || proof.equals(found.get(0)),"请使用当前图片对应的授权凭证编号");
    }

    public Photo original(String key) {
        guard();
        require(PackagingImage.managed(key),"请选择本租户商品图");
        return db.query("SELECT mime,picture,digest FROM erp_packaging_image WHERE tenant_id=? AND image_key=? AND archived=0",
                (r,i)->{
                    byte[] bytes=r.getBytes(2);
                    String hash=PackagingImage.hash(bytes);
                    check(hash.equals(r.getString(3)) && key.equals("pkg-"+hash.substring(0,40)), "图片内容已变化，请重新上传");
                    return new Photo(r.getString(1),bytes);
                },owner,key).stream().findFirst().orElseThrow(()->new ServiceException(404,"素材不可用"));
    }
}
