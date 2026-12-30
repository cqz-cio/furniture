package cn.iocoder.yudao.module.erp.controller.admin.packaging;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.erp.service.packaging.PackagingDocumentService;
import cn.iocoder.yudao.module.erp.service.packaging.PackagingFollowUps;
import cn.iocoder.yudao.module.erp.service.packaging.PackagingReviewService;
import cn.iocoder.yudao.module.erp.service.packaging.PackagingReadiness;
import cn.iocoder.yudao.module.erp.service.packaging.PackagingPublicationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@RestController
@RequiredArgsConstructor
@RequestMapping("/erp/packaging-operations")
@ConditionalOnProperty(name="yudao.packaging-operations.enabled",havingValue="true")
public class PackagingOperationsController {
    private final PackagingReviewService reviews;
    private final PackagingFollowUps followUps;
    private final PackagingReadiness readiness;
    private final PackagingDocumentService documents;
    private final PackagingPublicationService publication;
    private static final String VIEW="@ss.hasPermission('erp:packaging:operations') && @ss.hasPermission('erp:packaging:query')";
    private static final String EDIT=VIEW+" && @ss.hasPermission('erp:packaging:update')";
    private static final String REVIEW=VIEW+" && @ss.hasPermission('erp:packaging:verify')";

    @GetMapping("/state")
    @PreAuthorize(VIEW)
    public CommonResult<Map<String,Object>> state() {
        return success(Map.of("followUps",followUps.open(),"files",documents.all(),"evidence",reviews.evidence(),
                "publicationEnabled",publication.enabled(),"releases",publication.releases(),
                "checks",publication.enabled()?readiness.inspect(null):List.of()));
    }

    @PostMapping("/publication")
    @ApiAccessLog(requestEnable=false)
    @PreAuthorize(VIEW+" && @ss.hasPermission('erp:packaging:publish')")
    public CommonResult<Long> publication(@Valid @RequestBody PackagingPublicationService.Action input) {
        return success(publication.transition(input));
    }

    @GetMapping("/history")
    @PreAuthorize(VIEW)
    public CommonResult<List<Map<String,Object>>> history(@RequestParam("type") String type,@RequestParam("id") long id) {
        return success(reviews.history(type,id));
    }

    @GetMapping("/follow-up")
    @ApiAccessLog(enable=false)
    @PreAuthorize(VIEW)
    public CommonResult<List<PackagingFollowUps.Entry>> followUp(@RequestParam("type") String type,
                                                                @RequestParam("id") long id) {
        return success(followUps.history(type,id));
    }

    @PostMapping("/follow-up")
    @ApiAccessLog(enable=false)
    @PreAuthorize(EDIT)
    public CommonResult<Boolean> followUp(@Valid @RequestBody PackagingFollowUps.Change input) {
        followUps.change(input,false);
        return success(true);
    }

    @PostMapping("/follow-up/review")
    @ApiAccessLog(enable=false)
    @PreAuthorize(REVIEW)
    public CommonResult<Boolean> reviewFollowUp(@Valid @RequestBody PackagingFollowUps.Change input) {
        followUps.change(input,true);
        return success(true);
    }

    @PostMapping("/submit")
    @ApiAccessLog(requestEnable=false)
    @PreAuthorize(EDIT)
    public CommonResult<Long> submit(@RequestParam(value="previous",required=false) Long previous,
            @RequestParam("kind") String kind, @RequestParam(value="item",defaultValue="") String item,
            @RequestParam(value="specVersion",defaultValue="0") int specVersion,@RequestParam(value="titleZh",defaultValue="") String zh,
            @RequestParam(value="titleEn",defaultValue="") String en,@RequestParam("locale") String locale,
            @RequestParam("due") @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate due,
            @RequestParam("file") MultipartFile file) throws IOException {
        if (file.isEmpty() || file.getSize()>8*1024*1024L) return CommonResult.error(422,"请选择 8 MB 以内的 PDF 文件");
        return success(documents.submit(new PackagingDocumentService.Metadata(
                previous,kind,item,specVersion,zh,en,locale,due),file.getBytes()));
    }

    @GetMapping("/copy")
    @ApiAccessLog(enable=false)
    @PreAuthorize(VIEW)
    public ResponseEntity<byte[]> copy(@RequestParam("id") long id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_PDF)
            .header("X-Content-Type-Options","nosniff").header("Content-Disposition","attachment; filename=review-"+id+".pdf")
            .body(documents.internal(id));
    }

    @PostMapping("/transition")
    @ApiAccessLog(requestEnable=false)
    @PreAuthorize(VIEW + " && ((@packagingPublicationService.enabled() && (#p0.action() == 'publish' || #p0.action() == 'offline'))"
            + " ? @ss.hasPermission('erp:packaging:publish') : @ss.hasPermission('erp:packaging:verify'))")
    public CommonResult<Boolean> transition(@Valid @RequestBody PackagingDocumentService.Action input) {
        documents.transition(input);
        return success(true);
    }

    @PostMapping("/evidence")
    @ApiAccessLog(requestEnable=false)
    @PreAuthorize(EDIT)
    public CommonResult<Boolean> evidence(@Valid @RequestBody PackagingReviewService.Change input) {
        if (!"submit".equals(input.action())) return CommonResult.error(403,"请使用凭证审核入口");
        reviews.change(input);
        return success(true);
    }

    @PostMapping("/verify")
    @ApiAccessLog(requestEnable=false)
    @PreAuthorize(REVIEW)
    public CommonResult<Boolean> verify(@Valid @RequestBody PackagingReviewService.Change input) {
        if ("submit".equals(input.action())) return CommonResult.error(403,"请使用凭证提交入口");
        reviews.change(input);
        return success(true);
    }
}
