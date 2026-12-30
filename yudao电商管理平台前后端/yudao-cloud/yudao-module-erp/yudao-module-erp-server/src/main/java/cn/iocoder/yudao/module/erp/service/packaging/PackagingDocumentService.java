package cn.iocoder.yudao.module.erp.service.packaging;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;

import static cn.iocoder.yudao.module.erp.service.packaging.PackagingReviewService.*;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "yudao.packaging-operations.enabled", havingValue = "true")
public class PackagingDocumentService {
    private final JdbcTemplate db;
    private final PackagingReviewService reviews;
    private final PackagingCatalogService catalog;
    private final PackagingPublicationService publication;
    private static final String CURRENT = """
            (d.item_key='' OR EXISTS (
             SELECT 1 FROM erp_packaging_variant v
             JOIN erp_product p ON p.tenant_id=v.tenant_id AND p.id=v.product_id AND p.deleted=0 AND p.status=0
             JOIN erp_product_category k ON k.tenant_id=p.tenant_id AND k.id=p.category_id AND k.deleted=0 AND k.status=0
             WHERE v.tenant_id=d.tenant_id AND BINARY v.item_key=BINARY d.item_key AND v.spec_version=d.spec_version))
            """;
    private static final String PUBLIC = """
            FROM erp_packaging_document d WHERE d.tenant_id=? AND d.state='published'
            AND d.locale IN (?, 'all') AND d.expires_on>=UTC_DATE() AND
            """ + CURRENT;

    public record FileInfo(long id,String series,int version,String kind,String item,int specVersion,String titleZh,
                           String titleEn,String locale,String due,String state,String reason,long actor,int size,
                           String digest,boolean current,boolean latest) {}
    public record Action(@Positive long id,@NotBlank String expected,
                         @NotNull @Pattern(regexp="approve|return|publish|offline") String action,
                         @Size(max=300) String reason) {}
    public record Metadata(Long previous,String kind,String item,int specVersion,String titleZh,String titleEn,
                           String locale,LocalDate due) {}
    public record PublicFile(long id,String title,int version) {}

    private static final String LIST = """
            SELECT d.id,d.series,d.version,d.kind,d.item_key,d.spec_version,d.title_zh,d.title_en,d.locale,
            d.expires_on,d.state,d.reason,d.actor,d.file_size,d.content_hash,
            """+CURRENT+"""
            , NOT EXISTS (SELECT 1 FROM erp_packaging_document n WHERE n.tenant_id=d.tenant_id AND n.series=d.series
            AND n.version>d.version)
            FROM erp_packaging_document d WHERE d.tenant_id=?
            """;

    private List<FileInfo> files(String condition,Object... params) {
        return db.query(LIST+condition,(r,i)->new FileInfo(r.getLong(1),r.getString(2),r.getInt(3),r.getString(4),
                r.getString(5),r.getInt(6),r.getString(7),r.getString(8),r.getString(9),r.getString(10),
                r.getString(11),r.getString(12),r.getLong(13),r.getInt(14),r.getString(15),r.getBoolean(16),
                r.getBoolean(17)),params);
    }

    public List<FileInfo> all() {
        return files(" ORDER BY d.id DESC",reviews.tenant());
    }

    private FileInfo get(long id) {
        return files(" AND d.id=?",reviews.tenant(),id).stream().findFirst()
                .orElseThrow(()->new ServiceException(404,"找不到该版本"));
    }

    private byte[] content(String sql,Object... params) {
        return db.query(sql,(r,i)->r.getBytes(1),params).stream().findFirst()
                .orElseThrow(()->new ServiceException(404,"文件未发布、已失效或不适用于当前站点"));
    }

    public byte[] internal(long id) {
        return content("SELECT file_pdf FROM erp_packaging_document WHERE tenant_id=? AND id=?",reviews.tenant(),id);
    }

    private String publicScope() {
        if (!publication.enabled()) return PUBLIC;
        return PUBLIC + " AND (d.item_key='' OR EXISTS (SELECT 1 " + PackagingPublicationService.LIVE +
                " WHERE r.tenant_id=d.tenant_id AND BINARY v.item_key=BINARY d.item_key AND r.spec_version=d.spec_version)) ";
    }

    public List<PublicFile> published(String key,String locale,String item,int version) {
        catalog.authorizeReader(key,locale);
        return db.query("SELECT d.id,d.title_zh,d.title_en,d.version "+publicScope()+
            " AND BINARY d.item_key=? AND d.spec_version=? ORDER BY d.id DESC",
            (r,i)->new PublicFile(r.getLong(1),r.getString("en".equals(locale)?3:2),r.getInt(4)),
            reviews.tenant(),locale,item,version);
    }

    public byte[] download(String key,String locale,long id) {
        catalog.authorizeReader(key,locale);
        return content("SELECT d.file_pdf "+publicScope()+" AND d.id=?",reviews.tenant(),locale,id);
    }

    static String digest(byte[] file) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Transactional(rollbackFor=Exception.class)
    public long submit(Metadata m, byte[] source) {
        long tenant=reviews.tenant(),user=actor();
        check(Set.of("spec","test","certificate").contains(m.kind()) && Set.of("zh-CN","en","all").contains(m.locale()),
                "资料类型或展示站点无效");
        String zh=m.titleZh().strip(),en=m.titleEn().strip();
        check(zh.length()<=140 && en.length()<=180 && ("en".equals(m.locale())||!zh.isBlank())
            && ("zh-CN".equals(m.locale())||!en.isBlank()),"请补齐对应语言的资料名称");
        check(!m.due().isBefore(LocalDate.now(ZoneOffset.UTC)) && m.due().getYear()<=9999,"请选择有效日期");
        boolean company="certificate".equals(m.kind());
        check(company ? m.item().isEmpty() && m.specVersion()==0 : !m.item().isBlank() && m.specVersion()>0,"请核对资料适用产品");
        byte[] file=PackagingPdf.flatten(source);
        reviews.lockCatalog();
        if (!company) {
            check(Objects.equals(1,db.queryForObject("""
                    SELECT count(*) FROM erp_packaging_variant WHERE tenant_id=? AND BINARY item_key=? AND spec_version=?""",
                    Integer.class,tenant,m.item(),m.specVersion())),"商品版本变化，请刷新后重新提交");
        }
        String series=UUID.randomUUID().toString().replace("-","");
        int version=1;
        if (m.previous()!=null) {
            FileInfo prior=get(m.previous());
            check(prior.latest() && (!Set.of("pending","approved").contains(prior.state()) || !prior.current() ||
                   LocalDate.parse(prior.due()).isBefore(LocalDate.now(ZoneOffset.UTC))),"请先处理当前待审版本");
            check(prior.kind().equals(m.kind()) && prior.item().equals(m.item()) && prior.locale().equals(m.locale()),
                    "续版须与原产品、类型和站点一致");
            series=prior.series();
            version=prior.version()+1;
        }
        String hash=digest(source);
        Integer duplicates=db.queryForObject("""
                SELECT COUNT(*) FROM erp_packaging_document WHERE tenant_id=? AND kind=? AND item_key=?
                AND spec_version=? AND locale=? AND state IN ('published','pending','approved')
                AND expires_on>=UTC_DATE() AND content_hash=?""",Integer.class,tenant,m.kind(),m.item(),m.specVersion(),m.locale(),hash);
        check(Objects.equals(duplicates,0),"该文件已存在，勿重复提交");
        db.update("""
                INSERT INTO erp_packaging_document(tenant_id,series,version,kind,item_key,spec_version,title_zh,title_en,
                locale,expires_on,state,actor,created_by,file_pdf,content_hash,file_size)
                VALUES(?,?,?,?,?,?,?,?,?,?,'pending',?,?,?,?,?)""",tenant,series,version,m.kind(),m.item(),m.specVersion(),
                zh,en,m.locale(),m.due(),user,user,file,hash,file.length);
        long id=Objects.requireNonNull(db.queryForObject(
                "SELECT id FROM erp_packaging_document WHERE tenant_id=? AND series=? AND version=?",Long.class,tenant,series,version));
        reviews.record("file",id,version,"submit",zh.isEmpty()?en:zh);
        return id;
    }

    static String next(String state,String action,String reason,boolean valid,boolean latest) {
        if ("offline".equals(action) && "published".equals(state)) return "offline";
        if ("return".equals(action) && Set.of("approved","pending").contains(state) && latest) {
            check(!reason.isBlank(),"请填写退回原因");
            return "returned";
        }
        check(valid && latest,"资料已到期或版本已变更，需要重新提交");
        if ("pending".equals(state) && "approve".equals(action)) return "approved";
        if ("approved".equals(state) && "publish".equals(action)) return "published";
        throw new ServiceException(409,"资料状态已变化，请刷新后重试");
    }

    @Transactional(rollbackFor=Exception.class)
    public void transition(Action command) {
        reviews.lockCatalog();
        FileInfo f=get(command.id());
        if (!command.expected().equals(f.state())) throw new ServiceException(409,"资料状态已变化，请刷新");
        String note=Objects.toString(command.reason(),"").strip();
        boolean valid=f.current()&&!LocalDate.parse(f.due()).isBefore(LocalDate.now(ZoneOffset.UTC));
        String state=next(f.state(),command.action(),note,valid,f.latest());
        if (publication.enabled() && "approved".equals(state)) check(f.actor()!=actor(),"不能审核本人提交的资料");
        if ("published".equals(state)) {
            if (publication.enabled()) {
                Long creator = db.queryForObject(
                        "SELECT created_by FROM erp_packaging_document WHERE tenant_id=? AND id=?",
                        Long.class, reviews.tenant(), f.id());
                PackagingPublicationService.requireReviewers(creator == null ? 0L : creator, f.actor(), actor());
                if (!f.item().isEmpty()) check(Integer.valueOf(1).equals(db.queryForObject(
                        "SELECT COUNT(*) " + PackagingPublicationService.LIVE
                        + " WHERE r.tenant_id=? AND BINARY v.item_key=? AND r.spec_version=?",
                        Integer.class, reviews.tenant(), f.item(), f.specVersion())),"请先发布当前商品版本");
            }
            for(FileInfo previous:files(" AND d.series=? AND d.state='published'",reviews.tenant(),f.series())){
                db.update("UPDATE erp_packaging_document SET state='replaced',actor=? WHERE tenant_id=? AND id=?",
                        actor(),reviews.tenant(),previous.id());
                reviews.record("file",previous.id(),previous.version(),"replaced","由 V"+f.version()+" 替换");
            }
        }
        db.update("UPDATE erp_packaging_document SET state=?,reason=?,actor=? WHERE tenant_id=? AND id=?",
                state,note,actor(),reviews.tenant(),f.id());
        reviews.record("file",f.id(),f.version(),command.action(),note);
    }
}
