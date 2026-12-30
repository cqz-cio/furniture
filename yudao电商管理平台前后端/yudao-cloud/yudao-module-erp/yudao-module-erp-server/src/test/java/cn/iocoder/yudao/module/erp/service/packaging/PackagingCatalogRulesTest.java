package cn.iocoder.yudao.module.erp.service.packaging;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static cn.iocoder.yudao.module.erp.service.packaging.PackagingCatalogRules.*;
import static org.junit.jupiter.api.Assertions.*;

class PackagingCatalogRulesTest {
    private final ObjectMapper json = new ObjectMapper();

    private ObjectNode product() {
        return json.createObjectNode().put("key", "bag1").put("sku","").put("slug","paper-bag")
                .put("nameZh","手提袋").put("nameEn","Bag").put("image","bag1")
                .put("source","paper").put("page",5).put("categoryId",8).put("sort",10)
                .put("descriptionZh","包装").put("descriptionEn","Packaging").put("materialZh","纸")
                .put("materialEn","Paper").put("pack",300).put("enabled", true);
    }

    @Test
    void unknownPackDoesNotCreateAnInventedConversionOrCode() {
        Item p = item(product().putNull("pack"), 10, 2);
        assertNull(p.pack());
        assertEquals("", p.sku());
        assertEquals(2, p.version());
    }

    @Test
    void acceptsOnlyPositiveWholeCaseSizes() {
        assertThrows(ServiceException.class, () -> item(product().put("pack", 0), 10, 2));
        assertThrows(ServiceException.class, () -> item(product().put("pack", -1), 10, 2));
        assertThrows(ServiceException.class, () -> item(product().put("pack", 2.6), 10, 2));
        assertThrows(ServiceException.class, () -> item(product().put("pack", "12"), 10, 2));
        assertThrows(ServiceException.class, () -> item(product().put("pack", true), 10, 2));
        assertThrows(ServiceException.class, () -> item(product().put("pack", Integer.MAX_VALUE), 10, 2));
    }

    @Test
    void rejectsCollidingSlugsAndUnapprovedAssetPaths() {
        for (String slug : new String[]{"../../page","bad/url","all","other","bad--slug","Item"}) {
            assertThrows(ServiceException.class, () -> item(product().put("slug",slug), 10, 2));
        }
        assertThrows(ServiceException.class, () -> item(product().put("image","../hero"), 10, 2));
        assertThrows(ServiceException.class, () -> item(product().put("source","unknown"), 10, 2));
    }

    @Test
    void recommendationIsSymmetricAndCannotSetConfirmationViaFields() {
        Item a = item(product(), 8, 3), b = item(product(), 6, 7);
        ObjectNode body = json.createObjectNode().put("confirmed",true).put("evidence","example")
                .put("versionA",3).put("versionB",7);
        assertEquals(new Pair(6,8,7,3,false,""), pair(body, a, b, false));
        assertEquals(pair(body, a, b, false), pair(body.put("versionA",7).put("versionB",3), b, a, false));
    }

    @Test
    void confirmationNeedsTwoCurrentVersionsAndPrivateEvidence() {
        Item a = item(product(), 8, 3), b = item(product(), 6, 7);
        ObjectNode body = json.createObjectNode().put("versionA",3).put("versionB",7);
        assertThrows(ServiceException.class, () -> pair(body, a, a, true));
        assertThrows(ServiceException.class, () -> pair(body.put("evidence","  "), a, b, true));
        body.put("evidence","fixture only");
        assertEquals(new Pair(6,8,7,3,true,null), pair(body, a, b, true).forReader());
        assertThrows(ServiceException.class, () -> pair(body.put("versionB",6), a, b, true));
    }

    @Test
    void categoryRequiresBothNamesAndKnownScene() {
        ObjectNode body = json.createObjectNode().put("slug","food-bags").put("scene","bags")
                .put("nameZh","包装袋").put("enabled", true).put("sort",0);
        assertThrows(ServiceException.class, () -> category(body, 2));
        assertEquals("Food bags",category(body.put("nameEn","Food bags"), 2).nameEn());
        assertThrows(ServiceException.class, () -> category(body.put("scene","other"), 2));
    }
}
