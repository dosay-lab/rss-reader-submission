package fixture;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import static fixture.RealStoreModel.require;

/** Combines only current, exactly reviewed real projection with a distinct self-authored store. */
public final class SubmissionApi {
 private final SubmissionStore self;private final IntegratedStore.Session real;private final String realState;private final LiveMetadataStore live;
 SubmissionApi(SubmissionStore s,IntegratedStore.Session r){this(s,r,r==null?"NOT_IMPORTED":"CURRENT_REVIEW_CHECKED",null);}
 SubmissionApi(SubmissionStore s,IntegratedStore.Session r,String state){this(s,r,state,null);}
 SubmissionApi(SubmissionStore s,IntegratedStore.Session r,String state,LiveMetadataStore l){self=s;real=r;realState=Objects.requireNonNull(state);live=l;}
 record Shelf(String version,List<Map<String,Object>> sources,List<IntegratedExplorationModel.Entry> entries,int selfCount,int realCount){}
 @SuppressWarnings("unchecked") private Shelf shelf()throws Exception{
  List<Map<String,Object>> sources=new ArrayList<>();List<IntegratedExplorationModel.Entry> entries=new ArrayList<>();var own=self.snapshot();String actualVersion="NO_APPROVED_REAL_DB";int actualCount=0;
  if(real!=null){var in=real.readInput();var p=RealReadModel.project(in.snapshot(),in.review(),in.now());actualVersion=p.version();sources.addAll((List<Map<String,Object>>)RealReadModel.sources(p).get("sources"));
   for(var entry:real.explorationEntries(p)){var dto=new LinkedHashMap<>(entry.article());dto.put("dataKind","MANUAL_BROWSER");entries.add(new IntegratedExplorationModel.Entry(entry.id(),entry.published(),dto,entry.memberships()));}actualCount=entries.size();require(actualCount==p.eligible().size(),"SUBMISSION_REAL_CLASSIFICATION_INCOMPLETE");
  }
  if(live!=null){var snap=live.snapshot();actualVersion=snap.version();
   for(var src:RealSourceCatalog.all()){
    var state=snap.states().get(src.id());boolean eligible=snap.rows().stream().anyMatch(r->r.source().equals(src.id()));
    var row=new LinkedHashMap<String,Object>();row.put("sourceId",src.id());row.put("name",src.name());row.put("selectable",eligible);
    row.put("collectionState",state==null?"NOT_FETCHED":"IDLE");row.put("lastOutcome",state==null?null:state.outcome());
    row.put("lastAttemptAt",state==null?null:state.attempt().toString());row.put("lastSuccessAt",state==null||state.success()==null?null:state.success().toString());
    row.put("lastCompleteAt",state==null||state.success()==null?null:state.success().toString());row.put("dataKind","LIVE_RSS_METADATA");sources.add(row);
   }
   for(var a:snap.rows()){
    entries.add(new IntegratedExplorationModel.Entry(a.id(),a.published(),a.dto(),Set.of(a.genre())));
    actualCount++;
   }
  }
  for(String id:SubmissionContent.SOURCES){var row=new LinkedHashMap<String,Object>();row.put("sourceId",id);row.put("name",SubmissionContent.sourceName(id));row.put("selectable",true);row.put("collectionState","IDLE");row.put("lastOutcome","SUCCESS");row.put("lastAttemptAt",null);row.put("lastSuccessAt",null);row.put("lastCompleteAt",null);row.put("dataKind","SELF_AUTHORED");sources.add(row);}
  for(var a:own)entries.add(new IntegratedExplorationModel.Entry(a.id(),a.published(),a.dto(),Set.of(a.genre())));
  sources.sort(Comparator.comparing(s->(String)s.get("sourceId")));entries.sort(Comparator.comparing(IntegratedExplorationModel.Entry::published,Comparator.nullsLast(Comparator.reverseOrder())).thenComparingLong(IntegratedExplorationModel.Entry::id));
  String v="submission-v1-"+ManualXmlInput.hash((actualVersion+"|SELF_CORPUS_V1|"+sources.stream().map(s->s.get("sourceId")).toList()).getBytes(StandardCharsets.UTF_8));
  return new Shelf(v,List.copyOf(sources),List.copyOf(entries),own.size(),actualCount);
 }
 private static RealReadEndpoint.Response error(int status,String code){return new RealReadEndpoint.Response(status,Map.of("code",code,"message","状態を確認できません。設定を保持したまま再確認してください。"));}
 public synchronized RealReadEndpoint.Response get(String endpoint,Map<String,List<String>> q){
  try{
   Set<String> keys=switch(endpoint){case "sources","genres"->Set.of();case "articles"->Set.of("sourceId","catalogVersion","page","pageSize");case "explore"->Set.of("genreId","catalogVersion","currentPage","relatedPage","pageSize");default->throw new IllegalArgumentException();};
   if(q==null||!keys.containsAll(q.keySet()))return error(400,"INVALID_REQUEST");
   for(var e:q.entrySet())if(e.getValue()==null||e.getValue().isEmpty()||e.getValue().stream().anyMatch(Objects::isNull)||(!e.getKey().equals("sourceId")&&e.getValue().size()!=1))return error(400,"INVALID_REQUEST");
   Shelf s=shelf();var model=new IntegratedExplorationModel(IntegratedExploration.genres(),IntegratedExploration.relations(),s.version());
   if(endpoint.equals("sources"))return new RealReadEndpoint.Response(200,Map.of("catalogVersion",s.version(),"sources",s.sources(),"totals",Map.of("selfAuthored",s.selfCount(),"real",s.realCount(),"genres",9),"realState",realState));
   if(endpoint.equals("genres"))return new RealReadEndpoint.Response(200,model.catalog());
   if(endpoint.equals("explore"))return new RealReadEndpoint.Response(200,model.explore(one(q,"genreId"),one(q,"catalogVersion"),number(q,"currentPage",1),number(q,"relatedPage",1),size(q),s.entries()));
   var query=RealReadModel.query(q);if(query.version()!=null&&!query.version().equals(s.version()))return error(409,"CATALOG_CHANGED");
   var wanted=new LinkedHashSet<>(query.ids());List<Map<String,Object>> selected=s.sources().stream().filter(x->wanted.contains(x.get("sourceId"))).toList();Set<String> available=new HashSet<>();selected.forEach(x->available.add((String)x.get("sourceId")));
   var rows=s.entries().stream().filter(a->available.contains(a.article().get("sourceId"))).map(IntegratedExplorationModel.Entry::article).toList();
   var body=new LinkedHashMap<>(page(rows,query.page(),query.pageSize()));body.put("catalogVersion",s.version());body.put("unavailableSourceIds",wanted.stream().filter(id->!available.contains(id)).toList());body.put("sourceStates",selected);if(wanted.isEmpty())body.put("listState","NO_SELECTION");return new RealReadEndpoint.Response(200,body);
  }catch(RealReadModel.Error e){return error(e.status,e.code);}catch(IntegratedExplorationModel.Problem e){return error(e.status,e.code);}catch(IllegalArgumentException e){return error(400,"INVALID_REQUEST");}catch(Exception e){return error(503,"REVIEW_OR_STORAGE_UNAVAILABLE");}
 }
 static Map<String,Object> page(List<Map<String,Object>> rows,int page,int size){int from=Math.min((page-1)*size,rows.size()),to=Math.min(from+size,rows.size());return Map.of("items",rows.subList(from,to),"listState",rows.isEmpty()?"NO_ELIGIBLE_ARTICLES":from==rows.size()?"PAGE_OUT_OF_RANGE":"ITEMS","page",page,"pageSize",size,"hasMore",to<rows.size());}
 private static String one(Map<String,List<String>> q,String k){return q.containsKey(k)?q.get(k).getFirst():null;}
 private static int number(Map<String,List<String>> q,String k,int def){String s=one(q,k);if(s==null)return def;if(!s.matches("[1-9][0-9]{0,3}"))throw new IllegalArgumentException();int n=Integer.parseInt(s);if(n>3000)throw new IllegalArgumentException();return n;}
 private static int size(Map<String,List<String>> q){int n=number(q,"pageSize",12);if(n>50)throw new IllegalArgumentException();return n;}
 public synchronized Map<String,String> original(long id)throws Exception{var a=self.snapshot().stream().filter(x->x.id()==id).findFirst().orElseThrow();return Map.of("title",a.title(),"body",a.body(),"source",SubmissionContent.sourceName(a.source()),"genre",a.genre());}
}
