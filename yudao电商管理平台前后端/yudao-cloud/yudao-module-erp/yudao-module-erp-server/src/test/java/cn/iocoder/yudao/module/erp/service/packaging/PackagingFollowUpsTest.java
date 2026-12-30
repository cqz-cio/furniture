package cn.iocoder.yudao.module.erp.service.packaging;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import static cn.iocoder.yudao.module.erp.service.packaging.PackagingFollowUps.*;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PackagingFollowUpsTest {
    private final LocalDate today=LocalDate.of(2026,12,30);
    private Entry last(String action) {
        return new Entry(10,"item",17,3,action,"check",7,"Editor","2026-12-31",7,"time",true);
    }
    private Change update(String action) {
        return new Change("item",17,3,10,action,null,"checked");
    }
    private Change claim(long expected,String due) {
        return new Change("item",17,3,expected,"claim",due,"renew");
    }

    @Test void dueAndRevisionAreRequired() {
        validate(claim(0,"2026-12-30"),null,7,today,false);
        for (String date : new String[]{null,"2026-02-29","2026-12-29","not-a-day"})
            assertThrows(ServiceException.class,()->validate(claim(0,date),null,7,today,false));
        assertThrows(ServiceException.class,()->validate(claim(0,"2026-12-31"),last("verify"),7,today,false));
        assertThrows(ServiceException.class,()->validate(claim(10,"2026-12-31"),last("claim"),8,today,false));
        validate(claim(10,"2026-12-31"),last("verify"),8,today,false);
    }

    @Test void onlyOwnerMaySubmitAndAnotherReviewerMustVerify() {
        validate(update("submit"),last("claim"),7,today,false);
        validate(update("submit"),last("return"),7,today,false);
        validate(update("verify"),last("submit"),8,today,true);
        assertThrows(ServiceException.class,()->validate(update("submit"),last("claim"),8,today,false));
        assertThrows(ServiceException.class,()->validate(update("verify"),last("submit"),7,today,true));
        assertThrows(ServiceException.class,()->validate(update("verify"),last("claim"),8,today,true));
        assertThrows(ServiceException.class,()->validate(update("verify"),last("submit"),8,today,false));
        assertThrows(ServiceException.class,()->validate(update("submit"),last("submit"),7,today,false));
    }

    @Test void changedItemMustBeReturnedAndReviewedAgain() {
        Change verify=new Change("item",17,4,10,"verify",null,"ok");
        Change back=new Change("item",17,4,10,"return",null,"check new version");
        assertThrows(ServiceException.class,()->validate(verify,last("submit"),8,today,true));
        validate(back,last("submit"),8,today,true);
    }
}
