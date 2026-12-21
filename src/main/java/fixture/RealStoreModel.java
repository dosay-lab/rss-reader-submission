package fixture;

import java.time.Instant;
import java.util.*;

/** D-052: bounded real-data storage contract. Pure planning/verification, no I/O.
 * Review records are exact input-bound facts, not an authorization mechanism.
 * Only the blocked production entry may eventually obtain them from a trusted review process.
 */
final class RealStoreModel {
 static final int SOURCE_LIMIT=300, TOTAL_LIMIT=900, RUN_LIMIT=100;
 record Policy(String version,String reference,Instant checkedAt) {}
 record Grant(RealFeedParser.Candidate article,Policy sourcePolicy,String reference,Instant checkedAt) {}
 record Batch(String source,RealFeedParser.Preview preview,Policy sourcePolicy,List<Grant> grants,Instant started,Instant finished) {
  Batch { grants=List.copyOf(grants); }
 }
 record Source(String id,String name,boolean inputAllowed,boolean storageAllowed,boolean servingAllowed,
               boolean selectable,String state,String outcome,Instant attempt,Instant success,Instant complete,Policy policy) {}
 record Article(long id,String source,String guid,String url,String title,Instant published,Instant first,Instant last,
                String identityState,boolean servingAllowed,Policy policy,String reviewRef,Instant reviewedAt) {}
 record Run(long id,String source,Instant started,Instant finished,String outcome,int inserted,int updated,int unchanged,String error) {}
 record Snapshot(List<Source> sources,List<Article> articles,List<Run> runs) {
  Snapshot { sources=List.copyOf(sources);articles=List.copyOf(articles);runs=List.copyOf(runs); }
 }
 enum Kind { INSERT, UPDATE }
 record Change(Kind kind,Article value) {}
 record Plan(Snapshot before,Source sourceAfter,List<Change> changes,Run run) { Plan{changes=List.copyOf(changes);} }
 private RealStoreModel(){}
 static void require(boolean ok,String code){if(!ok)throw new IllegalStateException(code);}
 static boolean field(String s,int max){return s!=null&&!s.isBlank()&&s.length()<=max&&s.codePoints().noneMatch(Character::isISOControl);}
 static void policy(Policy p,Instant asOf){require(p!=null&&field(p.version(),64)&&field(p.reference(),200)&&p.checkedAt()!=null&&!p.checkedAt().isAfter(asOf),"SOURCE_POLICY_UNVERIFIED");}
 static void verifySnapshot(Snapshot s){verifyShape(s,true);}
 // Serving projection shares storage integrity checks without authorizing serving.
 static void verifyReadShape(Snapshot s){verifyShape(s,true);}
 private static void verifyShape(Snapshot s,boolean reading){
  require(s.sources().size()==3,"REAL_CATALOG_UNVERIFIED");
  Set<String> ids=new HashSet<>();
  for(Source src:s.sources()){
   var registered=RealSourceCatalog.require(src.id());
   require(ids.add(src.id())&&registered.name().equals(src.name())&&(reading?(!src.selectable()||src.servingAllowed()):(!src.servingAllowed()&&!src.selectable())),"REAL_CATALOG_UNVERIFIED");
  }
  require(s.articles().size()<=TOTAL_LIMIT,"STORAGE_LIMIT");
  Set<Long> articleIds=new HashSet<>();Set<List<String>> guids=new HashSet<>(),urls=new HashSet<>();
  Map<String,Integer> counts=new HashMap<>(),runs=new HashMap<>();
  long prev=0;
  for(Article a:s.articles()){
   require(a.id()>prev&&articleIds.add(a.id())&&ids.contains(a.source())&&field(a.guid(),200)&&field(a.title(),500)&&
    a.first()!=null&&a.last()!=null&&!a.last().isBefore(a.first())&&"CONFIRMED".equals(a.identityState())&&(reading||!a.servingAllowed())&&
    guids.add(List.of(a.source(),a.guid()))&&urls.add(List.of(a.source(),a.url())),"STORED_IDENTITY_UNVERIFIED");
   RealSourceCatalog.candidateOriginal(RealSourceCatalog.require(a.source()),a.url());
   policy(a.policy(),a.last());require(field(a.reviewRef(),200)&&a.reviewedAt()!=null&&!a.reviewedAt().isBefore(a.policy().checkedAt())&&!a.reviewedAt().isAfter(a.last()),"STORED_REVIEW_UNVERIFIED");
   require(counts.merge(a.source(),1,Integer::sum)<=SOURCE_LIMIT,"STORAGE_LIMIT");prev=a.id();
  }
  prev=0;
  for(Run r:s.runs()){
   require(r.id()>prev&&ids.contains(r.source())&&r.started()!=null&&r.finished()!=null&&!r.finished().isBefore(r.started())&&
    r.inserted()>=0&&r.updated()>=0&&r.unchanged()>=0&&(long)r.inserted()+r.updated()+r.unchanged()<=RealFeedParser.MAX_ITEMS&&
    Set.of("SUCCESS","EMPTY","HELD","FAILED","INVALID").contains(r.outcome())&&runs.merge(r.source(),1,Integer::sum)<=RUN_LIMIT,"RUN_HISTORY_UNVERIFIED");prev=r.id();
  }
 }
 static Plan plan(Snapshot before,Batch batch){
  Objects.requireNonNull(batch);verifySnapshot(before);
  var reg=RealSourceCatalog.require(batch.source());
  Source src=before.sources().stream().filter(s->s.id().equals(reg.id())).findFirst().orElseThrow();
  require(batch.started()!=null&&batch.finished()!=null&&!batch.finished().isBefore(batch.started())&&
   (src.attempt()==null||!batch.started().isBefore(src.attempt())),"ATTEMPT_TIME_UNVERIFIED");
  require(src.inputAllowed()&&src.storageAllowed(),"SOURCE_STORAGE_DENIED");
  policy(batch.sourcePolicy(),batch.started());
  require(batch.sourcePolicy().equals(src.policy()),"SOURCE_POLICY_CHANGED");
  require(before.runs().stream().filter(r->r.source().equals(src.id())).count()<RUN_LIMIT,"RUN_LIMIT_STOP");
  var rows=Objects.requireNonNull(batch.preview()).candidates();
  require(batch.preview().format()!=null&&rows.size()<=RealFeedParser.MAX_ITEMS,"INPUT_LIMIT");
  // Exact review of the supplied candidate, including title, URL, ID and date. No implicit source-wide grant.
  Map<RealFeedParser.Candidate,Grant> grants=new HashMap<>();
  for(Grant g:batch.grants()){
   require(g!=null&&g.article()!=null&&batch.sourcePolicy().equals(g.sourcePolicy())&&field(g.reference(),200)&&
    g.checkedAt()!=null&&!g.checkedAt().isBefore(batch.sourcePolicy().checkedAt())&&!g.checkedAt().isAfter(batch.finished())&&
    grants.putIfAbsent(g.article(),g)==null,"ARTICLE_POLICY_UNVERIFIED");
  }
  require(grants.keySet().equals(new HashSet<>(rows))&&grants.size()==rows.size(),"ARTICLE_POLICY_UNVERIFIED");
  Set<String> inputGuids=new HashSet<>(),inputUrls=new HashSet<>();
  List<Change> changes=new ArrayList<>();int ins=0,upd=0,same=0;
  for(var c:rows){
   require(c!=null&&src.id().equals(c.sourceId())&&field(c.title(),500)&&c.original()!=null,"INPUT_UNVERIFIED");
   String url=RealSourceCatalog.candidateOriginal(reg,c.original().toString()).toString();
   if(!field(c.externalId(),200)||!inputGuids.add(c.externalId())||!inputUrls.add(url))return held(before,src,batch,"IDENTITY_CONFLICT");
   // Same conservative matching rule as the fixture resolver: both keys, one source, one row.
   var matches=before.articles().stream().filter(a->a.source().equals(src.id())&&(a.guid().equals(c.externalId())||a.url().equals(url))).toList();
   if(matches.size()>1)return held(before,src,batch,"IDENTITY_CONFLICT");
   Article old=matches.isEmpty()?null:matches.getFirst();
   if(old!=null&&(!old.guid().equals(c.externalId())||!old.url().equals(url)))return held(before,src,batch,"IDENTITY_CONFLICT");
   if(old!=null)require(!batch.finished().isBefore(old.last()),"STORED_TIME_UNVERIFIED");
   Grant g=grants.get(c);
   if(old!=null&&Objects.equals(old.title(),c.title())&&Objects.equals(old.published(),c.publishedAt())&&old.policy().equals(batch.sourcePolicy())&&
      old.reviewRef().equals(g.reference())&&old.reviewedAt().equals(g.checkedAt())){same++;continue;}
   Article a=new Article(old==null?0:old.id(),src.id(),c.externalId(),url,c.title(),c.publishedAt(),old==null?batch.finished():old.first(),batch.finished(),"CONFIRMED",false,batch.sourcePolicy(),g.reference(),g.checkedAt());
   changes.add(new Change(old==null?Kind.INSERT:Kind.UPDATE,a));if(old==null)ins++;else upd++;
  }
  if(before.articles().size()+ins>TOTAL_LIMIT||before.articles().stream().filter(a->a.source().equals(src.id())).count()+ins>SOURCE_LIMIT)return held(before,src,batch,"STORAGE_LIMIT");
  return result(before,src,batch,changes,rows.isEmpty()?"EMPTY":"SUCCESS",ins,upd,same,null);
 }
 static Plan failure(Snapshot before,String source,Instant started,Instant finished,String outcome,String error){
  verifySnapshot(before);Source src=before.sources().stream().filter(s->s.id().equals(source)).findFirst().orElseThrow();
  require(src.inputAllowed()&&src.storageAllowed()&&src.policy()!=null,"SOURCE_STORAGE_DENIED");
  require(started!=null&&finished!=null&&!finished.isBefore(started)&&(src.attempt()==null||!started.isBefore(src.attempt())),"ATTEMPT_TIME_UNVERIFIED");
  require(before.runs().stream().filter(r->r.source().equals(source)).count()<RUN_LIMIT,"RUN_LIMIT_STOP");
  require(Map.of("FAILED",Set.of("FETCH_FAILED","STORE_FAILED"),"INVALID",Set.of("PARSE_FAILED"),"HELD",Set.of("ARTICLE_REVIEW_REQUIRED")).getOrDefault(outcome,Set.of()).contains(error),"FAILURE_CODE_UNVERIFIED");
  return result(before,src,new Batch(source,null,src.policy(),List.of(),started,finished),List.of(),outcome,0,0,0,error);
 }
 private static Plan held(Snapshot before,Source src,Batch b,String error){return result(before,src,b,List.of(),"HELD",0,0,0,error);}
 private static Plan result(Snapshot before,Source src,Batch b,List<Change> changes,String outcome,int ins,int upd,int same,String error){
  boolean complete=error==null;
  Source next=new Source(src.id(),src.name(),src.inputAllowed(),src.storageAllowed(),src.servingAllowed(),src.selectable(),"IDLE",outcome,b.finished(),complete?b.finished():src.success(),complete?b.finished():src.complete(),src.policy());
  return new Plan(before,next,changes,new Run(0,src.id(),b.started(),b.finished(),outcome,ins,upd,same,error));
 }
 private static Article withId(Article a,long id){return new Article(id,a.source(),a.guid(),a.url(),a.title(),a.published(),a.first(),a.last(),a.identityState(),a.servingAllowed(),a.policy(),a.reviewRef(),a.reviewedAt());}
 private static Run withId(Run r,long id){return new Run(id,r.source(),r.started(),r.finished(),r.outcome(),r.inserted(),r.updated(),r.unchanged(),r.error());}
 /** Independently compare full bounded sets; no use of a previous success as proof. */
 static void verify(Plan p,Snapshot after){
  verifySnapshot(after);
  var expectedSources=p.before().sources().stream().map(s->s.id().equals(p.sourceAfter().id())?p.sourceAfter():s).toList();
  require(after.sources().equals(expectedSources),"SOURCE_READ_MISMATCH");
  var prev=p.before().runs();var next=after.runs();
  require(next.size()==prev.size()+1&&next.subList(0,prev.size()).equals(prev),"RUN_READ_MISMATCH");
  Run r=next.getLast();require(r.id()>(prev.isEmpty()?0:prev.getLast().id())&&r.equals(withId(p.run(),r.id())),"RUN_READ_MISMATCH");
  Map<Long,Article> expected=new TreeMap<>();for(Article a:p.before().articles())expected.put(a.id(),a);
  for(Change c:p.changes()){
   Article a=c.value();if(c.kind()==Kind.UPDATE){require(expected.containsKey(a.id()),"ARTICLE_READ_MISMATCH");expected.put(a.id(),a);}
   else{
    var found=after.articles().stream().filter(x->x.source().equals(a.source())&&x.guid().equals(a.guid())&&x.url().equals(a.url())).toList();
    require(found.size()==1,"ARTICLE_READ_MISMATCH");long id=found.getFirst().id();require(id>(p.before().articles().isEmpty()?0:p.before().articles().getLast().id())&&!expected.containsKey(id),"ARTICLE_READ_MISMATCH");expected.put(id,withId(a,id));
   }
  }
  require(after.articles().equals(List.copyOf(expected.values())),"ARTICLE_READ_MISMATCH");
 }
}
