package cn.iocoder.yudao.module.erp.service.packaging;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionJavaScript;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static cn.iocoder.yudao.module.erp.service.packaging.PackagingDocumentService.next;
import static org.junit.jupiter.api.Assertions.*;

class PackagingOperationsTest {
    @Test void independentGates() {
        assertEquals("approved",next("pending","approve","",true,true));
        assertEquals("published",next("approved","publish","",true,true));
        assertEquals("offline",next("published","offline","",false,false));
        assertEquals("returned",next("pending","return","范围不匹配",true,true));
    }
    @Test void rejectsStaleOrSkippedStates() {
        assertThrows(ServiceException.class,()->next("pending","publish","",true,true));
        assertThrows(ServiceException.class,()->next("approved","publish","",false,true));
        assertThrows(ServiceException.class,()->next("approved","publish","",true,false));
        assertThrows(ServiceException.class,()->next("returned","approve","",true,true));
        assertThrows(ServiceException.class,()->next("pending","return"," ",true,true));
    }
    @Test void doesNotPublishOriginal() throws IOException {
        ByteArrayOutputStream original=new ByteArrayOutputStream();
        try (PDDocument doc=new PDDocument()) {
            doc.addPage(new PDPage());
            doc.getDocumentCatalog().setOpenAction(new PDActionJavaScript("void(0)"));
            doc.save(original);
        }
        try(PDDocument doc=Loader.loadPDF(PackagingPdf.flatten(original.toByteArray()))) {
            assertNull(doc.getDocumentCatalog().getOpenAction());
            assertEquals(1,doc.getNumberOfPages());
        }
    }
    @Test void rejectsNonDocuments() {
        assertThrows(ServiceException.class,()->PackagingPdf.flatten("an image".getBytes()));
        assertThrows(ServiceException.class,()->PackagingPdf.flatten("%PDF-broken".getBytes()));
    }
}
