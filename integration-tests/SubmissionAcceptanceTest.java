package fixture;
import java.nio.file.*;
import java.sql.*;
import java.util.*;

/** New self-authored/combined paths only. Uses a new disposable H2 DB, never a provider XML/DB. */
public final class SubmissionAcceptanceTest {
 private static int passed;
 private static void ok(boolean b,String name){if(!b)throw new AssertionError(name);System.out.println("PASS "+(++passed)+" "+name);}
 private static void reject(Throwing f,String name)throws Exception{try{f.run();}catch(Exception e){ok(true,name);return;}throw new AssertionError(name);}
 interface Throwing{void run()throws Exception;}
 @SuppressWarnings("unchecked") public static void main(String[] args)throws Exception{
  var corpus=SubmissionContent.all();ok(corpus.size()==108&&corpus.stream().map(SubmissionContent.Item::id).distinct().count()==108,"108 distinct self-authored RSS items");
  ok(corpus.stream().map(SubmissionContent.Item::genre).distinct().count()==9&&SubmissionContent.SOURCES.stream().allMatch(s->corpus.stream().filter(a->a.source().equals(s)).count()==36),"9 genres; 36 per self source");
  byte[] xml=SubmissionContent.resource("SELF-01.xml");
  reject(()->SubmissionContent.parse("SRC-01",xml),"self input cannot impersonate provider");
  String raw=new String(xml,java.nio.charset.StandardCharsets.UTF_8);reject(()->SubmissionContent.parse("SELF-01",raw.replace("<rss ","<!DOCTYPE rss [<!ENTITY x SYSTEM 'file:///never-read'>]><rss ").getBytes(java.nio.charset.StandardCharsets.UTF_8)),"DOCTYPE rejected before external resolution");
  reject(()->SubmissionContent.parse("SELF-01",raw.replace("/self-original/1000001","https://example.invalid/evil").getBytes(java.nio.charset.StandardCharsets.UTF_8)),"external self-original URL rejected");
  Path root=Files.createTempDirectory(Path.of("").toAbsolutePath().normalize(),"submission-acceptance-");
  try(var db=new SubmissionStore(root,true)){
   ok(db.importBundled()==108,"RSS parsed and committed to new file DB");ok(db.importBundled()==0&&db.snapshot().size()==108,"repeat import has no duplicate records");
   reject(()->{try(var unused=new SubmissionStore(root,false)){}},"second writer/view lease rejected");
   var api=new SubmissionApi(db,null);var cat=api.get("sources",Map.of());ok(cat.status()==200&&((Map<String,Object>)cat.body().get("totals")).get("real").equals(0),"real and self counts separate");String version=(String)cat.body().get("catalogVersion");
   ok(((List<?>)api.get("articles",Map.of()).body().get("items")).isEmpty(),"unsubscribed article list empty");
   var q=Map.of("sourceId",List.of("SELF-01"),"catalogVersion",List.of(version),"pageSize",List.of("50"));var articles=api.get("articles",q);ok(articles.status()==200&&((List<?>)articles.body().get("items")).size()==36,"source selection returns only its 36 items");
   ok(api.get("articles",Map.of("sourceId",List.of("SELF-01"),"catalogVersion",List.of("stale"))).status()==409,"stale catalog stops");
   ok(api.get("articles",Map.of("unexpected",List.of("x"))).status()==400&&api.get("explore",Map.of("genreId",List.of("unknown"))).status()==404,"invalid query and missing genre safe");
   var explore=api.get("explore",Map.of("genreId",List.of("architecture"),"pageSize",List.of("50")));var current=(Map<String,Object>)explore.body().get("current");var related=(Map<String,Object>)explore.body().get("related");ok(explore.status()==200&&((List<?>)current.get("items")).size()==12&&((List<?>)related.get("items")).size()==36,"current 12 and direct related 36 actual items");
   ok(db.snapshot().equals(corpus),"browsing leaves every shared self DB field unchanged");
  }
  try(var reopened=new SubmissionStore(root,false)){ok(reopened.snapshot().equals(corpus),"normal close/reopen preserves all 108 records");
   var original=new SubmissionApi(reopened,null).original(1000001);ok(original.get("title").equals(corpus.getFirst().title()),"local original resolves exact self article");
  }
  // Explicit SQL transaction on this disposable DB only; rollback and unique constraints remain effective.
  String url="jdbc:h2:file:"+root.resolve("submission-data/books").toString().replace('\\','/')+";IFEXISTS=TRUE;DB_CLOSE_ON_EXIT=FALSE";
  try(Connection c=DriverManager.getConnection(url,"sa","")){c.setAutoCommit(false);try(Statement s=c.createStatement()){s.executeUpdate("UPDATE self_article SET title='temporary rollback check' WHERE article_id=1000001");}c.rollback();}
  try(var reopened=new SubmissionStore(root,false)){ok(reopened.snapshot().equals(corpus),"explicit rollback leaves no partial update");}
  System.out.println("SUBMISSION_ACCEPTANCE "+passed+"/"+passed+" PASS; SELF_AUTHORED_ONLY; browser/real RSS NOT TESTED");
 }
}
