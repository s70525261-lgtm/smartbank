package com.fayaz.smartbank.enterprise;

import java.io.*;
import java.util.*;
import java.util.zip.*;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;

/** Bounded, data-only XLSX reader for the synthetic customer template. No formulas, macros or external resources. */
final class SyntheticWorkbook {
    private static final int MAX_EXPANDED=16_000_000;
    private static final Set<String> REQUIRED=Set.of("externalid","name","status");
    private SyntheticWorkbook(){}
    static List<EnterpriseOperations.CustomerRow> read(byte[] file) {
        if(file.length<4||file.length>2_000_000||file[0]!='P'||file[1]!='K'||file[2]!=3||file[3]!=4)
            throw new IllegalArgumentException("Use a valid XLSX file under 2 MB.");
        try {
            Map<String,byte[]> parts=new HashMap<>(); Set<String> names=new HashSet<>();
            int total=0;
            try(var zip=new ZipInputStream(new ByteArrayInputStream(file))) {
                for(ZipEntry entry;(entry=zip.getNextEntry())!=null;){
                    String name=entry.getName();
                    if(names.size()>=128||!names.add(name)||name.toLowerCase(Locale.ROOT).contains("vbaproject")||name.startsWith("xl/externalLinks/"))throw bad();
                    boolean keep=Set.of("[Content_Types].xml","xl/workbook.xml","xl/sharedStrings.xml","xl/worksheets/sheet1.xml").contains(name);
                    var output=new ByteArrayOutputStream();byte[] buf=new byte[8192];
                    for(int n;(n=zip.read(buf))!=-1;){total+=n;if(total>MAX_EXPANDED)throw bad();if(keep)output.write(buf,0,n);}
                    if(keep)parts.put(name,output.toByteArray());
                }
            }
            if(!parts.keySet().containsAll(Set.of("[Content_Types].xml","xl/workbook.xml","xl/worksheets/sheet1.xml")))throw bad();
            List<String> shared=new ArrayList<>();
            if(parts.containsKey("xl/sharedStrings.xml")){
                var strings=xml(parts.get("xl/sharedStrings.xml")).getElementsByTagNameNS("*","si");
                if(strings.getLength()>40000)throw bad();
                for(int i=0;i<strings.getLength();i++)shared.add(text((Element)strings.item(i),"t"));
            }
            var rows=xml(parts.get("xl/worksheets/sheet1.xml")).getElementsByTagNameNS("*","row");
            if(rows.getLength()<2||rows.getLength()>10001)throw bad();
            Map<String,String> headers=new HashMap<>();List<EnterpriseOperations.CustomerRow> result=new ArrayList<>();
            for(int i=0;i<rows.getLength();i++){
                Map<String,String> values=new HashMap<>();
                var cells=((Element)rows.item(i)).getElementsByTagNameNS("*","c");
                for(int j=0;j<cells.getLength();j++){
                    Element cell=(Element)cells.item(j);
                    if(cell.getElementsByTagNameNS("*","f").getLength()>0||!cell.getAttribute("r").matches("[A-Z]{1,3}[1-9][0-9]{0,6}"))throw bad();
                    String column=cell.getAttribute("r").replaceAll("[0-9]+$","");
                    String value="inlineStr".equals(cell.getAttribute("t"))?text(cell,"t"):text(cell,"v");
                    if("s".equals(cell.getAttribute("t")))value=shared.get(Integer.parseInt(value));
                    if(value.length()>500||values.putIfAbsent(column,value.strip())!=null)throw bad();
                }
                if(i==0){
                    for(var cell:values.entrySet()){
                        String field=cell.getValue().toLowerCase(Locale.ROOT);
                        if(REQUIRED.contains(field)&&headers.putIfAbsent(field,cell.getKey())!=null)throw bad();
                    }
                    if(!headers.keySet().equals(REQUIRED))throw new IllegalArgumentException("Excel headers must include externalId, name, status (any order).");
                }else if(values.values().stream().anyMatch(v->!v.isBlank())){
                    result.add(new EnterpriseOperations.CustomerRow(values.get(headers.get("externalid")),values.get(headers.get("name")),values.get(headers.get("status"))));
                }
            }
            if(result.isEmpty())throw bad();
            return result;
        }catch(IllegalArgumentException e){throw e;}
        catch(Exception e){throw new IllegalArgumentException("Unreadable or unsupported XLSX workbook.");}
    }
    private static Document xml(byte[] data)throws Exception {
        var f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);f.setXIncludeAware(false);f.setExpandEntityReferences(false);
        f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING,true);
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
        f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD,"");f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA,"");
        return f.newDocumentBuilder().parse(new ByteArrayInputStream(data));
    }
    private static String text(Element e,String tag){
        var nodes=e.getElementsByTagNameNS("*",tag);StringBuilder out=new StringBuilder();
        for(int i=0;i<nodes.getLength();i++)out.append(nodes.item(i).getTextContent());
        return out.toString();
    }
    private static IllegalArgumentException bad(){return new IllegalArgumentException("Use one data-only XLSX worksheet with up to 10,000 customer rows, no formulas or external links.");}
}
