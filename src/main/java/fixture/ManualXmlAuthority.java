package fixture;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import static fixture.RealStoreModel.require;

/** Separate D-057 permission boundary. No CLI/env/HTTP review-pin override.
 * Actual browser XML stops BEFORE input/review/DB I/O until a separately approved scope is pinned.
 * Demo permission covers only the exact two bundled, self-authored XML digests.
 */
final class ManualXmlAuthority {
 private static final String APPROVED_MANUAL_SCOPE_SHA256=null;
 enum Action { INIT, PREVIEW, IMPORT, REVIEW, VIEW }
 static final Instant DEMO_CHECKED=Instant.parse("2026-12-01T00:00:00Z"),DEMO_UNTIL=Instant.parse("2030-01-01T00:00:00Z");
 static final class Context {
  private final boolean demo;private final ManualXmlInput.Receipt receipt;private final String scope;
  private final Set<Action> actions;private final RealAuthority.Bundle review;
  private Context(boolean d,ManualXmlInput.Receipt r,String s,Set<Action> a,RealAuthority.Bundle b){demo=d;receipt=r;scope=s;actions=Set.copyOf(a);review=b;}
  boolean demo(){return demo;}ManualXmlInput.Receipt receipt(){return receipt;}
  void requireAction(Action action)throws Exception{
   Context current=load(demo,action,Instant.now());require(actions.contains(action)&&receipt.equals(current.receipt)&&scope.equals(current.scope),"MANUAL_APPROVAL_CHANGED");
  }
  RealAuthority.Bundle review(Action action,Instant now)throws Exception{
   Context current=load(demo,action,now);require(actions.contains(action)&&receipt.equals(current.receipt)&&scope.equals(current.scope),"MANUAL_APPROVAL_CHANGED");return current.review;
  }
 }
 private ManualXmlAuthority(){}
 static Context load(boolean demo,Action action,Instant now)throws Exception{
  Objects.requireNonNull(action);Objects.requireNonNull(now);
  if(demo){
   RealAuthority.fresh(DEMO_CHECKED,DEMO_UNTIL,now);var r=ManualXmlInput.demoReceipt();require(!r.obtained().isAfter(now),"MANUAL_TIME_INVALID");
   return new Context(true,r,"SELF_AUTHORED:"+r.sha256(),EnumSet.allOf(Action.class),demoReview(now));
  }
  require(APPROVED_MANUAL_SCOPE_SHA256!=null,"MANUAL_REAL_ACTION_NOT_APPROVED"); // before local I/O
  byte[] scope=ManualXmlInput.bounded(ManualXmlInput.directory("manual-review").resolve("approval.tsv"),8192);
  require(ManualXmlInput.hash(scope).equals(APPROVED_MANUAL_SCOPE_SHA256),"MANUAL_SCOPE_HASH_MISMATCH");
  String[] lines=new String(scope,StandardCharsets.UTF_8).split("\n",-1);
  require(lines.length==3&&lines[0].equals("D057-MANUAL-APPROVAL-V1")&&lines[2].isEmpty(),"MANUAL_SCOPE_INVALID");
  String[] f=lines[1].split("\t",-1);require(f.length==8,"MANUAL_SCOPE_INVALID");
  var r=ManualXmlInput.parseReceipt(String.join("\t",Arrays.copyOf(f,5)));
  require(r.kind().equals("MANUAL_BROWSER")&&!r.obtained().isAfter(now)&&Instant.parse(f[6]).isAfter(now),"MANUAL_SCOPE_INVALID");
  Set<Action> actions=EnumSet.noneOf(Action.class);for(String s:f[7].split(",",-1))require(actions.add(Action.valueOf(s)),"MANUAL_SCOPE_INVALID");require(actions.contains(action),"MANUAL_ACTION_NOT_APPROVED");
  byte[] authority=ManualXmlInput.bounded(ManualXmlInput.directory("manual-review").resolve("authority.tsv"),RealAuthority.MAX_BYTES);
  var bundle=RealAuthority.parsePinned(authority,f[5],now);
  require(bundle.items().values().stream().allMatch(x->x.item().sourceId().equals(ManualXmlInput.SOURCE)),"MANUAL_SOURCE_REJECTED");
  for(var s:RealSourceCatalog.all())if(!s.id().equals(ManualXmlInput.SOURCE)){
   var rule=RealAuthority.current(bundle,s.id(),now);
   require(rule.fetch()!=RealAuthority.Decision.ALLOW&&rule.store()!=RealAuthority.Decision.ALLOW&&rule.serve()!=RealAuthority.Decision.ALLOW&&!rule.selectable(),"MANUAL_SOURCE_REJECTED");
  }
  return new Context(false,r,APPROVED_MANUAL_SCOPE_SHA256,actions,bundle);
 }
 private static RealAuthority.Bundle demoReview(Instant now)throws Exception{
  var sources=new LinkedHashMap<String,RealAuthority.SourceRule>();
  var policy=new RealStoreModel.Policy("d057-self-authored-v1","SELF_AUTHORED_NOT_PROVIDER_REVIEW",DEMO_CHECKED);
  for(var s:RealSourceCatalog.all()){
   boolean selected=s.id().equals(ManualXmlInput.SOURCE);var d=selected?RealAuthority.Decision.ALLOW:RealAuthority.Decision.UNREVIEWED;
   sources.put(s.id(),new RealAuthority.SourceRule(s.id(),policy,DEMO_UNTIL,d,d,d,selected));
  }
  var items=new HashMap<RealAuthority.Key,RealAuthority.ItemRule>();
  for(boolean updated:new boolean[]{false,true})for(var c:RealFeedParser.parse(ManualXmlInput.SOURCE,ManualXmlInput.sample(updated)).candidates()){
   for(var use:RealAuthority.Use.values()){
    Instant checked=use==RealAuthority.Use.STORE?DEMO_CHECKED:now;
    var r=new RealAuthority.ItemRule(use,c,policy.version(),"SELF_AUTHORED_ITEM_ONLY",checked,DEMO_UNTIL,RealAuthority.Decision.ALLOW);
    items.put(new RealAuthority.Key(use,c),r);
   }
  }
  var p=new RealAuthority.PreviewRule(ManualXmlInput.SOURCE,policy.version(),"SELF_AUTHORED_PRIVATE_REVIEW",DEMO_CHECKED,DEMO_UNTIL,RealAuthority.Decision.ALLOW);
  return new RealAuthority.Bundle(sources,items,Map.of(ManualXmlInput.SOURCE,p));
 }
}
