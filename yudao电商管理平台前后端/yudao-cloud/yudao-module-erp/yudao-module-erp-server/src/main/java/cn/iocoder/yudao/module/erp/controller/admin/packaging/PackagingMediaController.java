package cn.iocoder.yudao.module.erp.controller.admin.packaging;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.erp.service.packaging.PackagingMediaService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@RestController
@RequiredArgsConstructor
@RequestMapping("/erp/packaging-media")
@ConditionalOnProperty(name="yudao.packaging-catalog.enabled",havingValue="true")
public class PackagingMediaController {
    private static final String VIEW="@ss.hasPermission('erp:packaging:operations') && @ss.hasPermission('erp:packaging:query')";
    private static final String EDIT=VIEW+" && @ss.hasPermission('erp:packaging:update')";
    private final PackagingMediaService media;

    @GetMapping("/page")
    @PreAuthorize(VIEW)
    @ApiAccessLog(enable=false)
    public CommonResult<PackagingMediaService.Page> page(@RequestParam(defaultValue="") String query,
            @RequestParam(defaultValue="false") boolean archived,@RequestParam(defaultValue="1") int page) {
        return success(media.page(query,archived,page));
    }

    @PostMapping("/upload")
    @PreAuthorize(EDIT)
    @ApiAccessLog(requestEnable=false)
    public CommonResult<PackagingMediaService.Upload> upload(@RequestParam String title,@RequestParam String rights,
            @RequestParam MultipartFile file) throws IOException {
        if (file.isEmpty() || file.getSize()>6*1024*1024L)
            return CommonResult.error(422,"请选择 6 MB 以内的 JPG 或 PNG 商品图");
        return success(media.upload(title,rights,file.getBytes()));
    }

    @PostMapping("/archive")
    @PreAuthorize(EDIT)
    public CommonResult<Boolean> archive(@RequestParam String key,@RequestParam boolean archived) {
        media.archive(key,archived);
        return success(true);
    }

    @GetMapping("/original")
    @ApiAccessLog(enable=false)
    @PreAuthorize(VIEW)
    public ResponseEntity<byte[]> original(@RequestParam String key) {
        var image=media.original(key);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType(image.mime()))
                .header("X-Content-Type-Options","nosniff").body(image.bytes());
    }
}
