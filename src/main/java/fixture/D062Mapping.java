package fixture;
import java.net.URI;
import java.nio.*;
import java.nio.charset.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import static fixture.RealStoreModel.require;

/** No scheme replacement, redirect following, DNS or HTTP requests. Exact, privately pinned map only. */
final class D062Mapping {
 record Entry(RealFeedParser.Candidate raw,String https,String evidence,Instant checked,String reason){}
 record Decision(List<RealFeedParser.Candidate> mapped,Map<String,String> held,List<Entry> entries){Decision{mapped=List.copyOf(mapped);held=Map.copyOf(held);entries=List.copyOf(entries);}}
 private D062Mapping(){}
 static void checkRawOriginal(String text){
  require(text!=null&&text.length()<=500&&text.chars().allMatch(c->c>32&&c<127&&c!='\\'),"D062_RAW_URL_REJECTED");
  URI u=URI.create(text);String lower=text.toLowerCase(Locale.ROOT);
  require("http".equals(u.getScheme())&&"www.mlit.go.jp".equals(u.getRawAuthority())&&u.getRawUserInfo()==null&&u.getPort()==-1&&u.getRawQuery()==null&&u.getRawFragment()==null&&u.getRawPath()!=null&&u.getRawPath().startsWith("/report/press/")&&u.normalize().equals(u)&&!lower.matches(".*%(0[0-9a-f]|1[0-9a-f]|7f|5c|2f|2e).*"),"D062_RAW_URL_REJECTED");
 }
 static void verifyBytes(byte[] xml,byte[] map,String xmlPin,String mapPin)throws Exception{
  require(xmlPin!=null&&mapPin!=null&&ManualXmlInput.hash(xml).equals(xmlPin)&&ManualXmlInput.hash(map).equals(mapPin),"D062_PIN_MISMATCH");
 }
 static byte[] table()throws Exception{
  require(D062Pins.XML!=null&&D062Pins.MAP!=null,"D062_MAP_NOT_CONFIGURED");requireApproval(D062Pins.MAP,D062Pins.MAP_APPROVAL);
  byte[] bytes=ManualXmlInput.bounded(ManualXmlInput.directory("integrated-review").resolve("SRC-02.https-map.tsv"),65536);require(ManualXmlInput.hash(bytes).equals(D062Pins.MAP),"D062_MAP_HASH_MISMATCH");return bytes;
 }
 static void requireApproval(String proposal,String approval){require(proposal!=null&&approval!=null&&proposal.matches("[a-f0-9]{64}")&&proposal.equals(approval),"D062_MAP_APPROVAL_PENDING");}
 static List<Entry> entries(byte[] bytes)throws Exception{
  String[] lines=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString().split("\n",-1);
  require(lines.length==27&&lines[0].equals("D062-EXACT-HTTPS-V1")&&lines[1].equals("24")&&lines[26].isEmpty(),"D062_MAP_SHAPE");
  List<Entry> result=new ArrayList<>();Set<String> identities=new HashSet<>();
  for(int i=0;i<24;i++){
   String[] f=lines[i+2].split("\t",-1);require(f.length==12&&f[0].equals(Integer.toString(i+1)),"D062_MAP_SHAPE");
   String guid=D061Selection.decoded(f[1]),title=Charset.forName("Shift_JIS").newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(Base64.getDecoder().decode(f[2]))).toString(),original=D061Selection.decoded(f[3]);checkRawOriginal(original);
   require(identities.add(guid)&&RealStoreModel.field(guid,200)&&RealStoreModel.field(title,500),"D062_MAP_IDENTITY");
   var raw=new RealFeedParser.Candidate("SRC-02",guid,title,URI.create(original),f[4].equals("-")?null:OffsetDateTime.parse(f[4]).toInstant());
   String https=null,evidence=f[7].equals("-")?null:D061Selection.decoded(f[7]);Instant checked=Instant.parse(f[8]);
   require(!checked.isAfter(Instant.now())&&RealStoreModel.field(f[9],200),"D062_MAP_EVIDENCE");
   if(evidence!=null)RealSourceCatalog.candidateOriginal(RealSourceCatalog.require("SRC-02"),evidence);
   if(f[6].equals("VERIFIED")){
    https=RealSourceCatalog.candidateOriginal(RealSourceCatalog.require("SRC-02"),D061Selection.decoded(f[5])).toASCIIString();
    require(https.equals(evidence)&&f[9].equals("D062_HTTPS_PAGE_TITLE_AND_LOCAL_DATE_MATCH"),"D062_MAP_EVIDENCE");
   }else require(f[6].equals("HOLD")&&f[5].equals("-")&&f[9].equals("D062_HTTPS_IDENTITY_NOT_CONFIRMED"),"D062_MAP_EVIDENCE");
   require(Set.of("ALLOW_MINIMUM_METADATA","HOLD_RIGHTS").contains(f[10])&&(!f[10].equals("ALLOW_MINIMUM_METADATA")||https!=null),"D062_MAP_RIGHTS");
   result.add(new Entry(raw,https,evidence,checked,f[9]));
  }return List.copyOf(result);
 }
 static Decision match(List<RealFeedParser.Candidate> rows,byte[] table)throws Exception{
  var entries=entries(table);require(rows.size()==entries.size(),"D062_ALL_CANDIDATES_MISMATCH");var mapped=new ArrayList<RealFeedParser.Candidate>();var held=new LinkedHashMap<String,String>();
  for(int i=0;i<rows.size();i++){
   var e=entries.get(i);require(rows.get(i).equals(e.raw()),"D062_ALL_CANDIDATES_MISMATCH");
   if(e.https()==null)require(held.put(IntegratedAuthority.key(e.raw()),e.reason())==null,"D062_MAP_IDENTITY");
   else mapped.add(new RealFeedParser.Candidate("SRC-02",e.raw().externalId(),e.raw().title(),URI.create(e.https()),e.raw().publishedAt()));
  }require(!mapped.isEmpty(),"D062_NO_VERIFIED_MAPPING");return new Decision(mapped,held,entries);
 }
 static RealFeedParser.Preview parse(IntegratedAuthority.Context context,byte[] xml)throws Exception{
  var table=table();verifyBytes(xml,table,D062Pins.XML,D062Pins.MAP);
  return RealFeedParser.parseMappedSrc02(xml,rows->{try{return match(rows,table).mapped();}catch(Exception e){throw new IllegalStateException("D062_MAPPING_REJECTED",e);}});
 }
 static IntegratedStore.Selection audit(IntegratedAuthority.Context context,byte[] xml,IntegratedStore.Selection selected)throws Exception{
  var table=table();verifyBytes(xml,table,D062Pins.XML,D062Pins.MAP);List<Decision> checked=new ArrayList<>();
  RealFeedParser.parseMappedSrc02(xml,rows->{try{var d=match(rows,table);checked.add(d);return d.mapped();}catch(Exception e){throw new IllegalStateException("D062_MAPPING_REJECTED",e);}});
  var all=new LinkedHashMap<>(checked.getFirst().held());for(var e:selected.excluded().entrySet())require(all.putIfAbsent(e.getKey(),e.getValue())==null,"D062_AUDIT_MISMATCH");
  return new IntegratedStore.Selection(selected.accepted(),all,24);
 }
 static Entry mapping(RealStoreModel.Article a)throws Exception{
  require(a.source().equals("SRC-02"),"D062_WRONG_SOURCE");
  for(var e:entries(table()))if(e.https()!=null&&a.guid().equals(e.raw().externalId())&&a.title().equals(e.raw().title())&&Objects.equals(a.published(),e.raw().publishedAt())&&a.url().equals(e.https()))return e;
  throw new IllegalStateException("D062_STORED_MAPPING_UNVERIFIED");
 }
 static void record(Connection c,RealStoreModel.Article a)throws Exception{
  var e=mapping(a);RealJdbcStore.execute(c,"MERGE INTO manual_url_mapping KEY(article_id) VALUES(?,?,?,?,?,?,?)",a.id(),e.raw().original().toASCIIString(),e.https(),D062Pins.XML,D062Pins.MAP,e.evidence(),e.checked());verifyStored(c,a);
 }
 static void verifyStored(Connection c,RealStoreModel.Article a)throws Exception{
  var e=mapping(a);try(var st=c.prepareStatement("SELECT original_url,mapped_url,input_sha,map_sha,evidence_url,checked_at FROM manual_url_mapping WHERE article_id=?")){
   st.setQueryTimeout(2);st.setLong(1,a.id());try(var rs=st.executeQuery()){require(rs.next()&&rs.getString(1).equals(e.raw().original().toASCIIString())&&rs.getString(2).equals(e.https())&&rs.getString(3).equals(D062Pins.XML)&&rs.getString(4).equals(D062Pins.MAP)&&rs.getString(5).equals(e.evidence())&&rs.getObject(6,OffsetDateTime.class).toInstant().equals(e.checked())&&!rs.next(),"D062_STORED_MAPPING_UNVERIFIED");}
  }
 }
}
