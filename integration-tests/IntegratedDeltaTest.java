package fixture;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import static fixture.IntegratedAuthority.Action;

/** New 3-source/rights/classification/LEVEL02 composition only. No old communication or MT suite. */
public final class IntegratedDeltaTest {
 private static void check(boolean yes,String detail){if(!yes)throw new AssertionError(detail);}
 @FunctionalInterface interface Step{void run()throws Exception;}
 private static int count;private static void test(String name,Step step)throws Exception{step.run();count++;System.out.println(name+" PASS selfAuthored=true externalCalls=0");}
 private static IntegratedAuthority.Context context(String id,Action a)throws Exception{return IntegratedAuthority.load(true,id,a);}
 private static RealStoreModel.Snapshot snapshot()throws Exception{try(var s=IntegratedStore.session(context("SRC-01",Action.VIEW),Action.VIEW)){return s.confirm();}}
 private static void review()throws Exception{try(var s=IntegratedStore.session(context("SRC-01",Action.REVIEW),Action.REVIEW)){s.review();}}
 @SuppressWarnings("unchecked") public static void main(String[] args)throws Exception{
  check(args.length==0&&!Files.exists(Path.of("integrated-demo-input"))&&!Files.exists(Path.of("integrated-demo-data")),"fresh test cwd required");
  test("IT01 three fixed sources including RDF and isolated approval",()->{
   IntegratedAuthority.prepareDemo();
   for(var src:RealSourceCatalog.all()){var ctx=context(src.id(),Action.PREVIEW);var parsed=RealFeedParser.parse(src.id(),ctx.input(Action.PREVIEW));check(parsed.candidates().stream().allMatch(c->src.id().equals(c.sourceId())),"source changed");check(ctx.scope().authority().source(RealSourceCatalog.all().stream().filter(s->!s.id().equals(src.id())).findFirst().orElseThrow().id()).store()!=RealAuthority.Decision.ALLOW,"cross-source grant");}
   check(RealFeedParser.parse("SRC-03",IntegratedAuthority.sample("SRC-03")).format()==RealFeedParser.Format.RSS_1_0_RDF,"RDF format");
  });
  test("IT02 independent H2 receipts and 3-source import",()->{
   IntegratedStore.initialize(context("SRC-01",Action.INIT));review();
   for(var source:RealSourceCatalog.all())try(var s=IntegratedStore.session(context(source.id(),Action.IMPORT),Action.IMPORT)){check(s.importXml().mayContinue(),"import stop");}
   var snap=snapshot();check(snap.articles().size()==4&&snap.runs().size()==3&&snap.articles().stream().noneMatch(RealStoreModel.Article::servingAllowed),"not all inserts held before post-store review");
  });
  test("IT03 exact post-store serving and unsubscription-independent exploration",()->{
   review();try(var s=IntegratedStore.session(context("SRC-01",Action.VIEW),Action.VIEW)){
    var api=new IntegratedExploration(s);var sources=api.sources(Map.of());check(sources.status()==200&&((List<?>)sources.body().get("sources")).size()==3,"source list");
    check(api.articles(Map.of()).body().get("listState").equals("NO_SELECTION"),"unsubscribed list");
    var catalog=api.genres(Map.of());String version=(String)catalog.body().get("catalogVersion");
    var result=api.explore(Map.of("genreId",List.of("urban"),"catalogVersion",List.of(version)));check(result.status()==200,"exploration response");
    var current=(Map<String,Object>)result.body().get("current");var related=(Map<String,Object>)result.body().get("related");
    check(((List<?>)current.get("items")).size()==1&&((List<?>)related.get("items")).size()==1,"direct/current composition");
    check(((Map<?,?>)((List<?>)current.get("items")).getFirst()).get("sourceId").equals("SRC-02"),"current source");
    check(api.explore(Map.of("genreId",List.of("urban"),"catalogVersion",List.of("stale"))).status()==409,"version mismatch");
   }
  });
  test("IT04 explicit exclusion distinct from missing review",()->{
   var ctx=context("SRC-01",Action.IMPORT);var parsed=RealFeedParser.parse("SRC-01",ctx.input(Action.IMPORT));var base=ctx.bundle();var first=parsed.candidates().getFirst();var old=base.item(RealAuthority.Use.STORE,first);var entries=new HashMap<>(base.items());entries.put(new RealAuthority.Key(RealAuthority.Use.STORE,first),new RealAuthority.ItemRule(old.use(),old.item(),old.version(),"EXPLICIT_SELF_AUTHORED_TEST_EXCLUSION",old.checked(),old.until(),RealAuthority.Decision.DENY));
   var selected=IntegratedStore.select(ctx,parsed,new RealAuthority.Bundle(base.sources(),entries,base.previews()),Instant.now());check(selected.accepted().candidates().size()==1&&selected.excluded().size()==1&&selected.total()==2,"explicit exclusion");
   entries.remove(new RealAuthority.Key(RealAuthority.Use.STORE,first));
   try{IntegratedStore.select(ctx,parsed,new RealAuthority.Bundle(base.sources(),entries,base.previews()),Instant.now());throw new AssertionError("unknown candidate accepted");}catch(IllegalStateException e){check(e.getMessage().equals("INTEGRATED_ITEM_UNREVIEWED_STOP"),"wrong rejection");}
  });
  test("IT05 exploration set larger than old fixture four-item cap",()->{
   List<IntegratedExplorationModel.Entry> rows=new ArrayList<>();for(int i=1;i<=5;i++)rows.add(new IntegratedExplorationModel.Entry(i,null,Map.of("articleId",Integer.toString(i)),Set.of("urban")));
   var model=new IntegratedExplorationModel(IntegratedExploration.genres(),IntegratedExploration.relations(),"self-authored-only");var result=model.explore("urban",null,1,1,20,rows);check(((List<?>)((Map<?,?>)result.get("current")).get("items")).size()==5,"legacy four-item cap");
  });
  test("IT06 read boundary sees provenance revocation without DB write",()->{
   var before=snapshot();Path receipt=Path.of("integrated-demo-input/SRC-03.receipt.tsv");byte[] original=Files.readAllBytes(receipt);
   try(var s=IntegratedStore.session(context("SRC-01",Action.VIEW),Action.VIEW)){
    var api=new IntegratedExploration(s);Files.writeString(receipt,"invalid receipt");check(api.sources(Map.of()).status()==503&&api.genres(Map.of()).status()==503,"stale authority served");
   }finally{Files.write(receipt,original);}
   check(before.equals(snapshot()),"GET changed shared DB");
   for(var source:RealSourceCatalog.all())check(RealExecutionGate.status(source.id(),RealExecutionGate.Action.FETCH).decision()==RealExecutionGate.Decision.UNREVIEWED,"automatic fetch opened");
  });
  System.out.println("INTEGRATED_DELTA="+count+"/6 PASS; actual RSS/browser NOT RUN");
 }
}
