package cn.iocoder.yudao.module.crm.controller.admin.clue;

import cn.iocoder.yudao.module.crm.api.inquiry.PackagingChannel;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseFlow.Command;
import cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseService;
import cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseService.FileAccess;
import cn.iocoder.yudao.module.crm.service.inquiry.WebsiteCaseService.View;
import cn.iocoder.yudao.module.crm.service.inquiry.WebsiteDeliveryBridge;
import cn.iocoder.yudao.module.crm.service.inquiry.WebsiteWorklist;
import java.util.List;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/crm/website-case")
public class WebsiteCaseController {
    @org.springframework.beans.factory.annotation.Value("${yudao.packaging-operations.channel:lab}")
    private String packagingMode = "lab";
    @Resource private WebsiteCaseService service;
    @Value("${yudao.website-inquiry.local-proof-secret:}")
    private String proofSecret;
    @Value("${yudao.website-inquiry.sites.packaging.tenant-id:0}") private long packagingTenant;
    @Value("${yudao.packaging-catalog.publication-enabled:false}") private boolean publication;

    @Resource private WebsiteDeliveryBridge deliveries;
    @Resource private WebsiteWorklist worklist;

    @GetMapping("/tasks")
    @PreAuthorize("@ss.hasPermission('crm:clue:query') && @ss.hasAnyPermissions('crm:inquiry:handle','crm:inquiry:assign')")
    public CommonResult<List<WebsiteWorklist.Task>> tasks(@RequestParam(value="testData",required=false) Boolean test) {
        return CommonResult.success(worklist.list(test));
    }

    @GetMapping("/deliveries")
    @PreAuthorize("@ss.hasPermission('crm:clue:query') && @ss.hasPermission('crm:inquiry:assign')")
    public CommonResult<List<WebsiteDeliveryBridge.Status>> health() {
        return CommonResult.success(deliveries.health());
    }

    @PostMapping("/deliveries/retry")
    @PreAuthorize("@ss.hasPermission('crm:clue:query') && @ss.hasPermission('crm:inquiry:assign')")
    public CommonResult<Boolean> retry(@Valid @RequestBody WebsiteDeliveryBridge.Retry input) {
        return CommonResult.success(deliveries.retry(input));
    }

    @GetMapping("/get")
    @PreAuthorize("@ss.hasPermission('crm:clue:query')")
    public CommonResult<View> get(@RequestParam("id") long id) {
        return CommonResult.success(service.detail(id));
    }

    @cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog(requestEnable = false)
    @PostMapping("/action")
    @PreAuthorize("@ss.hasPermission('crm:clue:query') && @ss.hasAnyPermissions('crm:inquiry:handle','crm:inquiry:assign')")
    public CommonResult<Integer> operate(@RequestParam("id") long id, @Valid @RequestBody Command command) {
        return CommonResult.success(service.operate(id,command));
    }

    /** Proxy only sanitized local proofs. No user-provided URL, credentials or redirects. */
    @GetMapping("/file")
    @PreAuthorize("@ss.hasPermission('crm:clue:query')")
    public ResponseEntity<byte[]> file(@RequestParam("id") long id, @RequestParam("fileId") String fileId) {
        FileAccess access = service.authorizedFile(id,fileId);
        if (proofSecret.length()<24 || !"packaging".equals(access.site())
                || packagingTenant <= 0 || access.tenantId() != packagingTenant
                || !PackagingChannel.of(packagingMode,packagingTenant,publication).matches(access.externalId())) {
            throw new ServiceException(404,"附件不可用");
        }
        int port = PackagingChannel.of(packagingMode,packagingTenant,publication).port(access.locale(),publication);
        HttpURLConnection conn = null;
        try {
            URI uri = URI.create("http://127.0.0.1:"+port+"/internal/erp/proofs/"+access.externalId()+"/"+access.fileId());
            conn = (HttpURLConnection) uri.toURL().openConnection(Proxy.NO_PROXY);
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(2500);
            conn.setReadTimeout(6000);
            conn.setRequestProperty("X-Proof-Secret",proofSecret);
            conn.setRequestProperty("X-ERP-Actor",Long.toString(access.userId()));
            conn.setRequestProperty("X-ERP-Tenant",Long.toString(access.tenantId()));
            conn.setRequestProperty("X-ERP-Clue",Long.toString(access.clueId()));
            if (conn.getResponseCode()!=200) throw new ServiceException(404,"没有可用的审核副本");
            try (var stream = conn.getInputStream()) {
                byte[] bytes = stream.readNBytes(20_000_001);
                if (bytes.length>20_000_000 || bytes.length==0) throw new ServiceException(422,"请核对审核副本大小");
                return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .header("X-Content-Type-Options","nosniff")
                        .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                                .filename(access.fileName(), StandardCharsets.UTF_8).build().toString())
                        .body(bytes);
            }
        } catch (IOException e) {
            throw new ServiceException(503,"无法连接网站附件服务，请稍后重试");
        } finally {
            if (conn!=null) conn.disconnect();
        }
    }
}
