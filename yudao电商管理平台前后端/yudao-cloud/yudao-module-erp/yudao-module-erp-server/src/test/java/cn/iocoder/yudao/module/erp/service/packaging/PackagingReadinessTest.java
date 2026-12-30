package cn.iocoder.yudao.module.erp.service.packaging;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static cn.iocoder.yudao.module.erp.service.packaging.PackagingReadiness.*;

class PackagingReadinessTest {
    @Test void optionalFactsNeverInventQuantityOrPreventPublishing() {
        var r=check(new Facts(1,2,true,"X1",true,false,false,true,"A","A","B","approved",true,true));
        assertTrue(r.blockers().isEmpty());
        assertEquals(3,r.warnings().size());
    }
    @Test void issuesAreCollectiveAndActionable() {
        var r=check(new Facts(1,2,false,"",false,true,true,false,"","","","pending",false,false));
        assertEquals(7,r.blockers().size());
        assertTrue(r.warnings().isEmpty());
    }
    @Test void mismatchedMediaRightsAndSamePersonBlocked() {
        var r=check(new Facts(1,2,true,"X1",true,true,true,true,"photo","other","B","approved",false,false));
        assertEquals(2,r.blockers().size());
    }
    @Test void returnedReviewCannotPublish() {
        var r=check(new Facts(1,2,true,"X1",true,true,true,true,"","A","B","returned",true,false));
        assertEquals(1,r.blockers().size());
    }
}
