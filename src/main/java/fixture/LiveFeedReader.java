package fixture;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.*;
import org.w3c.dom.*;

/** D-066: fixed official RSS feeds, metadata only. Never accepts a caller-selected URL.
 * The legacy private exact-XML authority remains separate and unchanged.
 */
final class LiveFeedReader {
 record Item(String source,String identity,String title,String original,Instant date,String genre) {}
 record Result(List<Item> accepted,int held,int duplicates,int seen) {
  Result { accepted=List.copyOf(accepted); }
 }
 @FunctionalInterface interface Receiver { byte[] read(URI fixedUri) throws Exception; }
 private LiveFeedReader(){}
 static Result read(String sourceId,Receiver transport)throws Exception {
  RealSourceCatalog.Source source=RealSourceCatalog.require(sourceId);
  byte[] body=Objects.requireNonNull(transport).read(source.feed());
  if(body==null||body.length<1||body.length>SafeXml.LIMIT)throw new IOException("LIVE_XML_SIZE_REJECTED");
  Document doc=SafeXml.builder(true).parse(new ByteArrayInputStream(body));
  Element root=doc.getDocumentElement();
  List<Element> raw;List<Element> refs=null;
  if(tag(root,null,"rss")&&"2.0".equals(root.getAttribute("version"))) {
   raw=children(one(root,null,"channel"),null,"item");
  }else if(tag(root,RealFeedParser.RDF,"RDF")) {
   raw=children(root,RealFeedParser.RSS1,"item");
   refs=children(one(one(one(root,RealFeedParser.RSS1,"channel"),RealFeedParser.RSS1,"items"),RealFeedParser.RDF,"Seq"),RealFeedParser.RDF,"li");
  }else throw new IOException("LIVE_XML_FORMAT_REJECTED");
  if(raw.size()>100||refs!=null&&refs.size()>100)throw new IOException("LIVE_ITEM_LIMIT");
  int held=0,duplicates=0;
  List<Item> candidates=new ArrayList<>();
  Map<String,Item> rdfById=new LinkedHashMap<>();
  for(Element e:raw){
   boolean rdf=refs!=null;
   String rdfId=null;
   if(rdf){rdfId=attr(e,RealFeedParser.RDF,"about",200);if(rdfById.containsKey(rdfId))throw new IOException("LIVE_RDF_DUPLICATE_ID");}
   try {
    String id=rdf?rdfId:value(e,null,"guid",false,200);
    String title=value(e,rdf?RealFeedParser.RSS1:null,"title",true,500);
    String original=value(e,rdf?RealFeedParser.RSS1:null,"link",true,500);
    String pub=rdf?null:value(e,null,"pubDate",false,128);
    String dc=value(e,RealFeedParser.DC,"date",false,128);
    Instant pubAt=pub==null?null:ZonedDateTime.parse(pub,DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
    Instant dcAt=dc==null?null:OffsetDateTime.parse(dc).toInstant();
    if(pubAt!=null&&dcAt!=null&&!pubAt.equals(dcAt))throw new IllegalArgumentException("LIVE_DATE_CONFLICT");
    Instant at=pubAt==null?dcAt:pubAt;
    if(at!=null&&at.isAfter(Instant.now().plus(Duration.ofHours(24))))throw new IllegalArgumentException("LIVE_FUTURE_DATE");
    // No HTTP-to-HTTPS rewrite. SRC-02 HTTP originals must be individually mapped by a separate review.
    URI checked=RealSourceCatalog.candidateOriginal(source,original);
    // Conservative topic holds derived from the source's content classes, not old per-item indexes.
    if(sourceId.equals("SRC-01")&&(checked.getRawPath().startsWith("/procurement")||title.contains("動画")))throw new IllegalArgumentException("LIVE_TOPIC_REVIEW_REQUIRED");
    String identity=(id==null?checked.toString():id);
    Item item=new Item(sourceId,identity,title,checked.toString(),at,genre(sourceId));
    if(rdf)rdfById.put(id,item);
    else candidates.add(item);
   }catch(Exception rejected){held++;if(rdf)rdfById.put(rdfId,null);}
  }
  if(refs!=null){
   Set<String> consumed=new HashSet<>();
   for(Element r:refs){String id=attr(r,RealFeedParser.RDF,"resource",200);Item row=rdfById.get(id);
    if(!rdfById.containsKey(id)||!consumed.add(id))throw new IOException("LIVE_RDF_SEQUENCE_REJECTED");
    if(row!=null)candidates.add(row);
   }
   if(consumed.size()!=rdfById.size())throw new IOException("LIVE_RDF_SEQUENCE_REJECTED");
  }
  // Conflicting IDs/URLs are all held (not merged). Identical repetitions are deduplicated.
  Map<String,Item> ids=new HashMap<>(), urls=new HashMap<>();
  Set<String> conflicts=new HashSet<>();
  for(Item i:candidates){
   Item oldId=ids.putIfAbsent(i.identity(),i),oldUrl=urls.putIfAbsent(i.original(),i);
   if(oldId!=null&&!oldId.equals(i)) {conflicts.add(i.identity());conflicts.add(oldId.identity());}
   if(oldUrl!=null&&!oldUrl.equals(i)) {conflicts.add(i.identity());conflicts.add(oldUrl.identity());}
  }
  List<Item> accepted=new ArrayList<>();Set<String> used=new HashSet<>();
  for(Item i:candidates){
   if(conflicts.contains(i.identity())){held++;continue;}
   if(!used.add(i.identity())){duplicates++;continue;}
   accepted.add(i);
  }
  return new Result(accepted,held,duplicates,raw.size());
 }
 static String genre(String source){return switch(source){case "SRC-01"->"digital-government";case "SRC-02"->"transport";case "SRC-03"->"research-guide";default->throw new IllegalArgumentException("LIVE_SOURCE_NOT_REGISTERED");};}
 private static boolean tag(Element el,String ns,String local){return Objects.equals(el.getNamespaceURI(),ns)&&local.equals(el.getLocalName());}
 private static List<Element> children(Element el,String ns,String local){List<Element> result=new ArrayList<>();for(Node n=el.getFirstChild();n!=null;n=n.getNextSibling())if(n instanceof Element child&&tag(child,ns,local))result.add(child);return result;}
 private static Element one(Element el,String ns,String local){List<Element> found=children(el,ns,local);if(found.size()!=1)throw new IllegalArgumentException("LIVE_FIELD_CARDINALITY");return found.getFirst();}
 private static String value(Element el,String ns,String local,boolean required,int length){List<Element> fields=children(el,ns,local);if(fields.isEmpty()&&!required)return null;if(fields.size()!=1)throw new IllegalArgumentException("LIVE_FIELD_CARDINALITY");Element one=fields.getFirst();if(one.getElementsByTagName("*").getLength()>0)throw new IllegalArgumentException("LIVE_NESTED_FIELD");return field(one.getTextContent(),length);}
 private static String attr(Element el,String ns,String local,int length){return field(el.getAttributeNS(ns,local),length);}
 private static String field(String s,int max){if(s==null||s.isBlank()||s.length()>max||s.codePoints().anyMatch(Character::isISOControl))throw new IllegalArgumentException("LIVE_FIELD_REJECTED");return s.strip();}

 /** Production network path: no proxy, one DNS lookup, selected numeric public IP, hostname-verified TLS. */
 static byte[] fetchOfficial(URI fixed)throws Exception{
  RealHttpTransport.requireFixed(fixed);
  return RealHttpTransport.coordinate(fixed,LiveFeedReader::resolve,LiveFeedReader::connect,System::nanoTime);
 }
 static List<RealHttpTransport.Address> resolve(String host,RealHttpTransport.Deadline deadline)throws IOException {
  if(RealSourceCatalog.all().stream().noneMatch(s->s.feed().getHost().equals(host)))throw new IOException("LIVE_DNS_HOST_NOT_ALLOWED");
  ExecutorService pool=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"live-rss-dns");t.setDaemon(true);return t;});
  Future<InetAddress[]> f=pool.submit(()->InetAddress.getAllByName(host));
  try {
   InetAddress[] all=f.get(Math.min(3000,deadline.remainingMillis()),TimeUnit.MILLISECONDS);
   if(all.length==0||all.length>RealHttpTransport.MAX_DNS_ANSWERS)throw new IOException("LIVE_DNS_ANSWER_COUNT");
   List<RealHttpTransport.Address> result=new ArrayList<>();
   for(InetAddress a:all){var value=new RealHttpTransport.Address(a.getAddress());if(!RealHttpTransport.publicAddress(value))throw new IOException("LIVE_DNS_ADDRESS_DENIED");result.add(value);}
   // Prefer IPv4 if available, but never retry on a connection failure.
   result.sort(Comparator.comparingInt(a->a.bytes().length));return List.copyOf(result);
  }catch(TimeoutException e){f.cancel(true);throw new IOException("LIVE_DNS_TIMEOUT",e);
  }catch(ExecutionException e){throw new IOException("LIVE_DNS_FAILED",e.getCause());
  }catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException("LIVE_DNS_INTERRUPTED",e);
  }finally{pool.shutdownNow();try{if(!pool.awaitTermination(400,TimeUnit.MILLISECONDS))throw new IOException("LIVE_DNS_WORKER_UNTERMINATED");}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException("LIVE_DNS_WORKER_INTERRUPTED",e);}}
 }
 private static RealHttpTransport.Channel connect(RealHttpTransport.Route route,int timeout,RealHttpTransport.Deadline deadline)throws IOException{
  // Numeric-only socket; no second DNS lookup. Same approved fixed URI verified by the coordinator.
  RealHttpTransport.Route checked=RealHttpTransport.route(route.feed(),route.all());
  if(!checked.equals(route))throw new IOException("LIVE_ROUTE_MISMATCH");
  try{
   SSLContext context=SSLContext.getInstance("TLS");context.init(new KeyManager[0],null,null);
   InetSocketAddress peer=new InetSocketAddress(InetAddress.getByAddress(route.selected().bytes()),443);
   ApacheTlsExchange exchange=ApacheTlsExchange.open(route.feed(),peer,context,timeout,deadline);
   try{RealHttpTransport.verifyPeer(route,exchange.peer());}catch(Exception e){exchange.close();throw e;}
   return exchange;
  }catch(IOException e){throw e;}catch(Exception e){throw new IOException("LIVE_TLS_STOP",e);}
 }
}
