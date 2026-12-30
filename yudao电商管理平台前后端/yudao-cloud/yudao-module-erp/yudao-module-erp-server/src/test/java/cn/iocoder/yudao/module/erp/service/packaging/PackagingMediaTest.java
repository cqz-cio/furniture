package cn.iocoder.yudao.module.erp.service.packaging;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import org.junit.jupiter.api.Test;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import static org.junit.jupiter.api.Assertions.*;

class PackagingMediaTest {
    private byte[] pixels(boolean alpha) throws Exception {
        var out=new ByteArrayOutputStream();
        var fixture=new BufferedImage(480,257,alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        fixture.setRGB(101,101,0xFF326789);
        ImageIO.write(fixture,alpha ? "png":"jpg",out);
        return out.toByteArray();
    }
    @Test void stripsTrailingPayloadAndPreservesDimensions() throws Exception {
        var bytes=new ByteArrayOutputStream();
        bytes.write(pixels(true));
        bytes.write("private metadata".getBytes());
        var img=PackagingImage.decode(bytes.toByteArray());
        assertEquals("image/png",img.mime());
        assertEquals(480,img.width());
        assertEquals(257,img.height());
        assertArrayEquals(PackagingImage.decode(pixels(true)).data(),img.data());
        assertEquals(160,ImageIO.read(new ByteArrayInputStream(img.thumb())).getWidth());
    }
    @Test void normalizesJpegAndDerivesStableKey() throws Exception {
        var first=PackagingImage.decode(pixels(false));
        assertEquals("image/jpeg",first.mime());
        assertEquals(first.key(),PackagingImage.decode(pixels(false)).key());
        assertTrue(PackagingImage.managed(first.key()));
        assertEquals(first.digest(),PackagingImage.hash(first.data()));
        assertFalse(PackagingImage.managed("../"+first.key()));
        assertFalse(PackagingImage.managed(null));
    }
    @Test void contentAndPixelLimits() {
        for (byte[] file:new byte[][]{new byte[0],new byte[PackagingImage.LIMIT+1],"fake.jpg".getBytes(),
                "<svg></svg>".getBytes(),"%PDF-".getBytes()})
            assertThrows(ServiceException.class,()->PackagingImage.decode(file));
        assertDoesNotThrow(()->PackagingImage.dimensions(4000,4000));
        assertThrows(ServiceException.class,()->PackagingImage.dimensions(4001,4000));
        assertThrows(ServiceException.class,()->PackagingImage.dimensions(Integer.MAX_VALUE,7000));
        assertThrows(ServiceException.class,()->PackagingMediaService.field("  ",128,"标题"));
    }
}
