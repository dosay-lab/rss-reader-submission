package fixture;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import org.w3c.dom.*;
import static fixture.RealStoreModel.require;

/** Only the three bundled, explicitly self-authored feeds. Never accepts a provider ID/URL. */
final class SubmissionContent {
 record Item(long id,String source,String guid,String title,String body,String genre,Instant published) {
  String url(){return "/self-original/"+id;}
  Map<String,Object> dto(){var m=new LinkedHashMap<String,Object>();m.put("articleId",Long.toString(id));m.put("sourceId",source);m.put("sourceName",sourceName(source));m.put("title",title);m.put("originalUrl",url());m.put("publishedAt",published.toString());m.put("attributionText","卒業制作の自作記事・実在する配信元のニュースではありません");m.put("linkOpenMode","SAME_TAB");m.put("dataKind","SELF_AUTHORED");return m;}
 }
 static final List<String> SOURCES=List.of("SELF-01","SELF-02","SELF-03");
 static String sourceName(String id){return switch(id){case "SELF-01"->"自作RSS｜まちと暮らし";case "SELF-02"->"自作RSS｜社会と仕組み";case "SELF-03"->"自作RSS｜調べるノート";default->throw new IllegalArgumentException("SELF_SOURCE_INVALID");};}
 static byte[] resource(String file)throws Exception{try(var in=SubmissionContent.class.getResourceAsStream("/submission-feeds/"+file)){require(in!=null,"SELF_RESOURCE_MISSING");byte[] b=in.readNBytes(SafeXml.LIMIT+1);require(b.length<=SafeXml.LIMIT,"SELF_INPUT_TOO_LARGE");return b;}}
 static List<Item> all()throws Exception{
  String[] lines=new String(resource("manifest.tsv"),StandardCharsets.UTF_8).split("\n");require(lines.length==3,"SELF_MANIFEST_INVALID");List<Item> items=new ArrayList<>();
  for(int i=0;i<3;i++){String id=SOURCES.get(i);String[] f=lines[i].split("\t");require(f.length==2&&f[0].equals(id+".xml"),"SELF_MANIFEST_INVALID");byte[] b=resource(f[0]);require(ManualXmlInput.hash(b).equals(f[1]),"SELF_INPUT_HASH_MISMATCH");items.addAll(parse(id,b));}
  require(items.size()==108&&items.stream().map(Item::id).distinct().count()==108&&items.stream().map(Item::guid).distinct().count()==108,"SELF_CORPUS_INVALID");
  return items.stream().sorted(Comparator.comparingLong(Item::id)).toList();
 }
 static List<Item> parse(String source,byte[] bytes)throws Exception{
  require(SOURCES.contains(source)&&bytes.length>0&&bytes.length<=SafeXml.LIMIT,"SELF_INPUT_REJECTED");var doc=SafeXml.builder(true).parse(new ByteArrayInputStream(bytes));var root=doc.getDocumentElement();require(root.getTagName().equals("rss")&&root.getAttribute("version").equals("2.0"),"SELF_FORMAT_REJECTED");var channels=children(root,"channel");require(channels.size()==1,"SELF_FORMAT_REJECTED");var channel=channels.getFirst();require(text(channel,"title").equals(sourceName(source)),"SELF_SOURCE_MISMATCH");var nodes=children(channel,"item");require(nodes.size()<=100,"SELF_ITEM_LIMIT");Set<Long> ids=new HashSet<>();Set<String> guids=new HashSet<>();List<Item> result=new ArrayList<>();
  for(var node:nodes){String guid=text(node,"guid"),title=text(node,"title"),body=text(node,"description"),genre=text(node,"category"),link=text(node,"link");require(guid.matches("SELF-[0-9]{7}")&&title.length()<=200&&body.length()<=1600&&IntegratedExploration.genreIds().contains(genre),"SELF_ITEM_REJECTED");long id=Long.parseLong(guid.substring(5));require(id>=1000001&&id<=1000108&&link.equals("/self-original/"+id)&&ids.add(id)&&guids.add(guid),"SELF_IDENTITY_REJECTED");Instant date=Instant.parse(text(node,"pubDate"));require(!date.isAfter(Instant.now()),"SELF_DATE_REJECTED");result.add(new Item(id,source,guid,title,body,genre,date));}
  return List.copyOf(result);
 }
 private static List<Element> children(Element parent,String tag){List<Element> out=new ArrayList<>();for(Node n=parent.getFirstChild();n!=null;n=n.getNextSibling())if(n instanceof Element e&&e.getTagName().equals(tag))out.add(e);return out;}
 private static String text(Element parent,String tag){var children=children(parent,tag);require(children.size()==1,"SELF_FIELD_REJECTED");Element e=children.getFirst();require(e.getElementsByTagName("*").getLength()==0,"SELF_NESTED_MARKUP_REJECTED");String s=e.getTextContent();require(s!=null&&!s.isBlank()&&s.codePoints().noneMatch(Character::isISOControl),"SELF_FIELD_REJECTED");return s;}
}
