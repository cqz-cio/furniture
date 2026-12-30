package cn.iocoder.yudao.module.erp.controller.admin.packaging;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.erp.service.packaging.PackagingCatalogService;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@RestController
@RequiredArgsConstructor
@RequestMapping("/erp/packaging-catalog")
@ConditionalOnProperty(name = "yudao.packaging-catalog.enabled", havingValue = "true")
public class PackagingCatalogController {
    private final PackagingCatalogService service;

    @GetMapping("/state")
    @PreAuthorize("@ss.hasPermission('erp:packaging:query')")
    public CommonResult<Map<String, Object>> state() {
        return success(service.state());
    }

    @PutMapping("/change")
    @ApiAccessLog(requestEnable = false)
    @PreAuthorize("@ss.hasPermission('erp:packaging:update')")
    public CommonResult<Long> change(@RequestBody JsonNode input) {
        return success(service.change(input, false));
    }

    @PutMapping("/confirm")
    @ApiAccessLog(requestEnable = false)
    @PreAuthorize("@ss.hasPermission('erp:packaging:verify')")
    public CommonResult<Long> confirm(@RequestBody JsonNode input) {
        return success(service.change(input, true));
    }
}
