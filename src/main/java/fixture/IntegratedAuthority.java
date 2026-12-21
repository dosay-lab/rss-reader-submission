package fixture;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import static fixture.RealStoreModel.*;

/** Three fixed local inputs; no network. Actual authority is digest-pinned, not inferred from possession. */
final class IntegratedAuthority {
 static final java.util.concurrent.ConcurrentMap<String,String> HELD_SOURCES=new java.util.concurrent.ConcurrentHashMap<>();
 enum Action { INIT,PREVIEW,IMPORT,REVIEW,VIEW }
 static final Instant DEMO_CHECKED=Instant.parse("2026-12-01T00:00:00Z"),DEMO_UNTIL=Instant.parse("2030-01-01T00:00:00Z");
 record Receipt(String source,String origin,Instant obtained,String hash,String kind){
  Receipt{var s=RealSourceCatalog.require(source);require(s.feed().toASCIIString().equals(origin)&&obtained!=null&&hash!=null&&hash.matches("[a-f0-9]{64}")&&Set.of("MANUAL_BROWSER","SELF_AUTHORED").contains(kind),"INTEGRATED_PROVENANCE_REJECTED");}
 }
 record Scope(Receipt receipt,String scopeHash,Set<Action> actions,RealAuthority.Bundle authority,Map<String,Set<String>> memberships){
  Scope{actions=Set.copyOf(actions);memberships=Map.copyOf(memberships);}
 }
 static final class Context {
  final boolean demo;final String source;final Map<String,Scope> scopes;
  private Context(boolean d,String s,Map<String,Scope> a){demo=d;source=s;scopes=Map.copyOf(a);}
  Scope scope(){return scopes.get(source);}Receipt receipt(){return scope().receipt();}
  void requireAction(Action action)throws Exception{
   var fresh=load(demo,source,action);require(scopes.keySet().equals(fresh.scopes.keySet()),"INTEGRATED_SCOPE_CHANGED");
   for(String id:scopes.keySet())require(scopes.get(id).scopeHash().equals(fresh.scopes.get(id).scopeHash()),"INTEGRATED_SCOPE_CHANGED");
  }
  RealAuthority.Bundle bundle()throws Exception{
   // Recheck every contributing scope, including revocation/expiry, before each DB/read boundary.
   var fresh=load(demo,source,scope().actions().iterator().next());
   require(scopes.keySet().equals(fresh.scopes.keySet()),"INTEGRATED_SCOPE_CHANGED");
   Map<String,RealAuthority.SourceRule> ss=new LinkedHashMap<>();Map<RealAuthority.Key,RealAuthority.ItemRule> aa=new HashMap<>();Map<String,RealAuthority.PreviewRule> pp=new HashMap<>();
   for(var reg:RealSourceCatalog.all()){
    Scope s=scopes.get(reg.id());
    if(s==null){ss.put(reg.id(),new RealAuthority.SourceRule(reg.id(),new Policy("d059-unreviewed-v1","UNREVIEWED_NO_PERMISSION",DEMO_CHECKED),DEMO_UNTIL,RealAuthority.Decision.UNREVIEWED,RealAuthority.Decision.UNREVIEWED,RealAuthority.Decision.UNREVIEWED,false));continue;}
    require(s.scopeHash().equals(fresh.scopes.get(reg.id()).scopeHash()),"INTEGRATED_SCOPE_CHANGED");var rule=s.authority().source(reg.id());
    boolean input=s.actions().contains(Action.PREVIEW)||s.actions().contains(Action.IMPORT),store=s.actions().contains(Action.IMPORT),serve=s.actions().contains(Action.VIEW)&&s.actions().contains(Action.REVIEW);
    ss.put(reg.id(),new RealAuthority.SourceRule(rule.id(),rule.policy(),rule.until(),input?rule.fetch():RealAuthority.Decision.DENY,store?rule.store():RealAuthority.Decision.DENY,serve?rule.serve():RealAuthority.Decision.DENY,serve&&rule.selectable()));
    for(var item:s.authority().items().entrySet())if(item.getKey().use()==RealAuthority.Use.STORE?store:serve)aa.put(item.getKey(),item.getValue());
    if(s.actions().contains(Action.PREVIEW))pp.putAll(s.authority().previews());
   }return new RealAuthority.Bundle(ss,aa,pp);
  }
  byte[] input(Action action)throws Exception{requireAction(action);Receipt r=receipt();byte[] b=ManualXmlInput.bounded(ManualXmlInput.directory(demo?"integrated-demo-input":"integrated-input").resolve(source+".xml"),SafeXml.LIMIT);require(ManualXmlInput.hash(b).equals(r.hash()),"INTEGRATED_INPUT_HASH_MISMATCH");return b;}
  Set<String> memberships(RealFeedParser.Candidate c)throws Exception{
   var s=scopes.get(c.sourceId());require(s!=null,"INTEGRATED_CLASSIFICATION_UNREVIEWED");var value=s.memberships().get(key(c));require(value!=null,"INTEGRATED_CLASSIFICATION_UNREVIEWED");return value;
  }
 }
 private IntegratedAuthority(){}
 static String key(RealFeedParser.Candidate c)throws Exception{return ManualXmlInput.hash(RealPreview.format(c.sourceId(),RealFeedParser.Preview.forIdentity(c)).getBytes(StandardCharsets.UTF_8));}
 static Context load(boolean demo,String source,Action action)throws Exception{
  RealSourceCatalog.require(source);Instant now=Instant.now();Map<String,Scope> scopes=new LinkedHashMap<>();
  if(demo){for(var s:RealSourceCatalog.all())scopes.put(s.id(),demoScope(s.id(),now));}
  else {
   // Before opening any input, review file, DB or web server.
   require(IntegratedPins.ACTUAL.containsKey(source),"INTEGRATED_SOURCE_NOT_APPROVED");
   for(var e:IntegratedPins.ACTUAL.entrySet()){
    try{scopes.put(e.getKey(),actualScope(e.getKey(),e.getValue(),now));HELD_SOURCES.remove(e.getKey());}
    catch(IllegalStateException|IllegalArgumentException|java.time.DateTimeException problem){
     if(e.getKey().equals(source))throw problem;
     HELD_SOURCES.put(e.getKey(),"SCOPE_UNAVAILABLE_DENY_ALL");
    }
   }
  }
  require(scopes.get(source).actions().contains(action),"INTEGRATED_ACTION_NOT_APPROVED");return new Context(demo,source,scopes);
 }
 private static Scope actualScope(String id,String pin,Instant now)throws Exception{
  Path dir=ManualXmlInput.directory("integrated-review");byte[] bytes=ManualXmlInput.bounded(dir.resolve(id+".scope.tsv"),8192);require(ManualXmlInput.hash(bytes).equals(pin),"INTEGRATED_SCOPE_HASH_MISMATCH");
  String[] lines=new String(bytes,StandardCharsets.UTF_8).split("\n",-1);require(lines.length==3&&lines[0].equals("D059-MANUAL-V1")&&lines[2].isEmpty(),"INTEGRATED_SCOPE_FORMAT");
  String[] f=lines[1].split("\t",-1);require(f.length==11&&id.equals(f[0]),"INTEGRATED_SCOPE_FORMAT");
  Receipt r=new Receipt(f[0],f[1],Instant.parse(f[2]),f[3],f[4]);require(r.kind().equals("MANUAL_BROWSER")&&!r.obtained().isAfter(now)&&Instant.parse(f[7]).isAfter(now),"INTEGRATED_SCOPE_TIME");
  require(field(f[9],200)&&field(f[10],200)&&!f[9].contains("UNREVIEWED")&&!f[10].contains("UNREVIEWED"),"INTEGRATED_CONDITIONS_UNCONFIRMED");
  Set<Action> actions=EnumSet.noneOf(Action.class);for(String a:f[8].split(",",-1))require(actions.add(Action.valueOf(a)),"INTEGRATED_SCOPE_FORMAT");
  var authority=RealAuthority.parsePinned(ManualXmlInput.bounded(dir.resolve(id+".authority.tsv"),RealAuthority.MAX_BYTES),f[5],now);
  for(var reg:RealSourceCatalog.all())if(!reg.id().equals(id)){var rule=RealAuthority.current(authority,reg.id(),now);require(rule.fetch()!=RealAuthority.Decision.ALLOW&&rule.store()!=RealAuthority.Decision.ALLOW&&rule.serve()!=RealAuthority.Decision.ALLOW&&!rule.selectable(),"INTEGRATED_CROSS_SOURCE_PERMISSION");}
  require(authority.items().values().stream().allMatch(a->id.equals(a.item().sourceId()))&&authority.previews().keySet().stream().allMatch(id::equals),"INTEGRATED_CROSS_SOURCE_PERMISSION");
  byte[] classification=ManualXmlInput.bounded(dir.resolve(id+".classification.tsv"),65536);require(ManualXmlInput.hash(classification).equals(f[6]),"INTEGRATED_CLASSIFICATION_HASH");
  Map<String,Set<String>> memberships=new HashMap<>();String[] cl=new String(classification,StandardCharsets.UTF_8).split("\n",-1);require(cl[0].equals("D059-CLASSIFICATION-V1"),"INTEGRATED_CLASSIFICATION_FORMAT");
  for(int i=1;i<cl.length;i++){if(i==cl.length-1&&cl[i].isEmpty())continue;String[] row=cl[i].split("\t",-1);require(row.length==3&&row[0].matches("[a-f0-9]{64}")&&field(row[2],200),"INTEGRATED_CLASSIFICATION_FORMAT");Set<String> genres=row[1].equals("-")?Set.of():Set.copyOf(List.of(row[1].split(",",-1)));require(IntegratedExploration.genreIds().containsAll(genres)&&memberships.putIfAbsent(row[0],genres)==null,"INTEGRATED_CLASSIFICATION_FORMAT");}
  return new Scope(r,pin,actions,authority,memberships);
 }
 static byte[] sample(String id)throws Exception{
  if(id.equals("SRC-01"))return ManualXmlInput.sample(false);
  var source=RealSourceCatalog.require(id);String host=source.candidateOriginalHosts().iterator().next();String path=id.equals("SRC-03")?"/rnavi/manual-demo/":"/manual-demo/";
  if(id.equals("SRC-03"))return ("<?xml version=\"1.0\" encoding=\"UTF-8\"?><rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\" xmlns=\"http://purl.org/rss/1.0/\"><channel rdf:about=\"https://ndlsearch.ndl.go.jp/rss/ndls/rnavi-article.xml\"><items><rdf:Seq><rdf:li rdf:resource=\"D059-SRC-03\"/></rdf:Seq></items></channel><item rdf:about=\"D059-SRC-03\"><title>SELF AUTHORED exploration SRC-03</title><link>https://ndlsearch.ndl.go.jp/rnavi/manual-demo/001</link></item></rdf:RDF>").getBytes(StandardCharsets.UTF_8);
  String xml="<?xml version=\"1.0\" encoding=\"UTF-8\"?><rss version=\"2.0\"><channel><title>SELF AUTHORED D059</title><item><guid>D059-"+id+"</guid><title>SELF AUTHORED exploration "+id+"</title><link>https://"+host+path+"001</link></item></channel></rss>";return xml.getBytes(StandardCharsets.UTF_8);
 }
 static void prepareDemo()throws Exception{
  Path d=ManualXmlInput.root().resolve("integrated-demo-input");Files.createDirectory(d);
  for(var s:RealSourceCatalog.all()){byte[] b=sample(s.id());Files.write(d.resolve(s.id()+".xml"),b,StandardOpenOption.CREATE_NEW);Files.writeString(d.resolve(s.id()+".receipt.tsv"),Instant.now()+"\n"+ManualXmlInput.hash(b)+"\n",StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);}
 }
 private static Scope demoScope(String id,Instant now)throws Exception{
  RealAuthority.fresh(DEMO_CHECKED,DEMO_UNTIL,now);String[] receipt=new String(ManualXmlInput.bounded(ManualXmlInput.directory("integrated-demo-input").resolve(id+".receipt.tsv"),4096),StandardCharsets.UTF_8).split("\n",-1);
  require(receipt.length==3&&receipt[2].isEmpty()&&receipt[1].equals(ManualXmlInput.hash(sample(id))),"INTEGRATED_DEMO_RECEIPT");
  Receipt r=new Receipt(id,RealSourceCatalog.require(id).feed().toString(),Instant.parse(receipt[0]),receipt[1],"SELF_AUTHORED");require(!r.obtained().isAfter(now),"INTEGRATED_SCOPE_TIME");
  var policy=new Policy("d059-self-authored-v1","SELF_AUTHORED_NOT_PROVIDER_REVIEW",DEMO_CHECKED);Map<String,RealAuthority.SourceRule> ss=new HashMap<>();
  for(var s:RealSourceCatalog.all()){var decision=s.id().equals(id)?RealAuthority.Decision.ALLOW:RealAuthority.Decision.UNREVIEWED;ss.put(s.id(),new RealAuthority.SourceRule(s.id(),policy,DEMO_UNTIL,decision,decision,decision,s.id().equals(id)));}
  Map<RealAuthority.Key,RealAuthority.ItemRule> aa=new HashMap<>();Map<String,Set<String>> memberships=new HashMap<>();
  for(var c:RealFeedParser.parse(id,sample(id)).candidates()){
   for(var use:RealAuthority.Use.values()){var rule=new RealAuthority.ItemRule(use,c,policy.version(),"SELF_AUTHORED_EXACT_ITEM",DEMO_CHECKED,DEMO_UNTIL,RealAuthority.Decision.ALLOW);aa.put(new RealAuthority.Key(use,c),rule);}
   Set<String> gs=id.equals("SRC-01")?(c.externalId().endsWith("001")?Set.of("architecture"):Set.of("garden")):id.equals("SRC-02")?Set.of("urban","public-space"):Set.of("heritage");memberships.put(key(c),gs);
  }
  var pp=new RealAuthority.PreviewRule(id,policy.version(),"SELF_AUTHORED_PRIVATE_PREVIEW",DEMO_CHECKED,DEMO_UNTIL,RealAuthority.Decision.ALLOW);
  return new Scope(r,"SELF_AUTHORED:"+r.hash()+":"+r.obtained(),EnumSet.allOf(Action.class),new RealAuthority.Bundle(ss,aa,Map.of(id,pp)),memberships);
 }
}
