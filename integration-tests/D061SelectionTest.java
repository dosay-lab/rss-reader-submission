package fixture;
import java.util.*;
import java.time.Instant;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/** Synthetic D-061 impact only, never reads the private plan or real XML. */
public final class D061SelectionTest {
 static int count;
 interface Check{void run()throws Exception;}
 static void test(String name,Check c)throws Exception{c.run();count++;System.out.println(name+" PASS synthetic=true");}
 static void ok(boolean b){if(!b)throw new AssertionError();}
 static final Set<Integer> EX=Set.of(2,3,4,5,6,7,8,17,20,24,30,31,32,34);
 static List<RealFeedParser.Candidate> rows(){var rows=new ArrayList<RealFeedParser.Candidate>();for(int i=1;i<=36;i++)rows.add(new RealFeedParser.Candidate("SRC-01","ID-"+i,"Title "+i,URI.create("https://www.digital.go.jp/d061/"+(EX.contains(i)?1:i)),Instant.EPOCH));return rows;}
 static String b(String s){return Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8));}
 static byte[] plan(List<RealFeedParser.Candidate> rows){var s=new StringBuilder("D061-EXACT-SELECTION-V1\n36\t14\n");int i=0;for(var c:rows){i++;String action=EX.contains(i)?"EXCLUDE":"KEEP_FOR_REVIEW";String reason=EX.contains(i)?(i==20||i==34?"D061_VIDEO_NOTICE_OUT_OF_SCOPE":"D061_SHARED_PROCUREMENT_INDEX_OUT_OF_SCOPE"):"ITEM_RIGHTS_REVIEW_REQUIRED";s.append(i).append('\t').append(b(c.externalId())).append('\t').append(b(c.title())).append('\t').append(b(c.original().toString())).append('\t').append(c.publishedAt()).append('\t').append(action).append('\t').append(reason).append('\n');}return s.toString().getBytes(StandardCharsets.UTF_8);}
 static byte[] xml(List<RealFeedParser.Candidate> rows){var s=new StringBuilder("<rss version=\"2.0\"><channel>");for(var c:rows)s.append("<item><guid>").append(c.externalId()).append("</guid><title>").append(c.title()).append("</title><link>").append(c.original()).append("</link><pubDate>Thu, 1 Jan 1970 00:00:00 GMT</pubDate></item>");return s.append("</channel></rss>").toString().getBytes(StandardCharsets.UTF_8);}
 static List<RealFeedParser.Candidate> select(List<RealFeedParser.Candidate> rows,byte[] plan){try{return D061Selection.match(rows,plan).kept();}catch(Exception e){throw new IllegalStateException(e);}}
 public static void main(String[] args)throws Exception{
  var rows=rows();var plan=plan(rows);
  test("D061-01 exact 36/14/22",()->{var d=D061Selection.match(rows,plan);ok(d.total()==36&&d.kept().size()==22&&d.excluded().size()==14);});
  test("D061-02 non-excluded candidate change stops",()->{var changed=new ArrayList<>(rows);var c=changed.getLast();changed.set(35,new RealFeedParser.Candidate(c.sourceId(),c.externalId(),"changed",c.original(),c.publishedAt()));try{D061Selection.match(changed,plan);throw new AssertionError();}catch(IllegalStateException expected){ok(expected.getMessage().equals("D061_ALL_CANDIDATES_MISMATCH"));}});
  test("D061-03 unapproved exclusion change stops",()->{String altered=new String(plan,StandardCharsets.UTF_8).replaceFirst("EXCLUDE","KEEP_FOR_REVIEW");try{D061Selection.match(rows,altered.getBytes(StandardCharsets.UTF_8));throw new AssertionError();}catch(IllegalStateException expected){ok(expected.getMessage().equals("D061_EXCLUSION_MISMATCH"));}});
  test("D061-04 all excluded URLs checked before selection",()->{var changed=new ArrayList<>(rows);var c=changed.get(1);changed.set(1,new RealFeedParser.Candidate(c.sourceId(),c.externalId(),c.title(),URI.create("http://www.digital.go.jp/not-allowed"),c.publishedAt()));boolean[] reached={false};try{RealFeedParser.parseReviewed("SRC-01",xml(changed),all->{reached[0]=true;return select(all,plan);});throw new AssertionError();}catch(IllegalArgumentException expected){ok(!reached[0]);}});
  test("D061-05 raw conflict retained, approved projection parses",()->{try{RealFeedParser.parse("SRC-01",xml(rows));throw new AssertionError();}catch(IllegalArgumentException expected){ok(expected.getMessage().equals("URL_REVIEW_REQUIRED"));}var p=RealFeedParser.parseReviewed("SRC-01",xml(rows),all->select(all,plan));ok(p.candidates().size()==22&&p.exactDuplicates()==0);});
  test("D061-06 remaining URL uniqueness retained",()->{var changed=new ArrayList<>(rows);var c=changed.get(8);changed.set(8,new RealFeedParser.Candidate(c.sourceId(),c.externalId(),c.title(),rows.getFirst().original(),c.publishedAt()));var alteredPlan=plan(changed);try{RealFeedParser.parseReviewed("SRC-01",xml(changed),all->select(all,alteredPlan));throw new AssertionError();}catch(IllegalArgumentException expected){ok(expected.getMessage().equals("URL_REVIEW_REQUIRED"));}});
  System.out.println("D061_SELECTION="+count+"/6 PASS; real data NOT RUN");
 }
}
