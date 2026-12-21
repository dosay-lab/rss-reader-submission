package fixture;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;

/** Deterministic offline safety and persistence tests, never makes network requests. */
public final class LiveD066Test {
 static int checks;
 static void ok(boolean v,String label){if(!v)throw new AssertionError("D066_"+label);checks++;System.out.println("D066_PASS "+label);}
 static byte[] rss(String url,String title){return ("<?xml version='1.0'?><rss version='2.0'><channel><title>test</title><item><title>"+title+"</title><guid>guid-1</guid><link>"+url+"</link><pubDate>Mon, 14 Dec 2026 06:00:00 GMT</pubDate></item></channel></rss>").getBytes(StandardCharsets.UTF_8);}
 static byte[] rdf(String first,String second){return ("<?xml version='1.0'?><rdf:RDF xmlns:rdf='http://www.w3.org/1999/02/22-rdf-syntax-ns#' xmlns='http://purl.org/rss/1.0/' xmlns:dc='http://purl.org/dc/elements/1.1/'><channel><items><rdf:Seq><rdf:li rdf:resource='id-a'/><rdf:li rdf:resource='id-b'/></rdf:Seq></items></channel><item rdf:about='id-a'><title>A</title><link>"+first+"</link><dc:date>2026-12-15T00:00:00Z</dc:date></item><item rdf:about='id-b'><title>B</title><link>"+second+"</link><dc:date>2026-12-15T00:00:00Z</dc:date></item></rdf:RDF>").getBytes(StandardCharsets.UTF_8);}
 public static void main(String[] args)throws Exception{
  if(args.length!=1)throw new IllegalArgumentException("temp directory required");Path root=Path.of(args[0]);Files.createDirectories(root);
  var a=LiveFeedReader.read("SRC-01",u->rss("https://www.digital.go.jp/news/example","A"));ok(a.accepted().size()==1&&a.held()==0,"RSS2_SAFE_LINK");
  var n=LiveFeedReader.read("SRC-03",u->rss("https://ndlsearch.ndl.go.jp/rnavi/general/sample","NDL"));ok(n.accepted().size()==1,"NDL_SAFE_LINK");
  var blocked=LiveFeedReader.read("SRC-01",u->rss("http://www.digital.go.jp/news/example","HTTP"));ok(blocked.accepted().isEmpty()&&blocked.held()==1,"HTTP_LINK_HELD");
  var mapped=LiveFeedReader.read("SRC-02",u->rdf("http://www.mlit.go.jp/pressrelease/a.html","https://www.mlit.go.jp/pressrelease/b.html"));ok(mapped.accepted().size()==1&&mapped.held()==1,"SRC02_HTTP_HELD_HTTPS_ALLOWED");
  var duplicate=LiveFeedReader.read("SRC-01",u->("<rss version='2.0'><channel><item><guid>x</guid><title>A</title><link>https://www.digital.go.jp/news/a</link></item><item><guid>x</guid><title>B</title><link>https://www.digital.go.jp/news/b</link></item></channel></rss>").getBytes(StandardCharsets.UTF_8));ok(duplicate.accepted().isEmpty()&&duplicate.held()==2,"GUID_CONFLICT_HELD");
  boolean rejected=false;try{LiveFeedReader.read("SRC-01",u->("<!DOCTYPE rss [<!ENTITY a SYSTEM 'file:///etc/passwd'>]><rss version='2.0'><channel/></rss>").getBytes(StandardCharsets.UTF_8));}catch(Exception e){rejected=true;}ok(rejected,"XML_EXTERNAL_ENTITY_REJECTED");
  rejected=false;try{LiveFeedReader.read("SRC-01",u->new byte[SafeXml.LIMIT+1]);}catch(Exception e){rejected=true;}ok(rejected,"XML_OVER_LIMIT_REJECTED");
  rejected=false;try{LiveFeedReader.read("SRC-01",u->rss("https://127.0.0.1/private","A"));}catch(Exception ignored){}var local=LiveFeedReader.read("SRC-01",u->rss("https://127.0.0.1/private","A"));ok(local.accepted().isEmpty(),"SOURCE_HOST_PINNED");
  ok(!RealHttpTransport.publicAddress(new RealHttpTransport.Address(new byte[]{127,0,0,1}))&&RealHttpTransport.publicAddress(new RealHttpTransport.Address(new byte[]{8,8,8,8})),"IP_SSRF_GUARD");
  try(var store=new LiveMetadataStore(root,true)){store.commit("SRC-01",a);store.commit("SRC-02",mapped);store.commit("SRC-03",n);var snap=store.snapshot();ok(snap.rows().size()==3,"H2_COMMIT_3_SOURCES");store.failed("SRC-01","DNS_UNAVAILABLE");ok(store.snapshot().rows().size()==3,"H2_FAILED_FETCH_PRESERVES_ROWS");}
  try(var reopened=new LiveMetadataStore(root,false)){var snap=reopened.snapshot();ok(snap.rows().size()==3&&snap.rows().stream().map(LiveMetadataStore.Row::source).distinct().count()==3,"H2_PERSISTENT_REOPEN");ok(snap.states().get("SRC-01").outcome().equals("DNS_UNAVAILABLE"),"H2_STATUS_PERSISTENT");}
  System.out.println("D066_OFFLINE_PASS "+checks+" checks; real Internet not tested");
 }
}
