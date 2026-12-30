package cn.iocoder.yudao.module.erp.service.packaging;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.Set;

/** A private edit contract and an allowlisted catalogue snapshot. No cost, stock or sales price fields. */
public final class PackagingCatalogRules {
    private PackagingCatalogRules() {}

    public static final Set<String> IMAGES = Set.of("bowl500", "lid148", "bag1", "cup12", "pet18",
            "deli8", "box650", "square750", "squarepp", "squarerpet");
    public static final Set<String> SCENES = Set.of("bowls", "cups", "boxes", "bags");
    public static final Set<String> SOURCES = Set.of("paper", "plastic", "green");

    public record Category(long id, String slug, String nameZh, String nameEn, String scene,
                           String introZh, String introEn, int sort, boolean enabled) {}
    public record Item(long id, String key, String slug, String sku, long categoryId, int version,
                       String nameZh, String nameEn, String materialZh, String materialEn,
                       String sizeZh, String sizeEn, String capacity, Integer pack, String descriptionZh,
                       String descriptionEn, String image, String source, int page, int sort, boolean enabled) {}
    public record Pair(long a, long b, int versionA, int versionB, boolean confirmed, String evidence) {
        public Pair forReader() {
            return new Pair(a, b, versionA, versionB, confirmed, null);
        }
    }
    public record Snapshot(String site, long tenant, long revision, List<Category> categories,
                           List<Item> items, List<Pair> pairs) {}
    public record Reader(String locale, long revision, long lastSeen) {}
    public record History(long revision, String operation, String objectKey, long actor, long createdAt) {}

    static ServiceException bad(String message) {
        return new ServiceException(400, message);
    }

    static void require(boolean ok, String message) {
        if (!ok) throw bad(message);
    }

    static long number(JsonNode body, String field, long min, long max) {
        JsonNode v = body.path(field);
        require(v.isIntegralNumber() && v.canConvertToLong() && v.longValue() >= min && v.longValue() <= max,
                field + " 必须为 " + min + " 至 " + max + " 的整数");
        return v.longValue();
    }

    static String string(JsonNode body, String field, int max, boolean required) {
        JsonNode fieldValue = body.path(field);
        if (!required && (fieldValue.isMissingNode() || fieldValue.isNull())) return "";
        require(fieldValue.isTextual(), field + " 需要文本");
        String s = fieldValue.textValue().strip();
        require((!required || !s.isBlank()) && s.length() <= max &&
                s.codePoints().noneMatch(c -> Character.isISOControl(c) && c != '\n'),
                field + " 内容为空、过长或含控制字符");
        return s;
    }

    static boolean enabled(JsonNode body) {
        require(body.path("enabled").isBoolean(), "请选择是否启用");
        return body.get("enabled").booleanValue();
    }

    static String slug(JsonNode body, int max) {
        String slug = string(body, "slug", max, true);
        require(slug.matches("[a-z0-9]+(-[a-z0-9]+)*") && !Set.of("other", "all").contains(slug),
                "网址标识仅可使用小写字母、数字和单连字符，不能为 other 或 all");
        return slug;
    }

    static Category category(JsonNode body, long id) {
        String scene = string(body, "scene", 32, true);
        require(SCENES.contains(scene), "请选择本机目录的分类图片");
        return new Category(id, slug(body, 60), string(body, "nameZh", 128, true),
                string(body, "nameEn", 128, true), scene, string(body, "introZh", 512, false),
                string(body, "introEn", 512, false), (int) number(body, "sort", 0, 99999), enabled(body));
    }

    static Item item(JsonNode body, long id, int version) {
        String key = string(body, "key", 60, true);
        String sku = string(body, "sku", 64, false);
        String image = string(body, "image", 48, true);
        String source = string(body, "source", 32, true);
        require(key.matches("[a-z][a-z0-9_-]{0,59}"), "请填写稳定的站点商品标识");
        require(sku.isEmpty() || sku.matches("[A-Za-z0-9][A-Za-z0-9._/-]*"), "请确认公开货号格式");
        require((IMAGES.contains(image) || PackagingImage.managed(image)) && SOURCES.contains(source), "请选择目录图片和来源");
        require(body.has("pack"), "请填写箱规，未知时使用空值");
        Integer pack = body.get("pack").isNull() ? null : (int) number(body, "pack", 1, 100000000);
        return new Item(id, key, slug(body, 128), sku, number(body, "categoryId", 1, Long.MAX_VALUE),
                version, string(body, "nameZh", 255, true), string(body, "nameEn", 255, true),
                string(body, "materialZh", 96, true), string(body, "materialEn", 96, true),
                string(body, "sizeZh", 255, false), string(body, "sizeEn", 255, false),
                string(body, "capacity", 64, false), pack, string(body, "descriptionZh", 1200, true),
                string(body, "descriptionEn", 1200, true), image, source,
                (int) number(body, "page", 1, 100000), (int) number(body, "sort", 0, 99999), enabled(body));
    }

    static Pair pair(JsonNode body, Item left, Item right, boolean confirm) {
        require(left.id() != right.id(), "配件不能指向自身");
        require(number(body, "versionA", 1, Integer.MAX_VALUE) == left.version()
                && number(body, "versionB", 1, Integer.MAX_VALUE) == right.version(), "商品规格已更新，请重新核实");
        String proof = confirm ? string(body, "evidence", 512, true) : "";
        Item a = left.id() < right.id() ? left : right;
        Item b = left.id() < right.id() ? right : left;
        return new Pair(a.id(), b.id(), a.version(), b.version(), confirm, proof);
    }
}
