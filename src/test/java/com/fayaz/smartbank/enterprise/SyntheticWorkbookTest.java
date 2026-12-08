package com.fayaz.smartbank.enterprise;
import org.junit.jupiter.api.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;
import static org.junit.jupiter.api.Assertions.*;

class SyntheticWorkbookTest {
    private byte[] workbook(String value) throws IOException {
        var out=new ByteArrayOutputStream();
        try(var zip=new ZipOutputStream(out)) {
            add(zip,"[Content_Types].xml","<Types/>");
            add(zip,"xl/workbook.xml","<workbook/>");
            add(zip,"xl/worksheets/sheet1.xml","<worksheet xmlns='http://schemas.openxmlformats.org/spreadsheetml/2006/main'><sheetData>"+
                "<row r='1'><c r='A1' t='inlineStr'><is><t>status</t></is></c><c r='B1' t='inlineStr'><is><t>externalId</t></is></c><c r='C1' t='inlineStr'><is><t>name</t></is></c></row>"+
                "<row r='2'><c r='A2' t='inlineStr'><is><t>ACTIVE</t></is></c><c r='B2' t='inlineStr'><is><t>SYN-X</t></is></c><c r='C2' t='inlineStr'>"+value+"</c></row></sheetData></worksheet>");
        }
        return out.toByteArray();
    }
    private void add(ZipOutputStream zip,String name,String content)throws IOException {
        zip.putNextEntry(new ZipEntry(name));zip.write(content.getBytes(StandardCharsets.UTF_8));zip.closeEntry();
    }
    @Test void reorderedHeadersReadAsSyntheticRows()throws Exception{
        var rows=SyntheticWorkbook.read(workbook("<is><t>Synthetic Jane</t></is>"));
        assertEquals(1,rows.size());assertEquals("SYN-X",rows.getFirst().externalId());assertEquals("Synthetic Jane",rows.getFirst().name());
    }
    @Test void refusesFormulaAndNonWorkbook()throws Exception{
        assertThrows(IllegalArgumentException.class,()->SyntheticWorkbook.read(workbook("<f>1+1</f><v>2</v>")));
        assertThrows(IllegalArgumentException.class,()->SyntheticWorkbook.read("not xlsx".getBytes(StandardCharsets.UTF_8)));
    }
}
