package fixture;

import java.io.*;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import static fixture.RealStoreModel.*;

/** Local review input format. A digest proves byte identity, NOT the legal correctness of a review.
 * The independently approved digest is deliberately absent in this delivery. No CLI/HTTP/env override.
 */
final class RealAuthority {
 static final String APPROVED_DIGEST=null;
 static final int MAX_BYTES=1024*1024;
 enum Decision { ALLOW,DENY,UNREVIEWED }
 enum Use { STORE,SERVE }
 record SourceRule(String id,Policy policy,Instant until,Decision fetch,Decision store,Decision serve,boolean selectable){}
 record ItemRule(Use use,RealFeedParser.Candidate item,String version,String reference,Instant checked,Instant until,Decision decision){}
 record Key(Use use,RealFeedParser.Candidate item){}
 record PreviewRule(String source,String version,String reference,Instant checked,Instant until,Decision decision){}
 record Bundle(Map<String,SourceRule> sources,Map<Key,ItemRule> items,Map<String,PreviewRule> previews){
  Bundle{sources=Map.copyOf(sources);items=Map.copyOf(items);previews=Map.copyOf(previews);}
  SourceRule source(String id){return Objects.requireNonNull(sources.get(RealSourceCatalog.require(id).id()),"SOURCE_REVIEW_MISSING");}
  ItemRule item(Use use,RealFeedParser.Candidate c){return items.get(new Key(use,c));}
 }
 private RealAuthority(){}
 static Bundle load(Instant now)throws Exception{
  require(APPROVED_DIGEST!=null,"REVIEW_AUTHORITY_NOT_PINNED");
  Path root=Path.of("").toAbsolutePath().normalize(),dir=root.resolve("real-review"),file=dir.resolve("authority.tsv");
  require(root.toRealPath().equals(root)&&Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS)&&dir.toRealPath().equals(dir)&&Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS),"REVIEW_FILE_UNVERIFIED");
  try(InputStream in=Files.newInputStream(file,StandardOpenOption.READ,LinkOption.NOFOLLOW_LINKS)){
   return parsePinned(in.readNBytes(MAX_BYTES+1),APPROVED_DIGEST,now);
  }
 }
 static String digest(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static Bundle parsePinned(byte[] b,String approved,Instant now)throws Exception{
  require(b!=null&&b.length<=MAX_BYTES&&approved!=null&&approved.matches("[0-9a-f]{64}")&&digest(b).equals(approved),"REVIEW_DIGEST_MISMATCH");
  String data=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString();
  String[] lines=data.split("\n",-1);require(lines.length<=1808&&lines[0].equals("D052-REVIEW-V1"),"REVIEW_FORMAT");
  Map<String,SourceRule> sources=new LinkedHashMap<>();Map<Key,ItemRule> items=new HashMap<>();Map<String,PreviewRule> previews=new HashMap<>();
  for(int i=1;i<lines.length;i++){
   if(i==lines.length-1&&lines[i].isEmpty())continue;
   String[] f=lines[i].split("\t",-1);
   if(f[0].equals("S")){
    require(f.length==10,"REVIEW_FORMAT");RealSourceCatalog.require(f[1]);
    Policy p=new Policy(f[2],f[3],Instant.parse(f[4]));policy(p,now);Instant until=Instant.parse(f[5]);fresh(p.checkedAt(),until,now);
    var s=new SourceRule(f[1],p,until,Decision.valueOf(f[6]),Decision.valueOf(f[7]),Decision.valueOf(f[8]),strictBoolean(f[9]));
    require(!s.selectable()||s.serve()==Decision.ALLOW,"SELECTION_WITHOUT_SERVING");require(sources.putIfAbsent(s.id(),s)==null,"DUPLICATE_SOURCE_REVIEW");
   }else if(f[0].equals("P")){
    require(f.length==7,"REVIEW_FORMAT");RealSourceCatalog.require(f[1]);require(field(f[2],64)&&field(f[3],200),"REVIEW_FIELD");
    var r=new PreviewRule(f[1],f[2],f[3],Instant.parse(f[4]),Instant.parse(f[5]),Decision.valueOf(f[6]));fresh(r.checked(),r.until(),now);
    require(previews.putIfAbsent(r.source(),r)==null,"DUPLICATE_PREVIEW_REVIEW");
   }else if(f[0].equals("A")){
    require(f.length==12,"REVIEW_FORMAT");Use use=Use.valueOf(f[1]);var reg=RealSourceCatalog.require(f[2]);
    require(field(f[3],200)&&field(f[5],500)&&field(f[7],64)&&field(f[8],200),"REVIEW_FIELD");
    var item=new RealFeedParser.Candidate(f[2],f[3],f[5],RealSourceCatalog.candidateOriginal(reg,f[4]),f[6].equals("-")?null:Instant.parse(f[6]));
    var r=new ItemRule(use,item,f[7],f[8],Instant.parse(f[9]),Instant.parse(f[10]),Decision.valueOf(f[11]));fresh(r.checked(),r.until(),now);
    require(items.putIfAbsent(new Key(use,item),r)==null,"DUPLICATE_ARTICLE_REVIEW");
   }else throw new IllegalStateException("REVIEW_FORMAT");
  }
  require(sources.size()==3&&items.size()<=1800,"REVIEW_CATALOG");
  for(var r:items.values()){var s=sources.get(r.item().sourceId());require(s!=null&&r.version().equals(s.policy().version())&&!r.checked().isBefore(s.policy().checkedAt()),"REVIEW_POLICY_CHANGED");}
  for(var r:previews.values()){var s=sources.get(r.source());require(s!=null&&r.version().equals(s.policy().version())&&!r.checked().isBefore(s.policy().checkedAt()),"PREVIEW_POLICY_CHANGED");}
  return new Bundle(sources,items,previews);
 }
 private static boolean strictBoolean(String s){require(Set.of("true","false").contains(s),"REVIEW_BOOLEAN");return s.equals("true");}
 static void fresh(Instant checked,Instant until,Instant now){require(checked!=null&&until!=null&&now!=null&&!checked.isAfter(now)&&until.isAfter(now)&&until.isAfter(checked),"REVIEW_EXPIRED_OR_UNVERIFIED");}
 static SourceRule current(Bundle b,String source,Instant now){var r=b.source(source);policy(r.policy(),now);fresh(r.policy().checkedAt(),r.until(),now);return r;}
 static void requirePreview(Bundle b,String source,Instant now){
  var s=current(b,source,now);var p=b.previews().get(source);
  require(s.fetch()==Decision.ALLOW&&p!=null&&p.decision()==Decision.ALLOW&&p.version().equals(s.policy().version())&&!p.checked().isBefore(s.policy().checkedAt()),"PREVIEW_NOT_APPROVED");
  fresh(p.checked(),p.until(),now);
 }
 static boolean permitted(ItemRule r,SourceRule s,Instant now){if(r==null)return false;fresh(r.checked(),r.until(),now);return r.version().equals(s.policy().version())&&!r.checked().isBefore(s.policy().checkedAt())&&r.decision()==Decision.ALLOW;}
 static RealFeedParser.Candidate candidate(Article a){return new RealFeedParser.Candidate(a.source(),a.guid(),a.title(),URI.create(a.url()),a.published());}
 /** Complete reviewed policy list: missing item is explicitly unreviewed, not an implicit source-wide grant. */
 static Snapshot apply(Snapshot before,Bundle b,Instant now){
  verifyReadShape(before);
  var sources=before.sources().stream().map(s->{var r=current(b,s.id(),now);boolean serve=r.serve()==Decision.ALLOW;return new Source(s.id(),s.name(),r.fetch()==Decision.ALLOW,r.store()==Decision.ALLOW,serve,serve&&r.selectable(),s.state(),s.outcome(),s.attempt(),s.success(),s.complete(),r.policy());}).toList();
  var articles=before.articles().stream().map(a->{var s=current(b,a.source(),now);var r=b.item(Use.SERVE,candidate(a));boolean serve=s.serve()==Decision.ALLOW&&s.policy().equals(a.policy())&&permitted(r,s,now)&&!r.checked().isBefore(a.last());return new Article(a.id(),a.source(),a.guid(),a.url(),a.title(),a.published(),a.first(),a.last(),a.identityState(),serve,a.policy(),a.reviewRef(),a.reviewedAt());}).toList();
  var result=new Snapshot(sources,articles,before.runs());verifyReadShape(result);return result;
 }
 static List<Grant> storageGrants(Bundle b,String source,RealFeedParser.Preview p,Instant started,Instant finished){
  var s=current(b,source,finished);require(s.fetch()==Decision.ALLOW&&s.store()==Decision.ALLOW&&!s.policy().checkedAt().isAfter(started),"SOURCE_STORAGE_DENIED");
  List<Grant> result=new ArrayList<>();for(var c:p.candidates()){
   require(source.equals(c.sourceId()),"ARTICLE_SOURCE_MISMATCH");var r=b.item(Use.STORE,c);require(permitted(r,s,finished),"ARTICLE_STORAGE_UNREVIEWED");result.add(new Grant(c,s.policy(),r.reference(),r.checked()));
  }return List.copyOf(result);
 }
 /** Raw stored flags are an additional restriction; new or revoked review cannot be bypassed by them. */
 static RealReadModel.ReviewSet readReviews(Snapshot snap,Bundle b,Instant now){
  verifyReadShape(snap);
  var sources=snap.sources().stream().map(s->{var r=current(b,s.id(),now);boolean allowed=r.serve()==Decision.ALLOW&&r.policy().equals(s.policy());
   // Do not expose a stale selectable flag if the current rule prohibits new selection.
   if(allowed&&s.servingAllowed())require(!s.selectable()||r.selectable(),"REVIEW_APPLICATION_REQUIRED");
   return new RealReadModel.SourceReview(s,allowed?RealReadModel.Decision.ALLOW:RealReadModel.Decision.DENY,r.policy().checkedAt(),r.until());}).toList();
  var articles=snap.articles().stream().map(a->{var s=current(b,a.source(),now);var r=b.item(Use.SERVE,candidate(a));boolean allowed=s.serve()==Decision.ALLOW&&s.policy().equals(a.policy())&&permitted(r,s,now)&&!r.checked().isBefore(a.last());
   return new RealReadModel.ArticleReview(a,allowed?RealReadModel.Decision.ALLOW:RealReadModel.Decision.UNREVIEWED,r==null?s.policy().checkedAt():r.checked(),r==null?s.until():r.until());}).toList();
  return new RealReadModel.ReviewSet(sources,articles);
 }
}
