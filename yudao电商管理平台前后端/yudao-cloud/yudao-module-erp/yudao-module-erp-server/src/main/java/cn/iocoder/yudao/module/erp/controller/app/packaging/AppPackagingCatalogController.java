package cn.iocoder.yudao.module.erp.controller.app.packaging;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.erp.service.packaging.PackagingCatalogService;
import jakarta.annotation.security.PermitAll;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;

import java.util.Map;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@RestController
@RequiredArgsConstructor
@RequestMapping("/erp/packaging-catalog")
@ConditionalOnProperty(name = "yudao.packaging-catalog.enabled", havingValue = "true")
public class AppPackagingCatalogController {
    private final PackagingCatalogService service;

    @PermitAll
    @ApiAccessLog(enable=false)
    @PostMapping("/image")
    public ResponseEntity<byte[]> image(@RequestHeader("X-Packaging-Catalog-Key") String key,
            @RequestParam String locale, @RequestParam long revision, @RequestParam String image) {
        var photo=service.readImage(key,locale,revision,image);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType(photo.mime()))
                .header("X-Content-Type-Options","nosniff").body(photo.bytes());
    }

    @PermitAll
    @ApiAccessLog(enable = false)
    @PostMapping("/read")
    public CommonResult<Map<String, Object>> read(
            @RequestHeader("X-Packaging-Catalog-Key") String key,
            @RequestParam("locale") String locale, @RequestParam("after") long after) {
        return success(service.read(key, locale, after));
    }
}
