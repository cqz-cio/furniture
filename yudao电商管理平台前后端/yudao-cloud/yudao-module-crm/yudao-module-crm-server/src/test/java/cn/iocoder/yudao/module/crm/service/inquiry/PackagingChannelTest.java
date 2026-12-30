package cn.iocoder.yudao.module.crm.service.inquiry;

import cn.iocoder.yudao.module.crm.api.inquiry.PackagingChannel;
import org.junit.jupiter.api.Test;

import static cn.iocoder.yudao.module.crm.api.inquiry.PackagingChannel.*;
import static org.junit.jupiter.api.Assertions.*;

class PackagingChannelTest {
    @Test void dedicatedScope() {
        assertEquals(EXERCISE,of("exercise",EXERCISE_TENANT,true));
        assertTrue(EXERCISE.test());
        assertTrue(EXERCISE.matches("RFQ-012345ABCDEF"));
        assertFalse(EXERCISE.matches("DEMO-012345ABCDEF"));
        assertTrue(LAB.matches("DEMO-012345ABCDEF"));
        assertFalse(LAB.matches("RFQ-012345ABCDEF"));
        assertFalse(LIVE.test());
        assertTrue(LIVE.matches("RFQ-012345ABCDEF"));
        assertFalse(LIVE.matches("RFQ-012345ABCDEF/"));
        assertFalse(LIVE.matches(null));
    }
    @Test void noFallback() {
        for (long id : new long[]{-1,0,1,121,122,162,163,164,165,EXERCISE_TENANT}) {
            assertThrows(IllegalArgumentException.class, () -> of("live",id,true));
        }
        assertThrows(IllegalArgumentException.class, () -> of("lab",EXERCISE_TENANT,true));
        assertThrows(IllegalArgumentException.class, () -> of("exercise",1000,true));
        assertThrows(IllegalArgumentException.class, () -> of("exercise",EXERCISE_TENANT,false));
        assertThrows(IllegalArgumentException.class, () -> of("live",1000,false));
        assertThrows(IllegalArgumentException.class, () -> of("invalid",1000,true));
        assertThrows(IllegalArgumentException.class, () -> LIVE.port("bad",true));
    }
    @Test void fixedCallbacks() {
        assertEquals(8877,of("lab",164,false).port("zh-CN",false));
        assertEquals(8976,of("lab",165,true).port("en",true));
        assertEquals(9076,of("exercise",EXERCISE_TENANT,true).port("en",true));
        assertEquals(9077,of("live",800001,true).port("zh-CN",true));
    }
}
