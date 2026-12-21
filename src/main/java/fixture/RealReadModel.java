package fixture;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import static fixture.RealStoreModel.*;

/** Pure IF-01/02 projection. Review objects here are internal synthetic inputs, NOT authorization tokens.
 * A production authority must obtain current rights, exact link review, and execution permission independently.
 */
final class RealReadModel {
 enum Decision { ALLOW, DENY, UNREVIEWED }
 record SourceReview(Source source,Decision decision,Instant checkedAt,Instant validUntil){}
 record ArticleReview(Article article,Decision decision,Instant checkedAt,Instant validUntil){}
 record ReviewSet(List<SourceReview> sources,List<ArticleReview> articles){ReviewSet{sources=List.copyOf(sources);articles=List.copyOf(articles);}}
 record Query(List<String> ids,String version,int page,int pageSize){Query{ids=List.copyOf(ids);}}
 record Projection(String version,List<Source> visible,List<Article> eligible){Projection{visible=List.copyOf(visible);eligible=List.copyOf(eligible);}}
 static final class Error extends RuntimeException { final int status; final String code; Error(int status,String code){super(code);this.status=status;this.code=code;} }
 private RealReadModel(){}
 private static Error invalid(){return new Error(400,"INVALID_REQUEST");}
 private static Error unavailable(){return new Error(503,"SERVICE_UNAVAILABLE");}
 private static void ok(boolean b){if(!b)throw unavailable();}
 static void noQuery(Map<String,List<String>> raw){if(raw==null||!raw.isEmpty())throw invalid();}
 static Query query(Map<String,List<String>> raw){
  if(raw==null||!Set.of("sourceId","catalogVersion","page","pageSize").containsAll(raw.keySet()))throw invalid();
  for(var e:raw.entrySet())if(e.getValue()==null||e.getValue().isEmpty()||(!e.getKey().equals("sourceId")&&e.getValue().size()!=1))throw invalid();
  var ids=raw.getOrDefault("sourceId",List.of());if(ids.size()>32||ids.stream().anyMatch(s->s==null||!s.matches("[A-Za-z0-9_-]{1,64}")))throw invalid();
  String version=one(raw,"catalogVersion");if((raw.containsKey("catalogVersion")||!ids.isEmpty())&&(version==null||!version.matches("[A-Za-z0-9_-]{1,128}")))throw invalid();
  return new Query(new ArrayList<>(new LinkedHashSet<>(ids)),version,integer(one(raw,"page"),1,3000),integer(one(raw,"pageSize"),20,50));
 }
 private static String one(Map<String,List<String>> raw,String k){if(!raw.containsKey(k))return null;String s=raw.get(k).getFirst();if(s==null)throw invalid();return s;}
 private static int integer(String s,int def,int max){if(s==null)return def;if(!s.matches("[1-9][0-9]{0,3}"))throw invalid();int n=Integer.parseInt(s);if(n>max)throw invalid();return n;}
 private static void fresh(Decision d,Instant checked,Instant until,Instant now){ok(d!=null&&checked!=null&&until!=null&&!checked.isAfter(now)&&until.isAfter(now)&&until.isAfter(checked));}
 private static boolean date(Instant t,Instant now){return t==null||(!t.isAfter(now)&&t.toString().matches("[0-9]{4}-.*Z"));}
 private static boolean publicationDate(Instant t){return t==null||t.toString().matches("[0-9]{4}-.*Z");}
 private static final Comparator<Article> ORDER=Comparator.comparing(Article::published,Comparator.nullsLast(Comparator.reverseOrder())).thenComparingLong(Article::id);
 static Projection project(Snapshot snap,ReviewSet reviews,Instant now){
  try{
   Objects.requireNonNull(now);verifyReadShape(snap);ok(reviews!=null&&reviews.sources().size()==snap.sources().size()&&reviews.articles().size()==snap.articles().size());
   Map<String,SourceReview> ss=new HashMap<>();Map<Long,ArticleReview> aa=new HashMap<>();
   for(SourceReview r:reviews.sources()){fresh(r.decision(),r.checkedAt(),r.validUntil(),now);ok(ss.putIfAbsent(r.source().id(),r)==null);}
   for(ArticleReview r:reviews.articles()){fresh(r.decision(),r.checkedAt(),r.validUntil(),now);ok(aa.putIfAbsent(r.article().id(),r)==null);}
   List<Source> visible=new ArrayList<>();Map<String,Source> sourceMap=new HashMap<>();
   for(Source s:snap.sources()){
    SourceReview r=ss.get(s.id());ok(r!=null&&r.source().equals(s));
    ok(Set.of("NOT_FETCHED","RUNNING","IDLE","STOPPED","UNAVAILABLE").contains(s.state())&&(s.outcome()==null||Set.of("SUCCESS","EMPTY","PARTIAL","FAILED","REJECTED","UNCHANGED","INTERRUPTED","INVALID","HELD").contains(s.outcome()))&&date(s.attempt(),now)&&date(s.success(),now)&&date(s.complete(),now));
    ok((s.success()==null||s.attempt()!=null&&!s.success().isAfter(s.attempt()))&&(s.complete()==null||s.success()!=null&&!s.complete().isAfter(s.success())));
    if(s.servingAllowed()&&r.decision()==Decision.ALLOW){policy(s.policy(),now);ok(!r.checkedAt().isBefore(s.policy().checkedAt()));visible.add(s);sourceMap.put(s.id(),s);}
   }
   List<Article> eligible=new ArrayList<>();
   for(Article a:snap.articles()){
    ArticleReview r=aa.get(a.id());ok(r!=null&&r.article().equals(a));
    Source s=sourceMap.get(a.source());
    if(s!=null&&a.servingAllowed()&&r.decision()==Decision.ALLOW&&s.policy().equals(a.policy())){
     ok(!r.checkedAt().isBefore(a.last())&&publicationDate(a.published()));
     // Never derive a link from title, source feed, Host, or an external redirect.
     RealSourceCatalog.candidateOriginal(RealSourceCatalog.require(a.source()),a.url());eligible.add(a);
    }
   }
   visible.sort(Comparator.comparing(Source::id));eligible.sort(ORDER);
   StringBuilder versionInput=new StringBuilder("D052-REAL-P1-V1\n");for(Source s:visible)versionInput.append(s.id()).append('\n').append(s.name()).append('\n').append(s.selectable()).append('\n');
   String version="real-v1-"+HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(versionInput.toString().getBytes(StandardCharsets.UTF_8)));
   return new Projection(version,visible,eligible);
  }catch(Error e){throw e;}catch(Exception e){throw unavailable();}
 }
 private static String utc(Instant value){return value==null?null:value.toString();}
 private static Map<String,Object> state(Source s,boolean catalog){
  Map<String,Object> m=new LinkedHashMap<>();m.put("sourceId",s.id());if(catalog){m.put("name",s.name());m.put("selectable",s.selectable());}
  m.put("collectionState",s.state());m.put("lastOutcome",s.outcome());m.put("lastAttemptAt",utc(s.attempt()));m.put("lastSuccessAt",utc(s.success()));m.put("lastCompleteAt",utc(s.complete()));return m;
 }
 private static Map<String,Object> article(Article a){
  var s=RealSourceCatalog.require(a.source());Map<String,Object> m=new LinkedHashMap<>();
  m.put("articleId",Long.toString(a.id()));m.put("sourceId",s.id());m.put("sourceName",s.name());m.put("title",a.title());m.put("originalUrl",a.url());m.put("publishedAt",utc(a.published()));m.put("attributionText",s.attribution());m.put("linkOpenMode",s.linkMode().name());return m;
 }
 static Map<String,Object> sources(Projection p){return Map.of("catalogVersion",p.version(),"sources",p.visible().stream().map(s->state(s,true)).toList());}
 static Map<String,Object> articles(Projection p,Query q){
  if(q.version()!=null&&!q.version().equals(p.version()))throw new Error(409,"CATALOG_CHANGED");
  Set<String> requested=new LinkedHashSet<>(q.ids());List<Source> selected=p.visible().stream().filter(s->requested.contains(s.id())).toList();Set<String> available=new HashSet<>();selected.forEach(s->available.add(s.id()));
  List<String> missing=requested.stream().filter(id->!available.contains(id)).toList();List<Article> rows=p.eligible().stream().filter(a->available.contains(a.source())).toList();
  int offset=(q.page()-1)*q.pageSize(),from=Math.min(offset,rows.size()),to=Math.min(from+q.pageSize(),rows.size());
  String status=requested.isEmpty()?"NO_SELECTION":available.isEmpty()?"NO_AVAILABLE_SOURCES":rows.isEmpty()?"NO_ELIGIBLE_ARTICLES":from==rows.size()?"PAGE_OUT_OF_RANGE":"ITEMS";
  return Map.of("catalogVersion",p.version(),"items",rows.subList(from,to).stream().map(RealReadModel::article).toList(),"unavailableSourceIds",missing,"sourceStates",selected.stream().map(s->state(s,false)).toList(),"listState",status,"page",q.page(),"pageSize",q.pageSize(),"hasMore",to<rows.size());
 }
}
