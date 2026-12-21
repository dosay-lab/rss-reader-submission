package fixture;

import java.time.*;
import java.util.*;
import static fixture.RealStoreModel.*;

/** The source-level collection unit; caller holds the exclusive real DB session for its lifetime.
 * Network and transaction implementations are separate. Only synthetic ports exercise this path today.
 */
final class RealPipeline {
 @FunctionalInterface interface Bytes { byte[] receive()throws Exception; }
 @FunctionalInterface interface Clock { Instant now(); }
 private RealPipeline(){}
 static int exit(RealStorageService.Result r){return r.mayContinue()?0:1;}
 static RealStorageService.Result collect(String source,RealAuthority.Bundle review,Bytes bytes,RealStorageService.Port port,Clock clock)throws Exception{
  Instant started=clock.now();var rule=RealAuthority.current(review,source,started);
  require(rule.fetch()==RealAuthority.Decision.ALLOW&&rule.store()==RealAuthority.Decision.ALLOW,"SOURCE_STORAGE_DENIED");
  Snapshot before=port.confirm();verifySnapshot(before);
  require(before.equals(RealAuthority.apply(before,review,started)),"REVIEW_APPLICATION_REQUIRED");
  Source s=before.sources().stream().filter(x->x.id().equals(source)).findFirst().orElseThrow();
  require(s.attempt()==null||!started.isBefore(s.attempt().plusSeconds(600)),"COLLECTION_INTERVAL_STOP");
  require(before.runs().stream().filter(r->r.source().equals(source)).count()<RUN_LIMIT,"RUN_LIMIT_STOP");
  byte[] body;
  try{body=Objects.requireNonNull(bytes.receive());}catch(RealFetchLedger.StoppedBeforeFetch e){throw e;}catch(Exception e){return failure(source,review,port,clock,before,started,"FAILED","FETCH_FAILED");}
  RealFeedParser.Preview preview;
  try{preview=RealFeedParser.parse(source,body);}catch(Exception e){return failure(source,review,port,clock,before,started,"INVALID","PARSE_FAILED");}
  Instant finished=clock.now();List<Grant> grants;
  try{grants=RealAuthority.storageGrants(review,source,preview,started,finished);}catch(IllegalStateException e){
   if("ARTICLE_STORAGE_UNREVIEWED".equals(e.getMessage()))return failure(source,review,port,clock,before,started,"HELD","ARTICLE_REVIEW_REQUIRED");throw e;
  }
  Batch batch=new Batch(source,preview,rule.policy(),grants,started,finished);
  try{return RealStorageService.coordinatePlan(port,snap->{require(snap.equals(before),"BEFORE_STATE_CHANGED");return plan(snap,batch);});}
  catch(IllegalStateException e){
   // Only an explicitly completed rollback and independently equal state permit a new failure record.
   // Never record/retry after unknown commit, rollback, post-commit result or changed state.
   if(!"STORE_STOPPED_BEFORE_COMMIT".equals(e.getMessage())||e.getSuppressed().length!=0)throw e;
   return failure(source,review,port,clock,before,started,"FAILED","STORE_FAILED");
  }
 }
 private static RealStorageService.Result failure(String source,RealAuthority.Bundle review,RealStorageService.Port port,Clock clock,Snapshot before,Instant started,String outcome,String error)throws Exception{
  Instant finished=clock.now();var rule=RealAuthority.current(review,source,finished);
  require(rule.fetch()==RealAuthority.Decision.ALLOW&&rule.store()==RealAuthority.Decision.ALLOW,"SOURCE_STORAGE_DENIED");
  require(before.equals(port.confirm()),"FAILURE_BASELINE_UNVERIFIED_STOP");
  return RealStorageService.coordinatePlan(port,snap->{require(snap.equals(before),"FAILURE_BASELINE_UNVERIFIED_STOP");return RealStoreModel.failure(snap,source,started,finished,outcome,error);});
 }
}
