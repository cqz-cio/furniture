package cn.iocoder.yudao.module.erp.controller.app.packaging;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.erp.service.packaging.PackagingDocumentService;
import jakarta.annotation.security.PermitAll;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/erp/packaging-files")
@ConditionalOnProperty(name="yudao.packaging-operations.enabled",havingValue="true")
public class AppPackagingFilesController {
    private final PackagingDocumentService files;

    @PostMapping("/list")
    @PermitAll
    @ApiAccessLog(enable=false)
    public CommonResult<List<PackagingDocumentService.PublicFile>> list(
            @RequestHeader("X-Packaging-Catalog-Key") String key,@RequestParam("locale") String locale,
            @RequestParam(value="item",defaultValue="") String item,@RequestParam("version") int version) {
        return CommonResult.success(files.published(key,locale,item,version));
    }

    @PostMapping("/download")
    @PermitAll
    @ApiAccessLog(enable=false)
    public ResponseEntity<byte[]> download(@RequestHeader("X-Packaging-Catalog-Key") String key,
            @RequestParam("locale") String locale,@RequestParam("id") long id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_PDF)
                .header("X-Content-Type-Options","nosniff").header("Content-Disposition","attachment; filename=packaging-"+id+".pdf")
                .body(files.download(key,locale,id));
    }
}
