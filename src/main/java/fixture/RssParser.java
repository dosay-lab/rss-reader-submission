package fixture;
import java.io.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import javax.xml.parsers.*;
import org.w3c.dom.*;
import org.springframework.stereotype.Component;
@Component
public class RssParser {
 public static final int LIMIT=SafeXml.LIMIT;
 DocumentBuilder secureBuilder()throws Exception{return SafeXml.builder(false);}
 public List<ParsedArticle> parse(InputStream input,String source)throws Exception{
  byte[] data=input.readNBytes(LIMIT+1);if(data.length>LIMIT)throw new IllegalArgumentException("XML_SIZE_LIMIT");
  Document doc=secureBuilder().parse(new ByteArrayInputStream(data));Element root=doc.getDocumentElement();
  if(!root.getTagName().equals("rss")||!root.getAttribute("version").equals("2.0"))throw new IllegalArgumentException("RSS_FORMAT");
  List<Element> channels=children(root,"channel");if(channels.size()!=1)throw new IllegalArgumentException("RSS_FORMAT");
  List<ParsedArticle> result=new ArrayList<>();
  for(Element item:children(channels.getFirst(),"item")){
   String guid=text(item,"guid",true),url=text(item,"link",true),title=text(item,"title",true),date=text(item,"pubDate",false);
   if(guid.length()>200||title.length()>500)throw new IllegalArgumentException("FIELD_LIMIT");
   String approved=FixtureCatalog.original(source,guid);if(!url.equals(approved))throw new IllegalArgumentException("UNAPPROVED_ORIGINAL");
   Instant time=date==null?null:ZonedDateTime.parse(date,DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
   result.add(new ParsedArticle(guid,url,approved,title,time));
  }return result;
 }
 static List<Element> children(Element parent,String tag){List<Element> r=new ArrayList<>();for(Node n=parent.getFirstChild();n!=null;n=n.getNextSibling())if(n instanceof Element e&&e.getTagName().equals(tag))r.add(e);return r;}
 static String text(Element e,String tag,boolean required){List<Element> list=children(e,tag);if(list.isEmpty()&&!required)return null;if(list.size()!=1||list.getFirst().getTextContent().isBlank())throw new IllegalArgumentException("FIELD_MISSING");return list.getFirst().getTextContent().trim();}
}
