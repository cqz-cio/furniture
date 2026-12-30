package cn.iocoder.yudao.module.crm.controller.admin.clue;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.crm.service.inquiry.PackagingOverview;
import cn.iocoder.yudao.module.crm.service.inquiry.WebsiteDeliveryBridge;
import cn.iocoder.yudao.module.crm.service.inquiry.PackagingIssues;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/crm/packaging-operations")
@ConditionalOnProperty(name = "yudao.packaging-operations.enabled", havingValue = "true")
public class PackagingOverviewController {
    private final PackagingOverview overview;
    private final WebsiteDeliveryBridge bridge;
    private final PackagingIssues issues;

    @GetMapping("/inbox")
    @PreAuthorize("@ss.hasPermission('erp:packaging:operations') && @ss.hasPermission('crm:clue:query') && @ss.hasPermission('crm:inquiry:assign')")
    public CommonResult<WebsiteDeliveryBridge.Inbox> inbox(@RequestParam("locale") String locale) {
        return CommonResult.success(bridge.inbox(locale,null));
    }

    @PostMapping("/inbox")
    @PreAuthorize("@ss.hasPermission('erp:packaging:operations') && @ss.hasPermission('crm:clue:query') && @ss.hasPermission('crm:inquiry:assign')")
    public CommonResult<WebsiteDeliveryBridge.Inbox> handle(@Valid @RequestBody WebsiteDeliveryBridge.Decide input) {
        return CommonResult.success(bridge.inbox(input.locale(),input));
    }

    @GetMapping("/issues")
    @PreAuthorize("@ss.hasPermission('erp:packaging:operations') && @ss.hasPermission('erp:packaging:query')")
    public CommonResult<PackagingIssues.Board> tasks() {
        return CommonResult.success(issues.board(List.of()));
    }

    @GetMapping("/issues/history")
    @PreAuthorize("@ss.hasPermission('erp:packaging:operations') && @ss.hasPermission('erp:packaging:query')")
    public CommonResult<List<PackagingIssues.Step>> tasks(@RequestParam("id") long id) {
        return CommonResult.success(issues.history(id));
    }

    @PostMapping("/issues/inspect")
    @PreAuthorize("@ss.hasPermission('erp:packaging:operations') && @ss.hasPermission('erp:packaging:query')")
    public CommonResult<PackagingIssues.Board> inspect() {
        return CommonResult.success(issues.refresh());
    }

    @PostMapping("/issues/update")
    @PreAuthorize("@ss.hasPermission('erp:packaging:operations') && @ss.hasPermission('erp:packaging:query')")
    public CommonResult<PackagingIssues.Board> update(@Valid @RequestBody PackagingIssues.Update command) {
        return CommonResult.success(issues.change(command));
    }

    @GetMapping("/links")
    @PreAuthorize("@ss.hasPermission('erp:packaging:operations') && @ss.hasPermission('erp:packaging:query')")
    public CommonResult<WebsiteDeliveryBridge.LinkReport> links(@RequestParam("locale") String locale) {
        return CommonResult.success(bridge.links(locale));
    }

    @GetMapping("/report")
    @PreAuthorize("@ss.hasPermission('erp:packaging:operations') && @ss.hasPermission('crm:clue:query') && @ss.hasPermission('crm:inquiry:assign')")
    public CommonResult<PackagingOverview.Report> report(@RequestParam("days") int days) {
        return CommonResult.success(overview.report(days));
    }
}
