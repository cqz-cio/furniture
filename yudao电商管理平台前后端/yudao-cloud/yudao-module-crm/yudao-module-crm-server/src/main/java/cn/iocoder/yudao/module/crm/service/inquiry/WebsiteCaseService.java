package cn.iocoder.yudao.module.crm.service.inquiry;

import cn.iocoder.yudao.module.crm.api.inquiry.PackagingChannel;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.security.core.service.SecurityFrameworkService;
import cn.iocoder.yudao.module.crm.api.inquiry.CrmWebsiteCaseApi;
import cn.iocoder.yudao.module.crm.controller.admin.followup.vo.CrmFollowUpRecordSaveReqVO;
import cn.iocoder.yudao.module.crm.enums.common.CrmBizTypeEnum;
import cn.iocoder.yudao.module.crm.service.followup.CrmFollowUpRecordService;
import cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseFlow.*;
import cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseStore.*;
import cn.iocoder.yudao.module.crm.service.permission.CrmPermissionService;
import cn.iocoder.yudao.module.crm.service.permission.bo.CrmPermissionTransferReqBO;
import cn.iocoder.yudao.module.crm.util.CrmPermissionUtils;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;
import static cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseFlow.require;
import static cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseStore.missing;

@Service
public class WebsiteCaseService implements CrmWebsiteCaseApi {
    @org.springframework.beans.factory.annotation.Value("${yudao.packaging-operations.channel:lab}")
    private String packagingMode = "lab";
    @org.springframework.beans.factory.annotation.Value("${yudao.packaging-catalog.publication-enabled:false}")
    private boolean publication;
    @Resource private WebsiteCaseStore store;
    @Resource private WebsiteCustomers customers;
    @Resource private WebsiteSalesRecords salesRecords;
    @Resource private SecurityFrameworkService security;
    @Resource private CrmPermissionService permissions;
    @Resource private CrmFollowUpRecordService followUps;

    public record View(int version, int acknowledged, State workflow, boolean canAssign, boolean canHandle,
                       List<SalesUser> users, Map<String,Object> snapshot, List<Event> events, WebsiteCustomers.Profile profile) {}
    public record FileAccess(long tenantId, String externalId, String locale, String fileId, String fileName,
                             long userId, long clueId, String site) {}

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result exchange(String siteKey, Cursor cursor) {
        if ("packaging".equals(siteKey)
                && !PackagingChannel.of(packagingMode,WebsiteCaseStore.tenant(),publication).matches(cursor.reference())) {
            throw missing();
        }
        Clue clue = store.lock(cursor.clueId());
        if (!clue.site().equals(siteKey) || !clue.reference().equals(cursor.reference())
                || !clue.locale().equals(cursor.locale())) throw missing();
        Case data = store.find(clue, cursor.snapshot());
        require(cursor.after() <= data.version(), "网站处理版本超出范围");
        store.acknowledge(data, cursor.after());
        Message incoming = cursor.message();
        if (incoming != null) {
            String key = "buyer." + incoming.id();
            String hash = store.fingerprint(incoming);
            if (!store.duplicate(data, key, hash)) {
                data.state().setAwaitingReply(true).setBuyerMessageAt(incoming.createdAt());
                if (data.state().getOutcome() == null && "closed".equals(data.state().getStatus())) {
                    data.state().setStatus("submitted").setActiveQuote(null).setPricedLines(0).setSpec(0);
                }
                data = store.append(data,key,hash,null,"buyer_followup",incoming.createdAt(),
                        Map.of("text",incoming.text()),null);
                store.customerMessage(clue);
            }
        }
        State state = data.state();
        List<Update> updates = store.published(data, cursor.after());
        return new Result(clue.id(), clue.reference(), clue.locale(), data.version(), state.getStatus(),
                state.getOwnerId(),state.getOwnerName(),state.getActiveQuote(),
                incoming == null ? null : incoming.id(), updates);
    }

    public boolean canAssign() {
        return security.hasPermission("crm:inquiry:assign") && CrmPermissionUtils.isCrmAdmin();
    }

    private boolean canHandle(Case data) {
        Long user = getLoginUserId();
        return user != null && user.equals(data.state().getOwnerId())
                && user == data.clue().owner() && security.hasPermission("crm:inquiry:handle");
    }

    private Case accessible(long id) {
        Clue clue = store.lock(id);
        if (!canAssign() && !(Long.valueOf(clue.owner()).equals(getLoginUserId())
                && security.hasPermission("crm:inquiry:handle"))) throw missing();
        return store.find(clue, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public View detail(long id) {
        Case data = accessible(id);
        boolean assign = canAssign();
        return new View(data.version(), data.ack(), data.state(), assign, canHandle(data),
                assign ? store.salesUsers() : List.of(), store.decode(data.snapshot()), store.timeline(data),
                customers.profile(data,assign,canHandle(data)));
    }

    @Transactional(rollbackFor = Exception.class)
    public int operate(long id, Command cmd) {
        Case data = accessible(id);
        Clue clue = data.clue();
        boolean assigning = "assign".equals(cmd.getAction());
        if (assigning ? !canAssign() : !canHandle(data)) throw new ServiceException(403,"仅主管可分派，业务操作由当前负责人处理");
        SalesUser actor = store.user(getLoginUserId());
        String key = "sales." + actor.id() + "." + cmd.getRequestId();
        String digest = store.fingerprint(cmd);
        if (store.duplicate(data,key,digest)) return data.version();
        require(cmd.getVersion() != null && cmd.getVersion()==data.version(), "询盘已有新信息，请刷新后再操作");
        long now = System.currentTimeMillis();
        Map<String,Object> snapshot = store.decode(data.snapshot());
        long received = ((Number) snapshot.get("receivedAt")).longValue();
        Change change = WebsiteCaseFlow.apply(data.state(),cmd,"samples".equals(clue.type()),received,now);
        if (assigning) {
            SalesUser target = store.salesUsers().stream().filter(u -> cmd.getOwnerId()==u.id()).findFirst()
                    .orElseThrow(() -> new ServiceException(400,"请选择当前租户中有询盘处理权限的业务员"));
            if (clue.owner()!=target.id()) {
                // Transfer the actual owner's permission, including when a manager reassigns someone else's case.
                permissions.transferPermission(new CrmPermissionTransferReqBO(clue.owner(),
                        CrmBizTypeEnum.CRM_CLUE.getType(),id,target.id(),null));
                store.updateOwner(clue,target.id());
            }
            data.state().setOwnerName(target.name());
            change.internal().put("ownerName",target.name());
        } else if ("note".equals(cmd.getAction())) {
            require(cmd.getNote().length() <= 500, "跟进内容最多 500 字");
            CrmFollowUpRecordSaveReqVO note = new CrmFollowUpRecordSaveReqVO()
                    .setBizType(CrmBizTypeEnum.CRM_CLUE.getType()).setBizId(id).setType(1)
                    .setContent(cmd.getNote().strip()).setNextTime(LocalDateTime.ofInstant(
                            Instant.ofEpochMilli(cmd.getNextAt()), ZoneId.systemDefault()))
                    .setFileUrls(List.of()).setPicUrls(List.of()).setBusinessIds(List.of()).setContactIds(List.of());
            change.internal().put("followUpId",followUps.createFollowUpRecord(note));
        } else if ("proof".equals(cmd.getAction()) && change.internal().containsKey("fileId")) {
            fileName(snapshot,cmd.getFileId());
        }
        salesRecords.record(data,cmd,change,snapshot,actor.id());
        store.reflect(data,cmd,actor.id());
        return store.append(data,key,digest,actor,cmd.getAction(),now,change.internal(),change.buyer()).version();
    }

    private static String fileName(Map<String,Object> snapshot,String fileId) {
        if (fileId != null && fileId.matches("[0-9a-f]{32}") && snapshot.get("files") instanceof List<?> files) {
            for (Object file : files) {
                if (file instanceof Map<?,?> entry && fileId.equals(entry.get("id")) && entry.get("name") instanceof String name) {
                    return name;
                }
            }
        }
        throw missing();
    }

    @Transactional(rollbackFor = Exception.class)
    public FileAccess authorizedFile(long id, String fileId) {
        Case data = accessible(id);
        if (!(canAssign() || canHandle(data))) throw missing();
        String name = fileName(store.decode(data.snapshot()),fileId);
        return new FileAccess(WebsiteCaseStore.tenant(),data.clue().reference(),data.clue().locale(),
                fileId,name,getLoginUserId(),id,data.clue().site());
    }
}
