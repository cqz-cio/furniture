package cn.iocoder.yudao.module.erp.service.packaging;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static cn.iocoder.yudao.module.erp.service.packaging.PackagingReviewService.check;

/** Publish only flattened review copies. Never serve uploads or embed user-provided PDF actions. */
final class PackagingPdf {
    static final int MAX = 8 * 1024 * 1024;
    private PackagingPdf() {}

    static byte[] flatten(byte[] file) {
        check(file!=null && file.length>5 && file.length<=MAX &&
            "%PDF-".equals(new String(file,0,5,StandardCharsets.US_ASCII)), "请选择 8 MB 以内的 PDF 文件");
        try (PDDocument source=Loader.loadPDF(file); PDDocument result=new PDDocument()) {
            check(!source.isEncrypted() && source.getNumberOfPages()>0 && source.getNumberOfPages()<=30,
                    "请上传未加密且不超过 30 页的 PDF");
            PDFRenderer renderer = new PDFRenderer(source);
            renderer.setSubsamplingAllowed(true);
            long bytes=0;
            for (int i=0;i<source.getNumberOfPages();i++) {
                PDRectangle box=source.getPage(i).getCropBox();
                float longest=Math.max(box.getHeight(),box.getWidth());
                check(Float.isFinite(longest) && longest<=8000 && Math.min(box.getWidth(),box.getHeight())>=10,
                        "PDF 页面尺寸不符合要求");
                float scale=Math.min(2f,1800f/longest);
                var image=renderer.renderImage(i,scale,ImageType.RGB);
                var page=new PDPage(new PDRectangle(image.getWidth()/scale,image.getHeight()/scale));
                result.addPage(page);
                try (PDPageContentStream out=new PDPageContentStream(result,page)) {
                    var jpg=JPEGFactory.createFromImage(result,image,.88f);
                    out.drawImage(jpg,0,0,page.getMediaBox().getWidth(),page.getMediaBox().getHeight());
                    bytes+=jpg.getCOSObject().getLength();
                    check(bytes<=MAX,"审核副本较大，请拆分文件");
                } finally { image.flush(); }
            }
            ByteArrayOutputStream output=new ByteArrayOutputStream();
            result.save(output);
            check(output.size()<=MAX,"审核副本超过 8 MB，请拆分文件");
            return output.toByteArray();
        } catch (ServiceException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw new ServiceException(422,"无法生成审核副本，请检查 PDF 内容或密码保护");
        }
    }
}
