package fixture;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.*;
import java.time.*;
@Service
public class ArticleQueryService {
 final JdbcTemplate j; final FeedSourceRepository sourceRepo;
 public ArticleQueryService(JdbcTemplate j,FeedSourceRepository s){this.j=j;sourceRepo=s;}
 public static class ApiError extends RuntimeException{final int status;final String code;ApiError(int s,String c){status=s;code=c;}}
 static String utc(Object x){return x==null?null:((OffsetDateTime)x).toInstant().toString();}
 List<Map<String,Object>> visible(){return sourceRepo.all().stream().filter(r->Boolean.TRUE.equals(r.get("SERVING_ALLOWED"))&&Boolean.TRUE.equals(r.get("SELECTABLE"))).toList();}
 String version(List<Map<String,Object>> all){if(all.size()!=2||!new HashSet<>(all.stream().map(r->r.get("SOURCE_ID")).toList()).equals(FixtureCatalog.IDS))throw new ApiError(503,"CATALOG_UNVERIFIED");boolean baseline=true;StringBuilder content=new StringBuilder();for(var r:all){baseline &= Objects.equals(r.get("NAME"),"自作情報源"+r.get("SOURCE_ID"))&&Boolean.TRUE.equals(r.get("SERVING_ALLOWED"))&&Boolean.TRUE.equals(r.get("SELECTABLE"));content.append(r.get("SOURCE_ID")).append(':').append(r.get("NAME")).append(':').append(r.get("SERVING_ALLOWED")).append(':').append(r.get("SELECTABLE")).append(';');}if(baseline)return FixtureCatalog.VERSION;try{return FixtureCatalog.VERSION+"-"+HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(content.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));}catch(Exception e){throw new ApiError(503,"CATALOG_UNVERIFIED");}}
 Map<String,Object> sourceDto(Map<String,Object> r){Map<String,Object> d=new LinkedHashMap<>();d.put("sourceId",r.get("SOURCE_ID"));d.put("name",r.get("NAME"));d.put("selectable",r.get("SELECTABLE"));d.put("collectionState",r.get("COLLECTION_STATE"));d.put("lastOutcome",r.get("LAST_OUTCOME"));d.put("lastAttemptAt",utc(r.get("LAST_ATTEMPT_AT")));d.put("lastSuccessAt",utc(r.get("LAST_SUCCESS_AT")));d.put("lastCompleteAt",utc(r.get("LAST_COMPLETE_AT")));return d;}
 public Map<String,Object> sources(){var all=sourceRepo.all();return Map.of("catalogVersion",version(all),"sources",visible().stream().map(this::sourceDto).toList());}
 public Map<String,Object> articles(List<String> raw,String catalog,String pageRaw,String sizeRaw){
  int page=number(pageRaw,1,3000),size=number(sizeRaw,20,50);if(raw==null)raw=List.of();if(raw.size()>32)throw new ApiError(400,"INVALID_SOURCE_IDS");
  for(String id:raw)if(id==null||!id.matches("[A-Za-z0-9_-]{1,64}"))throw new ApiError(400,"INVALID_SOURCE_IDS");
  var all=sourceRepo.all();String version=version(all);if(!raw.isEmpty()&&catalog==null)throw new ApiError(400,"CATALOG_REQUIRED");if(catalog!=null&&!catalog.equals(version))throw new ApiError(409,"CATALOG_CHANGED");
  Set<String> selected=new LinkedHashSet<>(raw);Set<String> available=new LinkedHashSet<>();for(var r:visible())available.add((String)r.get("SOURCE_ID"));
  List<String> unavailable=selected.stream().filter(s->!available.contains(s)).toList();available.retainAll(selected);
  List<Map<String,Object>> rows=List.of();boolean more=false;String state;
  if(selected.isEmpty())state="NO_SELECTION";else if(available.isEmpty())state="NO_AVAILABLE_SOURCES";else{
   List<Object> params=new ArrayList<>(available);params.add(size+1);params.add((page-1)*size);
   String sql="SELECT a.*,s.name AS source_name FROM article a JOIN feed_source s ON a.source_id=s.source_id WHERE s.serving_allowed=TRUE AND s.selectable=TRUE AND a.serving_allowed=TRUE AND a.identity_state='CONFIRMED' AND a.source_id IN ("+String.join(",",Collections.nCopies(available.size(),"?"))+") ORDER BY a.published_at DESC NULLS LAST,a.article_id ASC LIMIT ? OFFSET ?";
   rows=j.queryForList(sql,params.toArray());more=rows.size()>size;if(more)rows=rows.subList(0,size);
   if(!rows.isEmpty())state="ITEMS";else if(page==1)state="NO_ELIGIBLE_ARTICLES";else{
    var count=j.queryForObject("SELECT COUNT(*) FROM article a JOIN feed_source s ON a.source_id=s.source_id WHERE s.serving_allowed=TRUE AND s.selectable=TRUE AND a.serving_allowed=TRUE AND a.identity_state='CONFIRMED' AND a.source_id IN ("+String.join(",",Collections.nCopies(available.size(),"?"))+")",Long.class,available.toArray());state=count>0?"PAGE_OUT_OF_RANGE":"NO_ELIGIBLE_ARTICLES";
   }
  }
  Map<String,Object> response=new LinkedHashMap<>();response.put("catalogVersion",version);response.put("items",rows.stream().map(this::articleDto).toList());response.put("unavailableSourceIds",unavailable);response.put("sourceStates",visible().stream().filter(s->selected.contains(s.get("SOURCE_ID"))).map(this::sourceDto).toList());response.put("listState",state);response.put("page",page);response.put("pageSize",size);response.put("hasMore",more);return response;
 }
 Map<String,Object> articleDto(Map<String,Object> r){String s=(String)r.get("SOURCE_ID"),g=(String)r.get("EXTERNAL_ID");String path=FixtureCatalog.original(s,g);if(!Objects.equals(path,r.get("ORIGINAL_URL")))throw new ApiError(503,"ARTICLE_UNVERIFIED");Map<String,Object>d=new LinkedHashMap<>();d.put("articleId",r.get("ARTICLE_ID").toString());d.put("sourceId",s);d.put("sourceName",r.get("SOURCE_NAME"));d.put("title",r.get("TITLE"));d.put("originalUrl",FixtureCatalog.BASE+path);d.put("publishedAt",utc(r.get("PUBLISHED_AT")));d.put("attributionText","自作fixture / "+s);d.put("linkOpenMode","SAME_TAB");return d;}
 static int number(String s,int def,int max){if(s==null)return def;if(!s.matches("[0-9]{1,4}"))throw new ApiError(400,"INVALID_PAGE");int n=Integer.parseInt(s);if(n<1||n>max)throw new ApiError(400,"INVALID_PAGE");return n;}
}
