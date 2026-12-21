package fixture;

/** Explicit commit boundary. Only pure model/transaction doubles exercise coordinate today. */
final class RealStorageService {
 interface Port { Tx begin()throws Exception; RealStoreModel.Snapshot confirm()throws Exception; }
 interface Tx extends AutoCloseable {
  RealStoreModel.Snapshot snapshot()throws Exception;
  void apply(RealStoreModel.Plan plan)throws Exception;
  void commit()throws Exception;
  void rollback()throws Exception;
  void close()throws Exception;
 }
 record Result(String outcome,long runId,int inserted,int updated,int unchanged) {
  boolean mayContinue(){return "SUCCESS".equals(outcome)||"EMPTY".equals(outcome);}
 }
 private RealStorageService(){}
 static Result store(RealStoreModel.Batch batch,Port port)throws Exception{
  // Before any DB access. Current gate has no enabling path. Never accept a caller's review as authority.
  RealExecutionGate.require(batch.source(),RealExecutionGate.Action.STORE);
  return coordinate(batch,port);
 }
 static Result coordinate(RealStoreModel.Batch batch,Port port)throws Exception{
  return coordinatePlan(port,before->RealStoreModel.plan(before,batch));
 }
 @FunctionalInterface interface Planner{RealStoreModel.Plan plan(RealStoreModel.Snapshot before)throws Exception;}
 static Result coordinatePlan(Port port,Planner planner)throws Exception{
  RealStoreModel.Plan plan;RealStoreModel.Snapshot inside;
  boolean commitEntered=false;
  try(Tx tx=port.begin()){
   try{
    plan=planner.plan(tx.snapshot());
    tx.apply(plan);
    inside=tx.snapshot();RealStoreModel.verify(plan,inside);
   }catch(Exception failure){
    try{tx.rollback();}catch(Exception uncertain){throw new IllegalStateException("ROLLBACK_UNKNOWN",uncertain);}
    throw new IllegalStateException("STORE_STOPPED_BEFORE_COMMIT",failure);
   }
   commitEntered=true;
   tx.commit();
  }catch(Exception failure){
   if(commitEntered)throw new IllegalStateException("COMMIT_RESULT_UNKNOWN_STOP",failure);
   throw failure;
  }
  // A fresh transaction/connection in the actual adapter; no automatic retry or new write here.
  RealStoreModel.Snapshot after;
  try{after=port.confirm();RealStoreModel.verify(plan,after);RealStoreModel.require(inside.equals(after),"POST_COMMIT_READ_MISMATCH");}
  catch(Exception uncertain){throw new IllegalStateException("COMMITTED_RESULT_UNVERIFIED_STOP",uncertain);}
  var run=after.runs().getLast();return new Result(run.outcome(),run.id(),run.inserted(),run.updated(),run.unchanged());
 }
}
