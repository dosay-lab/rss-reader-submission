package fixture;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.w3c.dom.*;

/** Parses already received synthetic/test bytes. Outputs candidates, never approved articles. */
final class RealFeedParser {
 static final int MAX_ITEMS=100;
 static final String RSS1="http://purl.org/rss/1.0/", RDF="http://www.w3.org/1999/02/22-rdf-syntax-ns#", DC="http://purl.org/dc/elements/1.1/";
 enum Format { RSS_2_0, RSS_1_0_RDF }
 record Candidate(String sourceId, String externalId, String title, URI original, Instant publishedAt) {
  boolean identityReady(){return externalId!=null;}
 }
 record Preview(Format format,List<Candidate> candidates,int exactDuplicates) {
  Preview { candidates=List.copyOf(candidates); }
  // Feed-level number of exact occurrences removed, not a count of policy exclusions.
  Preview selecting(List<Candidate> selected){
   if(!candidates.containsAll(selected)||new HashSet<>(selected).size()!=selected.size())throw new IllegalArgumentException("SELECTION_UNVERIFIED");
   return new Preview(format,selected,exactDuplicates);
  }
  // A synthetic one-item identity projection has no original feed occurrences.
  static Preview forIdentity(Candidate candidate){return new Preview(Format.RSS_2_0,List.of(candidate),0);}
  long identityHolds(){return candidates.stream().filter(c->!c.identityReady()).count();}
 }
 private RealFeedParser(){}
 static Preview parse(String sourceId,byte[] body)throws Exception {
  RealSourceCatalog.Source source=RealSourceCatalog.require(sourceId);
  if(body==null||body.length>SafeXml.LIMIT)throw new IllegalArgumentException("XML_SIZE_LIMIT");
  Document doc=SafeXml.builder(true).parse(new ByteArrayInputStream(body));
  Element root=doc.getDocumentElement();
  if(matches(root,null,"rss")&&"2.0".equals(root.getAttribute("version")))return rss2(source,root);
  if(matches(root,RDF,"RDF"))return rss1(source,root);
  throw new IllegalArgumentException("FEED_FORMAT_UNSUPPORTED");
 }
 private static Preview rss2(RealSourceCatalog.Source source,Element root){
  return rss2(source,root,java.util.function.UnaryOperator.identity());
 }
 static Preview parseReviewed(String sourceId,byte[] body,java.util.function.UnaryOperator<List<Candidate>> selection)throws Exception{
  var source=RealSourceCatalog.require(sourceId);
  if(!"SRC-01".equals(sourceId)||body==null||body.length>SafeXml.LIMIT)throw new IllegalArgumentException("REVIEWED_INPUT_REJECTED");
  var root=SafeXml.builder(true).parse(new ByteArrayInputStream(body)).getDocumentElement();
  if(!matches(root,null,"rss")||!"2.0".equals(root.getAttribute("version")))throw new IllegalArgumentException("REVIEWED_FORMAT_REJECTED");
  return rss2(source,root,selection);
 }
 private static Preview rss2(RealSourceCatalog.Source source,Element root,java.util.function.UnaryOperator<List<Candidate>> selection){
  Element channel=one(root,null,"channel");
  List<Element> items=children(channel,null,"item"); bounded(items.size());
  List<Candidate> result=new ArrayList<>();
  for(Element item:items){
   String id=text(item,null,"guid",false,200), title=text(item,null,"title",true,500), link=text(item,null,"link",true,500);
   String pub=text(item,null,"pubDate",false,128), dc=text(item,DC,"date",false,128);
   Instant date=pub==null?null:rfc(pub), other=dc==null?null:iso(dc);
   if(date!=null&&other!=null&&!date.equals(other))throw new IllegalArgumentException("DATE_CONFLICT");
   result.add(new Candidate(source.id(),id,title,RealSourceCatalog.candidateOriginal(source,link),date!=null?date:other));
  }
  // Every row, including excluded rows, has passed safety, field, date and URL checks.
  return checked(Format.RSS_2_0,selection.apply(List.copyOf(result)));
 }
 private static Preview rss1(RealSourceCatalog.Source source,Element root){
  Element channel=one(root,RSS1,"channel"), seq=one(one(channel,RSS1,"items"),RDF,"Seq");
  List<Element> items=children(root,RSS1,"item"), refs=children(seq,RDF,"li"); bounded(items.size());bounded(refs.size());
  Map<String,Candidate> byId=new LinkedHashMap<>();
  for(Element item:items){
   String id=attr(item,RDF,"about",200),title=text(item,RSS1,"title",true,500),link=text(item,RSS1,"link",true,500),date=text(item,DC,"date",false,128);
   Candidate candidate=new Candidate(source.id(),id,title,RealSourceCatalog.candidateOriginal(source,link),date==null?null:iso(date));
   if(byId.putIfAbsent(id,candidate)!=null)throw new IllegalArgumentException("IDENTITY_CONFLICT");
  }
  List<Candidate> result=new ArrayList<>();
  for(Element ref:refs){Candidate c=byId.remove(attr(ref,RDF,"resource",200));if(c==null)throw new IllegalArgumentException("RDF_SEQUENCE_MISMATCH");result.add(c);}
  if(!byId.isEmpty())throw new IllegalArgumentException("RDF_SEQUENCE_MISMATCH");
  return checked(Format.RSS_1_0_RDF,result);
 }
 // Separate D-062 entry. HTTP originals are opaque provenance, NEVER approved browser URLs.
 // All raw rows and RDF references are checked before a pinned per-item map is consulted.
 static Preview parseMappedSrc02(byte[] body,java.util.function.UnaryOperator<List<Candidate>> mapping)throws Exception{
  if(body==null||body.length>SafeXml.LIMIT)throw new IllegalArgumentException("XML_SIZE_LIMIT");
  var root=SafeXml.builder(true).parse(new ByteArrayInputStream(body)).getDocumentElement();
  if(!matches(root,RDF,"RDF"))throw new IllegalArgumentException("D062_FORMAT_REJECTED");
  var channel=one(root,RSS1,"channel");var seq=one(one(channel,RSS1,"items"),RDF,"Seq");
  var items=children(root,RSS1,"item");var refs=children(seq,RDF,"li");bounded(items.size());bounded(refs.size());
  Map<String,Candidate> byId=new LinkedHashMap<>();
  for(var item:items){
   String id=attr(item,RDF,"about",200),title=text(item,RSS1,"title",true,500),link=text(item,RSS1,"link",true,500),date=text(item,DC,"date",false,128);
   D062Mapping.checkRawOriginal(link);var c=new Candidate("SRC-02",id,title,URI.create(link),date==null?null:iso(date));
   if(byId.putIfAbsent(id,c)!=null)throw new IllegalArgumentException("IDENTITY_CONFLICT");
  }
  List<Candidate> ordered=new ArrayList<>();for(var ref:refs){var c=byId.remove(attr(ref,RDF,"resource",200));if(c==null)throw new IllegalArgumentException("RDF_SEQUENCE_MISMATCH");ordered.add(c);}
  if(!byId.isEmpty())throw new IllegalArgumentException("RDF_SEQUENCE_MISMATCH");
  return checked(Format.RSS_1_0_RDF,mapping.apply(List.copyOf(ordered)));
 }
 private static Preview checked(Format format,List<Candidate> rows){
  Map<String,Candidate> ids=new HashMap<>();Map<URI,Candidate> urls=new HashMap<>();
  List<Candidate> unique=new ArrayList<>();int duplicates=0;
  for(Candidate c:rows){
   Candidate sameId=c.externalId()==null?null:ids.get(c.externalId());
   Candidate sameUrl=urls.get(c.original());
   if(sameId!=null&&!sameId.equals(c))throw new IllegalArgumentException("IDENTITY_CONFLICT");
   if(sameUrl!=null&&!sameUrl.equals(c))throw new IllegalArgumentException("URL_REVIEW_REQUIRED");
   if(sameId!=null||sameUrl!=null){duplicates++;continue;}
   if(c.externalId()!=null)ids.put(c.externalId(),c);
   urls.put(c.original(),c);unique.add(c);
  }
  return new Preview(format,unique,duplicates);
 }
 private static void bounded(int n){if(n>MAX_ITEMS)throw new IllegalArgumentException("ITEM_LIMIT");}
 private static boolean matches(Element e,String ns,String local){return Objects.equals(ns,e.getNamespaceURI())&&local.equals(e.getLocalName());}
 private static List<Element> children(Element e,String ns,String local){List<Element> out=new ArrayList<>();for(Node n=e.getFirstChild();n!=null;n=n.getNextSibling())if(n instanceof Element child&&matches(child,ns,local))out.add(child);return out;}
 private static Element one(Element e,String ns,String local){List<Element> l=children(e,ns,local);if(l.size()!=1)throw new IllegalArgumentException("FIELD_CARDINALITY");return l.getFirst();}
 private static String text(Element e,String ns,String local,boolean required,int max){
  List<Element> l=children(e,ns,local);if(l.isEmpty()&&!required)return null;if(l.size()!=1)throw new IllegalArgumentException("FIELD_CARDINALITY");
  Element f=l.getFirst();for(Node n=f.getFirstChild();n!=null;n=n.getNextSibling())if(n instanceof Element)throw new IllegalArgumentException("FIELD_STRUCTURE");
  return field(f.getTextContent().strip(),max);
 }
 private static String attr(Element e,String ns,String local,int max){return field(e.getAttributeNS(ns,local),max);}
 private static String field(String value,int max){if(value.isBlank()||value.length()>max||value.codePoints().anyMatch(c->Character.isISOControl(c)))throw new IllegalArgumentException("FIELD_LIMIT");return value;}
 private static Instant rfc(String s){try{return ZonedDateTime.parse(s,DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();}catch(DateTimeException e){throw new IllegalArgumentException("DATE_UNSUPPORTED");}}
 private static Instant iso(String s){try{return OffsetDateTime.parse(s,DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant();}catch(DateTimeException e){throw new IllegalArgumentException("DATE_UNSUPPORTED");}}
}
