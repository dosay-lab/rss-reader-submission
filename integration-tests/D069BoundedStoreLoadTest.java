package fixture;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
/** Synthetic isolated H2 upper bound + API p95, not a real RSS feed. */
public final class D069BoundedStoreLoadTest {
 static void yes(boolean ok,String message){if(!ok)throw new AssertionError(message);System.out.println("PASS "+message);}
 static String link(String id,int n){return switch(id){
  case "SRC-01" -> "https://www.digital.go.jp/news/ci-synthetic-"+n;
  case "SRC-02" -> "https://www.mlit.go.jp/pressrelease/ci-synthetic-"+n;
  case "SRC-03" -> "https://ndlsearch.ndl.go.jp/rnavi/general/ci-synthetic-"+n;
  default -> throw new IllegalArgumentException();};}
 static long p95(List<Long> times){List<Long> a=new ArrayList<>(times);Collections.sort(a);return a.get((int)Math.ceil(a.size()*.95)-1);}
 static void exercise(SubmissionApi api){
  var sources=api.get("sources",Map.of());yes(sources.status()==200,"D069 sources 200");
  @SuppressWarnings("unchecked") var counts=(Map<String,Object>)sources.body().get("totals");
  yes(((Number)counts.get("real")).intValue()==900&&((Number)counts.get("selfAuthored")).intValue()==108,"D069 900+108 retained");
  var q=Map.of("genreId",List.of("digital-government"),"pageSize",List.of("50"));
  yes(api.get("explore",q).status()==200,"D069 explore at boundary 200");
  var version=(String)sources.body().get("catalogVersion");
  yes(api.get("articles",Map.of("sourceId",List.of("SRC-03"),"catalogVersion",List.of(version),"pageSize",List.of("50"))).status()==200,"D069 source articles 200");
  List<Long> times=new ArrayList<>();
  for(int i=0;i<25;i++){long t=System.nanoTime();var r=api.get("explore",q);long elapsed=System.nanoTime()-t;if(r.status()!=200)throw new AssertionError("D069 API response "+i);if(i>=5)times.add(elapsed);}
  long p=p95(times);System.out.printf(Locale.ROOT,"D069_MODEL_API_P95_MS=%.3f (20 samples; synthetic local H2)%n",p/1000000.0);
  yes(p<=2000000000L,"D069 Java API p95 <= 2s");
 }
 public static void main(String[] args)throws Exception{
  if(args.length!=1)throw new IllegalArgumentException("isolated path");Path root=Path.of(args[0]);Files.createDirectories(root);
  try(var self=new SubmissionStore(root,true);var live=new LiveMetadataStore(root,true)){
   yes(self.importBundled()==108,"D069 initial self import");
   for(var src:RealSourceCatalog.all()){
    List<LiveFeedReader.Item> accepted=new ArrayList<>();
    for(int i=0;i<300;i++)accepted.add(new LiveFeedReader.Item(src.id(),"synthetic-"+i,"CI-only item "+i,link(src.id(),i),Instant.parse("2026-12-20T00:00:00Z"),LiveFeedReader.genre(src.id())));
    live.commit(src.id(),new LiveFeedReader.Result(accepted,0,0,300));
   }
   exercise(new SubmissionApi(self,null,"LIVE_RSS_METADATA",live));
  }
  try(var self=new SubmissionStore(root,false);var live=new LiveMetadataStore(root,false)){
   yes(self.snapshot().size()==108&&live.snapshot().rows().size()==900,"D069 H2 reopened 1008 rows");
   exercise(new SubmissionApi(self,null,"LIVE_RSS_METADATA",live));
  }
  System.out.println("D069_BOUNDARY_PASS; SYNTHETIC_OFFLINE_ONLY; HTTP_LOAD_NOT_RUN");
 }
}
