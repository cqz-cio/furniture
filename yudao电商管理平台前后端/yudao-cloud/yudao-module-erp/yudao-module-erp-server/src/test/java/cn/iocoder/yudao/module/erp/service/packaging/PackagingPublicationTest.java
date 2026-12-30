package cn.iocoder.yudao.module.erp.service.packaging;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static cn.iocoder.yudao.module.erp.service.packaging.PackagingCatalogRules.*;
import static cn.iocoder.yudao.module.erp.service.packaging.PackagingPublicationService.*;
import static cn.iocoder.yudao.module.erp.service.packaging.PackagingTenantBinding.requireDedicated;
import static org.junit.jupiter.api.Assertions.*;

class PackagingPublicationTest {
    private final List<String> keys = List.of("A".repeat(35),"B".repeat(35));

    @Test void rejectsSharedTenantCredentialAndPlatformVisit() {
        for (long id:List.of(0L,1L,121L,122L,162L,163L,164L)) {
            assertThrows(IllegalStateException.class, () -> requireDedicated(id,id,Set.of(id),keys));
        }
        assertThrows(IllegalStateException.class, () -> requireDedicated(165L,166L,Set.of(165L),keys));
        assertThrows(IllegalStateException.class, () -> requireDedicated(165L,165L,Set.of(164L),keys));
        assertThrows(IllegalStateException.class, () -> requireDedicated(165L,165L,Set.of(165L),List.of(keys.get(0),keys.get(0))));
        assertThrows(IllegalStateException.class, () -> requireDedicated(165L,165L,Set.of(165L),List.of("short")));
        assertDoesNotThrow(() -> requireDedicated(165L,165L,Set.of(164L,165L),keys));
    }

    @Test void requiresThreeNamedActors() {
        assertThrows(ServiceException.class, () -> requireReviewers(0,2,3));
        assertThrows(ServiceException.class, () -> requireReviewers(1,1,3));
        assertThrows(ServiceException.class, () -> requireReviewers(1,2,2));
        assertThrows(ServiceException.class, () -> requireReviewers(1,2,1));
        assertThrows(ServiceException.class, () -> requireReviewers(1,2,0));
        assertDoesNotThrow(() -> requireReviewers(1,2,3));
    }

    private Item item(long id, boolean enabled) {
        return new Item(id,"key"+id,"slug"+id,"sku"+id,1,2,
                "中文","title","纸","paper","尺寸","size","10 oz",100,"描述","intro","image","source",2,0,enabled);
    }
    private Snapshot snapshot(boolean active) {
        return new Snapshot("packaging",165,15,List.of(new Category(1,"cups","杯","cups","photo","介绍","intro",0,active)),
                List.of(item(1,true),item(2,true),item(3,false)),List.of(new Pair(1,2,2,2,true,"PRIVATE_EVIDENCE")));
    }

    @Test void filtersDisabledStaleOrUnauditedItemsAndTheirPairs() {
        var first=new Release(1,2,"sku1","image",2,11,23,"now");
        var old=new Release(2,1,"sku2","image",2,12,24,"now");
        var disabled=new Release(3,2,"sku3","image",2,13,25,"now");
        var filtered=project(snapshot(true),List.of(first,old,disabled));
        assertEquals(List.of(item(1,true)),filtered.get("items"));
        assertEquals(List.of(),filtered.get("pairs"));
        assertEquals(List.of(),project(snapshot(false),List.of(first)).get("items"));
        assertEquals(List.of(),project(snapshot(true),List.of()).get("items"));
        assertEquals(List.of(),project(snapshot(true),List.of(new Release(1,2,"sku1","changed",2,11,23,"now"))).get("items"));
        assertEquals(List.of(),project(snapshot(true),List.of(new Release(1,2,"other","image",2,11,23,"now"))).get("items"));
    }

    @Test void redactsActorAndEvidenceFromConfirmedPair() {
        var data=project(snapshot(true),List.of(new Release(1,2,"sku1","image",2,11,23,"now"),
                new Release(2,2,"sku2","image",2,12,24,"now")));
        assertEquals(List.of(new Pair(1,2,2,2,true,null)),data.get("pairs"));
        String json=JsonUtils.toJsonString(data);
        assertFalse(json.contains("PRIVATE_EVIDENCE") || json.contains("actor") || json.contains("evidenceRevision"));
    }
}
