package fixture;
import java.net.URI;
import java.nio.charset.*;
import java.time.Instant;
import java.util.*;
/** Synthetic map/encoding/RDF/safety regressions. No private files or external HTTP. */
public final class D062MappingTest {
 static int count;interface Check{void run()throws Exception;}
 static void ok(boolean b){if(!b)throw new AssertionError();}
 static void test(String name,Check c)throws Exception{c.run();count++;System.out.println(name+" PASS synthetic=true externalCalls=0");}
 static List<RealFeedParser.Candidate> rows(){var r=new ArrayList<RealFeedParser.Candidate>();for(int i=1;i<=24;i++){String u="http://www.mlit.go.jp/report/press/test-"+i+".html";r.add(new RealFeedParser.Candidate("SRC-02",u,i==1?"Wave \u301c":"Title "+i,URI.create(u),Instant.EPOCH));}return r;}
 static String b(String s){return Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8));}
 static byte[] plan(List<RealFeedParser.Candidate> rows,boolean duplicateTarget){
  var out=new StringBuilder("D062-EXACT-HTTPS-V1\n24\n");int i=0;
  for(var c:rows){
   i++;boolean held=i==11||i==20;String target="https://www.mlit.go.jp/report/press/verified-"+(duplicateTarget&&i==2?1:i)+".html";
   String encodedTitle=Base64.getEncoder().encodeToString(c.title().getBytes(Charset.forName("Shift_JIS")));
   String[] fields={Integer.toString(i),b(c.externalId()),encodedTitle,b(c.original().toString()),c.publishedAt().toString(),held?"-":b(target),held?"HOLD":"VERIFIED",held?"-":b(target),Instant.EPOCH.toString(),held?"D062_HTTPS_IDENTITY_NOT_CONFIRMED":"D062_HTTPS_PAGE_TITLE_AND_LOCAL_DATE_MATCH","HOLD_RIGHTS","-"};
   out.append(String.join("\t",fields)).append('\n');
  }return out.toString().getBytes(StandardCharsets.UTF_8);
 }
 static byte[] xml(List<RealFeedParser.Candidate> rows,boolean repeatedRef){var out=new StringBuilder("<?xml version=\"1.0\" encoding=\"Shift_JIS\"?><rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\" xmlns=\"http://purl.org/rss/1.0/\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><channel rdf:about=\"http://www.mlit.go.jp/pressrelease.rdf\"><items><rdf:Seq>");int i=0;for(var c:rows){i++;out.append("<rdf:li rdf:resource=\"").append(repeatedRef&&i==2?rows.getFirst().externalId():c.externalId()).append("\"/>");}out.append("</rdf:Seq></items></channel>");for(var c:rows)out.append("<item rdf:about=\"").append(c.externalId()).append("\"><title>").append(c.title()).append("</title><link>").append(c.original()).append("</link><dc:date>1970-01-01T00:00:00Z</dc:date></item>");return out.append("</rdf:RDF>").toString().getBytes(Charset.forName("Shift_JIS"));}
 static List<RealFeedParser.Candidate> mapped(List<RealFeedParser.Candidate> r,byte[] p){try{return D062Mapping.match(r,p).mapped();}catch(Exception e){throw new IllegalStateException(e);}}
 public static void main(String[] args)throws Exception{
  var rows=rows();var plan=plan(rows,false);var xml=xml(rows,false);
  test("D062-01 explicit 22 mapped/2 held raw original unchanged",()->{var d=D062Mapping.match(rows,plan);ok(d.mapped().size()==22&&d.held().size()==2&&rows.getFirst().original().getScheme().equals("http")&&d.mapped().getFirst().externalId().equals(rows.getFirst().externalId()));});
  test("D062-02 changed identity stops full-table match",()->{var copy=new ArrayList<>(rows);var c=copy.getLast();copy.set(23,new RealFeedParser.Candidate(c.sourceId(),c.externalId(),"Changed",c.original(),c.publishedAt()));try{D062Mapping.match(copy,plan);throw new AssertionError();}catch(IllegalStateException expected){ok(expected.getMessage().equals("D062_ALL_CANDIDATES_MISMATCH"));}});
  test("D062-03 HTTP target refused",()->{String text=new String(plan,StandardCharsets.UTF_8);String target="https://www.mlit.go.jp/report/press/verified-1.html";text=text.replace(b(target),b("http://www.mlit.go.jp/report/press/verified-1.html"));try{D062Mapping.match(rows,text.getBytes(StandardCharsets.UTF_8));throw new AssertionError();}catch(IllegalArgumentException expected){}});
  test("D062-04 foreign host refused",()->{String text=new String(plan,StandardCharsets.UTF_8).replace(b("https://www.mlit.go.jp/report/press/verified-1.html"),b("https://example.invalid/verified-1.html"));try{D062Mapping.match(rows,text.getBytes(StandardCharsets.UTF_8));throw new AssertionError();}catch(IllegalArgumentException expected){}});
  test("D062-05 declared Shift_JIS wave dash and pinned map",()->{var result=RealFeedParser.parseMappedSrc02(xml,r->mapped(r,plan));ok(result.candidates().size()==22&&result.candidates().getFirst().title().equals("Wave \u301c"));try{RealFeedParser.parse("SRC-02",xml);throw new AssertionError();}catch(IllegalArgumentException expected){ok(expected.getMessage().equals("ORIGINAL_UNREVIEWED"));}});
  test("D062-06 RDF duplicate reference still refused",()->{try{RealFeedParser.parseMappedSrc02(xml(rows,true),r->mapped(r,plan));throw new AssertionError();}catch(IllegalArgumentException expected){ok(expected.getMessage().equals("RDF_SEQUENCE_MISMATCH"));}});
  test("D062-07 input and map tamper fail pins",()->{D062Mapping.verifyBytes(xml,plan,ManualXmlInput.hash(xml),ManualXmlInput.hash(plan));byte[] changed=plan.clone();changed[0]^=1;try{D062Mapping.verifyBytes(xml,changed,ManualXmlInput.hash(xml),ManualXmlInput.hash(plan));throw new AssertionError();}catch(IllegalStateException expected){ok(expected.getMessage().equals("D062_PIN_MISMATCH"));}});
  test("D062-08 mapped URL uniqueness still enforced",()->{var duplicate=plan(rows,true);try{RealFeedParser.parseMappedSrc02(xml,r->mapped(r,duplicate));throw new AssertionError();}catch(IllegalArgumentException expected){ok(expected.getMessage().equals("URL_REVIEW_REQUIRED"));}});
  test("D062-09 proposal is not owner approval",()->{String hash=ManualXmlInput.hash(xml);for(String approval:new String[]{null,"0".repeat(64)})try{D062Mapping.requireApproval(hash,approval);throw new AssertionError();}catch(IllegalStateException expected){ok(expected.getMessage().equals("D062_MAP_APPROVAL_PENDING"));}D062Mapping.requireApproval(hash,hash);});
  System.out.println("D062_MAPPING="+count+"/9 PASS; actual RSS/HTTP/browser NOT RUN");
 }
}
