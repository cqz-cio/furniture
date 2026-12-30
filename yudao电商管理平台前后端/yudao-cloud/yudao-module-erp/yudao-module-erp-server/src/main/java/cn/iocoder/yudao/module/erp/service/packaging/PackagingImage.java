package cn.iocoder.yudao.module.erp.service.packaging;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;

import static cn.iocoder.yudao.module.erp.service.packaging.PackagingCatalogRules.require;

/** Only the re-encoded pixels and an opaque thumbnail leave the decoder. No filenames or EXIF. */
final class PackagingImage {
    static final int LIMIT = 6 * 1024 * 1024;
    static final int MAX_PIXELS = 16_000_000;
    record Decoded(String key, String digest, int width, int height, String mime, byte[] data, byte[] thumb) {}

    static String hash(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
    static boolean managed(String key) {
        return key != null && key.matches("pkg-[0-9a-f]{40}");
    }
    static void dimensions(int w, int h) {
        require(w > 0 && h > 0 && w <= 6000 && h <= 6000 && (long) w*h <= MAX_PIXELS,
                "商品图最长边不能超过 6000 像素，总像素不能超过 1600 万");
    }
    static Decoded decode(byte[] bytes) {
        require(bytes.length > 0 && bytes.length <= LIMIT, "请选择 6 MB 以内的 JPG 或 PNG 文件");
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            require(readers.hasNext(), "无法识别商品图，请上传 JPG 或 PNG");
            var reader = readers.next();
            try {
                require(Set.of("jpeg","png").contains(reader.getFormatName().toLowerCase(Locale.ROOT)),
                        "仅支持 JPG 和 PNG 商品图");
                reader.setInput(input, true, true);
                int w = reader.getWidth(0), h = reader.getHeight(0);
                dimensions(w,h);
                boolean[] damaged = {false};
                reader.addIIOReadWarningListener((r,msg) -> damaged[0] = true);
                BufferedImage source = reader.read(0);
                require(!damaged[0] && source.getWidth()==w && source.getHeight()==h, "商品图已损坏，请重新导出");
                boolean alpha = source.getColorModel().hasAlpha();
                byte[] picture = encode(source, Math.max(w,h), alpha);
                require(picture.length <= LIMIT, "处理后的图片超过 6 MB，请缩小后再上传");
                String digest = hash(picture);
                return new Decoded("pkg-"+digest.substring(0,40), digest, w, h,
                        alpha ? "image/png" : "image/jpeg", picture, encode(source, 160, false));
            } finally {
                reader.dispose();
            }
        } catch (ServiceException failure) {
            throw failure;
        } catch (IOException | RuntimeException invalid) {
            throw PackagingCatalogRules.bad("无法解码商品图，请更换完整的 JPG 或 PNG");
        }
    }
    private static byte[] encode(BufferedImage source, int edge, boolean alpha) throws IOException {
        double scale = Math.min(1, (double)edge / Math.max(source.getWidth(), source.getHeight()));
        int w = Math.max(1,(int)Math.round(source.getWidth()*scale));
        int h = Math.max(1,(int)Math.round(source.getHeight()*scale));
        var out = new BufferedImage(w,h,alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        var g = out.createGraphics();
        try {
            if (!alpha) {
                g.setColor(Color.WHITE);
                g.fillRect(0,0,w,h);
            }
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(source,0,0,w,h,null);
        } finally {
            g.dispose();
        }
        var stream = new ByteArrayOutputStream();
        if (!ImageIO.write(out,alpha?"png":"jpg",stream)) throw new IOException();
        return stream.toByteArray();
    }
}
