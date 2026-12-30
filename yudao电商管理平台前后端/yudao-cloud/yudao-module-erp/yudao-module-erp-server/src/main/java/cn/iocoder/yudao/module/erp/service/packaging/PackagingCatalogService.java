package cn.iocoder.yudao.module.erp.service.packaging;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Objects;

import static cn.iocoder.yudao.module.erp.service.packaging.PackagingCatalogRules.*;

/** The advisory reader cursor is not permission to write to the catalogue. All edits lock one tenant row. */
@Service
@ConditionalOnProperty(name = "yudao.packaging-catalog.enabled", havingValue = "true")
public class PackagingCatalogService {
    private final JdbcTemplate db;
    private final long owner;
    private final String secret;
    private final PackagingPublicationService publication;
    private final PackagingMediaService media;
    @Value("${yudao.packaging-catalog.preview-directory:}")
    private String previewDirectory;

    /** Internal only. Never derive a path from a request or include data URLs in the store's projection. */
    private Map<String,String> previews() {
        if (!publication.enabled() || previewDirectory.isBlank()) return Map.of();
        var root = java.nio.file.Path.of(previewDirectory);
        var images = new java.util.HashMap<String,String>();
        for (String key : IMAGES) {
            var path = root.resolve(key + ".webp");
            try {
                if (!java.nio.file.Files.isRegularFile(path,java.nio.file.LinkOption.NOFOLLOW_LINKS)
                        || java.nio.file.Files.size(path)>65536) continue;
                byte[] bytes = java.nio.file.Files.readAllBytes(path);
                if (bytes.length >= 12 && "WEBP".equals(new String(bytes,8,4,StandardCharsets.US_ASCII))) {
                    images.put(key,"data:image/webp;base64," + java.util.Base64.getEncoder().encodeToString(bytes));
                }
            } catch (java.io.IOException unavailable) {
                // A missing thumbnail never makes an unpublished product public.
            }
        }
        media.previews(images);
        return images;
    }

    public PackagingCatalogService(JdbcTemplate db, PackagingPublicationService publication, PackagingMediaService media,
            @Value("${yudao.packaging-catalog.tenant-id}") long owner,
            @Value("${yudao.packaging-catalog.secret}") String secret) {
        if (owner < 2 || !secret.matches("[a-zA-Z0-9_-]{32,128}")) {
            throw new IllegalArgumentException("Missing packaging tenant or reader key");
        }
        this.db = db;
        this.owner = owner;
        this.secret = secret;
        this.publication = publication;
        this.media = media;
    }

    private void checkTenant() {
        if (TenantContextHolder.getRequiredTenantId() != owner) {
            throw new ServiceException(403, "当前租户未接入包装商品库");
        }
    }

    private long revision() {
        return db.queryForObject("SELECT COALESCE(MAX(revision),0) FROM erp_packaging_catalog WHERE tenant_id=?",
                Long.class, owner);
    }

    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Map<String, Object> state() {
        checkTenant();
        long rev = revision();
        List<Reader> clients = db.query("""
                SELECT locale,revision,UNIX_TIMESTAMP(last_seen)*1000 ts FROM erp_packaging_reader
                WHERE tenant_id=? ORDER BY locale""",
                (rs, row) -> new Reader(rs.getString(1), rs.getLong(2), rs.getLong(3)), owner);
        List<History> recent = db.query("""
                SELECT revision,operation,object_key,actor,UNIX_TIMESTAMP(created_at)*1000 ts
                FROM erp_packaging_revision WHERE tenant_id=? ORDER BY revision DESC LIMIT 20""",
                (rs, row) -> new History(rs.getLong(1), rs.getString(2), rs.getString(3),
                        rs.getLong(4), rs.getLong(5)), owner);
        return Map.of("catalog", snapshot(rev, true), "readers", clients, "history", recent,
                "images", IMAGES, "scenes", SCENES, "sources", SOURCES, "publicationEnabled",publication.enabled(),
                "publishedIds",publication.releases().stream().map(PackagingPublicationService.Release::productId).toList(),
                "imagePreviews",previews());
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Map<String, Object> read(String key, String locale, long after) {
        authorizeReader(key, locale);
        long rev = revision();
        require(after >= 0 && after <= rev, "目录版本不匹配");
        db.update("""
                INSERT INTO erp_packaging_reader(tenant_id,locale,revision,last_seen) VALUES(?,?,?,NOW())
                ON DUPLICATE KEY UPDATE last_seen=IF(revision<>? OR last_seen<NOW()-INTERVAL 25 SECOND,
                NOW(),last_seen),revision=?""", owner, locale, after, after, after);
        if (publication.enabled()) {
            if (rev == after && rev > 0) return Map.of("revision", rev, "scope", "published-v1");
            return Map.of("revision", rev, "scope", "published-v1", "catalog", publication.reader(snapshot(rev, false)));
        }
        if (rev == after) return Map.of("revision", rev);
        return Map.of("revision", rev, "catalog", snapshot(rev, false));
    }

    @Transactional(readOnly=true, isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public PackagingMediaService.Photo readImage(String key, String locale, long expected, String image) {
        authorizeReader(key,locale);
        if (!publication.enabled() || !PackagingImage.managed(image) || expected != revision()
                || count("SELECT COUNT(*) " + PackagingPublicationService.LIVE
                + " WHERE r.tenant_id=? AND BINARY r.image_key=?",owner,image)==0)
            throw new ServiceException(404,"该版本没有可用的商品图片");
        return media.original(image);
    }

    void authorizeReader(String key, String locale) {
        if (key == null || !MessageDigest.isEqual(secret.getBytes(StandardCharsets.UTF_8),
                key.getBytes(StandardCharsets.UTF_8))) throw new ServiceException(403, "目录读取凭证无效");
        checkTenant();
        require(Set.of("en", "zh-CN").contains(locale), "不支持该语种");
    }

    private Snapshot snapshot(long rev, boolean internal) {
        List<Category> categories = db.query("""
                SELECT c.id,m.slug,c.name,m.name_en,m.scene,m.intro_zh,m.intro_en,c.sort,c.status
                FROM erp_packaging_category m
                JOIN erp_product_category c ON c.id=m.category_id AND c.tenant_id=m.tenant_id AND c.deleted=0
                WHERE m.tenant_id=? ORDER BY c.sort,c.id""",
                (r, i) -> new Category(r.getLong(1), r.getString(2), r.getString(3), r.getString(4),
                        r.getString(5), r.getString(6), r.getString(7), r.getInt(8), r.getInt(9) == 0), owner);
        List<Item> items = db.query("""
                SELECT p.id,m.item_key,m.slug,m.sku,p.category_id,m.spec_version,p.name,m.name_en,
                  m.material_zh,m.material_en,p.standard,m.size_en,m.capacity,m.pieces_per_carton,
                  m.description_zh,m.description_en,m.image_key,m.source_key,m.source_page,m.sort_order,p.status
                FROM erp_packaging_variant m
                JOIN erp_product p ON p.id=m.product_id AND p.tenant_id=m.tenant_id AND p.deleted=0
                JOIN erp_product_unit u ON u.id=p.unit_id AND u.tenant_id=p.tenant_id AND u.deleted=0 AND u.status=0
                WHERE m.tenant_id=? ORDER BY m.sort_order,p.id""",
                (r, i) -> new Item(r.getLong(1), r.getString(2), r.getString(3), Objects.toString(r.getString(4), ""),
                        r.getLong(5), r.getInt(6), r.getString(7), r.getString(8), r.getString(9), r.getString(10),
                        r.getString(11), r.getString(12), r.getString(13), r.getObject(14, Integer.class),
                        r.getString(15), r.getString(16), r.getString(17), r.getString(18), r.getInt(19),
                        r.getInt(20), r.getInt(21) == 0), owner);
        require(items.size() == count("SELECT COUNT(*) FROM erp_packaging_variant WHERE tenant_id=?", owner)
                && categories.size() == count("SELECT COUNT(*) FROM erp_packaging_category WHERE tenant_id=?", owner),
                "ERP 主档有缺失或计量单位停用，请先核对");
        List<Pair> pairs = db.query("""
                SELECT product_a,product_b,version_a,version_b,confirmed,evidence FROM erp_packaging_accessory
                WHERE tenant_id=? ORDER BY product_a,product_b""",
                (r, i) -> new Pair(r.getLong(1), r.getLong(2), r.getInt(3), r.getInt(4),
                        r.getBoolean(5) && !r.getString(6).isBlank(), r.getString(6)), owner);
        Map<Long, Item> index = items.stream().collect(java.util.stream.Collectors.toMap(Item::id, v -> v));
        pairs = pairs.stream().map(p -> {
            Item a = index.get(p.a()), b = index.get(p.b());
            require(a != null && b != null && p.a() < p.b(), "配件关系不完整");
            boolean valid = p.confirmed() && p.versionA() == a.version() && p.versionB() == b.version()
                    && a.enabled() && b.enabled();
            Pair current = new Pair(p.a(), p.b(), a.version(), b.version(), valid, valid ? p.evidence() : "");
            return internal ? current : current.forReader();
        }).toList();
        return new Snapshot("packaging", owner, rev, categories, items, pairs);
    }

    private int count(String sql, Object... args) {
        return db.queryForObject(sql, Integer.class, args);
    }

    private long insert(String sql, Object... values) {
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        db.update(conn -> {
            PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < values.length; i++) ps.setObject(i + 1, values[i]);
            return ps;
        }, keys);
        return Objects.requireNonNull(keys.getKey()).longValue();
    }

    @Transactional(rollbackFor = Exception.class)
    public long change(JsonNode input, boolean verifying) {
        checkTenant();
        Long user = SecurityFrameworkUtils.getLoginUserId();
        if (user == null) throw new ServiceException(403, "请使用有权限的 ERP 账号");
        long expected = number(input, "revision", 0, Long.MAX_VALUE - 1);
        String operation = verifying ? "confirm" : string(input, "operation", 24, true);
        JsonNode body = input.path("data");
        require(body.isObject(), "缺少目录数据");
        db.update("INSERT INTO erp_packaging_catalog(tenant_id) VALUES(?) ON DUPLICATE KEY UPDATE tenant_id=tenant_id", owner);
        long rev = db.queryForObject("SELECT revision FROM erp_packaging_catalog WHERE tenant_id=? FOR UPDATE",
                Long.class, owner);
        if (rev != expected) throw new ServiceException(409, "目录已被更新，请刷新后重新核对");
        Snapshot current = snapshot(rev, true);
        String key = switch (operation) {
            case "category" -> saveCategory(current, body, user);
            case "item" -> saveItem(current, body, user);
            case "recommend", "remove" -> savePair(current, body, operation, user);
            case "confirm" -> {
                require(verifying, "需要核实配件权限");
                yield savePair(current, body, operation, user);
            }
            default -> throw bad("未知的目录操作");
        };
        // Keep the affected record for audit and reconstructing older, versioned specifications.
        Snapshot after = snapshot(rev + 1, true);
        Object detail = switch (operation) {
            case "category" -> after.categories().stream().filter(c -> c.slug().equals(key)).findFirst().orElseThrow();
            case "item" -> after.items().stream().filter(p -> p.key().equals(key)).findFirst().orElseThrow();
            case "remove" -> Map.of("removed", key);
            default -> after.pairs().stream().filter(p -> key.equals(p.a() + "/" + p.b())).findFirst().orElseThrow();
        };
        db.update("INSERT INTO erp_packaging_revision(tenant_id,revision,operation,object_key,actor,detail) VALUES(?,?,?,?,?,?)",
                owner, rev + 1, operation, key, user, JsonUtils.toJsonString(detail));
        db.update("UPDATE erp_packaging_catalog SET revision=? WHERE tenant_id=?", rev + 1, owner);
        return rev + 1;
    }

    private String saveCategory(Snapshot current, JsonNode body, long user) {
        long id = number(body, "id", 0, Long.MAX_VALUE);
        Category row = category(body, id);
        require(current.items().stream().noneMatch(p -> p.slug().equals(row.slug())), "分类网址与商品冲突");
        require(current.categories().stream().noneMatch(c -> c.id() != row.id() && c.slug().equals(row.slug())),
                "该分类网址已使用");
        require(count("SELECT COUNT(*) FROM erp_product_category WHERE tenant_id=? AND deleted=0 AND parent_id=0 AND name=? AND id<>?",
                owner, row.nameZh(), id) == 0, "ERP 已有同名分类");
        if (id == 0) {
            require(current.categories().size() < 100, "超出本机目录分类容量");
            String code = "PKG-" + row.slug();
            require(count("SELECT COUNT(*) FROM erp_product_category WHERE tenant_id=? AND code=? AND deleted=0",
                    owner, code) == 0, "ERP 分类编号已存在");
            id = insert("""
                    INSERT INTO erp_product_category(tenant_id,parent_id,name,code,sort,status,creator,updater)
                    VALUES(?,0,?,?,?,?,?,?)""", owner, row.nameZh(), code, row.sort(), row.enabled() ? 0 : 1, user, user);
            db.update("""
                    INSERT INTO erp_packaging_category(tenant_id,category_id,slug,name_en,scene,intro_zh,intro_en)
                    VALUES(?,?,?,?,?,?,?)""", owner, id, row.slug(), row.nameEn(), row.scene(), row.introZh(), row.introEn());
        } else {
            Category old = findCategory(current, id);
            require(row.slug().equals(old.slug()), "已使用的分类网址不可更改");
            require(!old.equals(row), "分类没有变化");
            db.update("UPDATE erp_product_category SET name=?,sort=?,status=?,updater=? WHERE id=? AND tenant_id=? AND deleted=0",
                    row.nameZh(), row.sort(), row.enabled() ? 0 : 1, user, id, owner);
            db.update("""
                    UPDATE erp_packaging_category SET name_en=?,scene=?,intro_zh=?,intro_en=?
                    WHERE tenant_id=? AND category_id=?""", row.nameEn(), row.scene(), row.introZh(), row.introEn(), owner, id);
            if (row.enabled() != old.enabled()) {
                for (Item p : current.items()) {
                    if (p.categoryId() == id) {
                        db.update("UPDATE erp_packaging_variant SET spec_version=spec_version+1 WHERE tenant_id=? AND product_id=?",
                                owner, p.id());
                        publication.invalidate(p.id(), p.version(), false);
                        revoke(p.id(), user);
                    }
                }
            }
        }
        return row.slug();
    }

    private Category findCategory(Snapshot s, long id) {
        return s.categories().stream().filter(c -> c.id() == id).findFirst().orElseThrow(() -> bad("未找到本租户分类"));
    }

    private Item findItem(Snapshot s, long id) {
        return s.items().stream().filter(p -> p.id() == id).findFirst().orElseThrow(() -> bad("未找到本租户商品"));
    }

    private long pieceUnit(long user) {
        List<Long> rows = db.queryForList(
                "SELECT id FROM erp_product_unit WHERE name='件' AND tenant_id=? AND deleted=0 AND status=0", Long.class, owner);
        require(rows.size() <= 1, "存在重复的计量单位「件」");
        if (!rows.isEmpty()) return rows.get(0);
        require(count("SELECT COUNT(*) FROM erp_product_unit WHERE name='件' AND tenant_id=? AND deleted=0", owner) == 0,
                "请先启用计量单位「件」");
        return insert("INSERT INTO erp_product_unit(tenant_id,name,status,creator,updater) VALUES(?,'件',0,?,?)",
                owner, user, user);
    }

    private String saveItem(Snapshot current, JsonNode body, long user) {
        long id = number(body, "id", 0, Long.MAX_VALUE);
        Item old = id == 0 ? null : findItem(current, id);
        Item p = item(body, id, old == null ? 1 : old.version());
        media.ensure(p.image(),null);
        Category category = findCategory(current, p.categoryId());
        require(!p.enabled() || category.enabled(), "请先启用所属分类");
        require(current.categories().stream().noneMatch(c -> c.slug().equals(p.slug())), "商品网址与分类冲突");
        require(current.items().stream().noneMatch(v -> v.id() != p.id() && (v.slug().equals(p.slug())
                || v.key().equals(p.key()) || (!p.sku().isBlank() && p.sku().equalsIgnoreCase(v.sku())))),
                "商品标识、网址或公开货号已使用");
        String sku = p.sku().isEmpty() ? null : p.sku();
        if (old == null) {
            require(current.items().size() < 1000, "超出本机目录容量");
            String code = "PKG-" + p.key();
            require(count("SELECT COUNT(*) FROM erp_product WHERE tenant_id=? AND bar_code=? AND deleted=0",
                    owner, code) == 0, "ERP 内部货品编号已使用");
            // Native ERP supplies its NOT NULL numeric defaults. They are never a customer quote.
            id = insert("""
                    INSERT INTO erp_product(tenant_id,name,bar_code,category_id,unit_id,standard,status,creator,updater,remark)
                    VALUES(?,?,?,?,?,?,?,?,?,'包装站询价货品，价格未维护，请按询盘单独报价')""",
                    owner, p.nameZh(), code, p.categoryId(), pieceUnit(user), p.sizeZh(), p.enabled() ? 0 : 1, user, user);
            db.update("""
                    INSERT INTO erp_packaging_variant(tenant_id,product_id,item_key,slug,sku,name_en,size_en,
                    material_zh,material_en,capacity,pieces_per_carton,description_zh,description_en,image_key,
                    source_key,source_page,sort_order) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""",
                    owner, id, p.key(), p.slug(), sku, p.nameEn(), p.sizeEn(), p.materialZh(), p.materialEn(),
                    p.capacity(), p.pack(), p.descriptionZh(), p.descriptionEn(), p.image(), p.source(), p.page(), p.sort());
        } else {
            require(p.key().equals(old.key()) && p.slug().equals(old.slug()), "已使用的商品标识和网址不可更改");
            require(number(body, "version", 1, Integer.MAX_VALUE) == old.version(), "规格已更新，请刷新商品");
            require(!old.equals(p), "商品没有变化");
            db.update("""
                    UPDATE erp_product SET name=?,category_id=?,standard=?,status=?,updater=?
                    WHERE id=? AND tenant_id=? AND deleted=0""",
                    p.nameZh(), p.categoryId(), p.sizeZh(), p.enabled() ? 0 : 1, user, id, owner);
            db.update("""
                    UPDATE erp_packaging_variant SET sku=?,name_en=?,size_en=?,material_zh=?,material_en=?,
                    capacity=?,pieces_per_carton=?,description_zh=?,description_en=?,image_key=?,source_key=?,
                    source_page=?,sort_order=?,spec_version=spec_version+1 WHERE tenant_id=? AND product_id=?""",
                    sku, p.nameEn(), p.sizeEn(), p.materialZh(), p.materialEn(), p.capacity(), p.pack(), p.descriptionZh(),
                    p.descriptionEn(), p.image(), p.source(), p.page(), p.sort(), owner, id);
            publication.invalidate(id, old.version(), false);
            revoke(id, user);
        }
        return p.key();
    }

    private void revoke(long id, long user) {
        db.update("""
                UPDATE erp_packaging_accessory SET confirmed=0,evidence='',updated_by=?,updated_at=NOW()
                WHERE tenant_id=? AND (product_a=? OR product_b=?) AND confirmed=1""", user, owner, id, id);
    }

    private String savePair(Snapshot current, JsonNode body, String operation, long user) {
        Item left = findItem(current, number(body, "a", 1, Long.MAX_VALUE));
        Item right = findItem(current, number(body, "b", 1, Long.MAX_VALUE));
        Pair pair = pair(body, left, right, operation.equals("confirm"));
        if (operation.equals("remove")) {
            require(db.update("DELETE FROM erp_packaging_accessory WHERE tenant_id=? AND product_a=? AND product_b=?",
                    owner, pair.a(), pair.b()) == 1, "配件关系已不存在");
        } else {
            require(left.enabled() && right.enabled() && findCategory(current, left.categoryId()).enabled()
                    && findCategory(current, right.categoryId()).enabled(), "只能关联启用的商品");
            require(!current.pairs().contains(pair), "该配件关系未变化");
            db.update("""
                    INSERT INTO erp_packaging_accessory(tenant_id,product_a,product_b,version_a,version_b,confirmed,
                    evidence,updated_by,updated_at) VALUES(?,?,?,?,?,?,?,?,NOW())
                    ON DUPLICATE KEY UPDATE version_a=?,version_b=?,confirmed=?,evidence=?,updated_by=?,updated_at=NOW()""",
                    owner, pair.a(), pair.b(), pair.versionA(), pair.versionB(), pair.confirmed(), pair.evidence(), user,
                    pair.versionA(), pair.versionB(), pair.confirmed(), pair.evidence(), user);
        }
        return pair.a() + "/" + pair.b();
    }
}
