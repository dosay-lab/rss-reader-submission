package fixture;
import java.sql.*;
import java.util.*;
import static fixture.RealStoreModel.require;

/** Retains LEVEL02's direct relation model and independently paged current/related shelves. */
final class IntegratedExploration implements IntegratedReadApi {
 private final IntegratedStore.Session session;private final RealReadEndpoint.Reader p1;
 IntegratedExploration(IntegratedStore.Session s){session=s;p1=RealReadEndpoint.reviewedReader(s::readInput);}
 static List<IntegratedExplorationModel.Genre> genres(){return List.of(
  new IntegratedExplorationModel.Genre("architecture","建築",true),new IntegratedExplorationModel.Genre("urban","都市計画",true),new IntegratedExplorationModel.Genre("public-space","公共空間",true),new IntegratedExplorationModel.Genre("transport","交通",true),new IntegratedExplorationModel.Genre("garden","庭園",true),new IntegratedExplorationModel.Genre("heritage","歴史",true),new IntegratedExplorationModel.Genre("digital-government","デジタル行政",true),new IntegratedExplorationModel.Genre("health","医療・健康",true),new IntegratedExplorationModel.Genre("research-guide","調べ方案内",true));}
 static Set<String> genreIds(){return genres().stream().map(IntegratedExplorationModel.Genre::id).collect(java.util.stream.Collectors.toUnmodifiableSet());}
 static List<IntegratedExplorationModel.Relation> relations(){return List.of(
  new IntegratedExplorationModel.Relation("architecture","urban"),new IntegratedExplorationModel.Relation("architecture","public-space"),new IntegratedExplorationModel.Relation("architecture","heritage"),new IntegratedExplorationModel.Relation("urban","architecture"),new IntegratedExplorationModel.Relation("urban","transport"),new IntegratedExplorationModel.Relation("public-space","architecture"),new IntegratedExplorationModel.Relation("transport","urban"),new IntegratedExplorationModel.Relation("health","digital-government"),new IntegratedExplorationModel.Relation("digital-government","health"),new IntegratedExplorationModel.Relation("heritage","research-guide"),new IntegratedExplorationModel.Relation("research-guide","heritage"),new IntegratedExplorationModel.Relation("digital-government","research-guide"),new IntegratedExplorationModel.Relation("research-guide","digital-government"));}
 static void verifyCatalog(Connection c)throws Exception{
  List<IntegratedExplorationModel.Genre> gs=new ArrayList<>();List<IntegratedExplorationModel.Relation> rs=new ArrayList<>();
  try(Statement st=c.createStatement()){st.setQueryTimeout(2);st.setMaxRows(13);try(ResultSet r=st.executeQuery("SELECT genre_id,name,selectable FROM genre ORDER BY genre_id")){while(r.next())gs.add(new IntegratedExplorationModel.Genre(r.getString(1),r.getString(2),r.getBoolean(3)));}}
  try(Statement st=c.createStatement()){st.setQueryTimeout(2);st.setMaxRows(37);try(ResultSet r=st.executeQuery("SELECT origin_genre_id,target_genre_id FROM genre_relation")){while(r.next())rs.add(new IntegratedExplorationModel.Relation(r.getString(1),r.getString(2)));}}
  require(gs.size()==genres().size()&&new HashSet<>(gs).equals(new HashSet<>(genres()))&&rs.size()==relations().size()&&new HashSet<>(rs).equals(new HashSet<>(relations())),"INTEGRATED_GENRE_CATALOG_MISMATCH");
 }
 public RealReadEndpoint.Response sources(Map<String,List<String>> q){return p1.sources(q);}
 public RealReadEndpoint.Response articles(Map<String,List<String>> q){return p1.articles(q);}
 private static RealReadEndpoint.Response failure(int status,String code){return new RealReadEndpoint.Response(status,Map.of("code",code,"message","Request cannot be served"));}
 private RealReadEndpoint.Response response(Map<String,List<String>> q,boolean catalog){
  try{
   if(q==null||catalog&&!q.isEmpty()||!catalog&&!Set.of("genreId","catalogVersion","currentPage","relatedPage","pageSize").containsAll(q.keySet()))return failure(400,"INVALID_REQUEST");
   for(var e:q.entrySet())if(e.getValue()==null||e.getValue().size()!=1||e.getValue().getFirst()==null)return failure(400,"INVALID_REQUEST");
   var input=session.readInput();var projection=RealReadModel.project(input.snapshot(),input.review(),input.now());
   var model=new IntegratedExplorationModel(genres(),relations(),projection.version());
   // Validate all DB catalog rows even for /genres; exploration reads use identical current rights.
   var entries=session.explorationEntries(projection);
   Map<String,Object> result=catalog?model.catalog():model.explore(one(q,"genreId"),one(q,"catalogVersion"),number(q,"currentPage",1,3000),number(q,"relatedPage",1,3000),number(q,"pageSize",20,50),entries);
   return new RealReadEndpoint.Response(200,result);
  }catch(IntegratedExplorationModel.Problem e){return failure(e.status,e.code);}catch(IllegalArgumentException e){return failure(400,"INVALID_REQUEST");}catch(Exception e){return failure(503,"EXPLORATION_UNVERIFIED");}
 }
 private static String one(Map<String,List<String>> q,String k){return q.containsKey(k)?q.get(k).getFirst():null;}
 private static int number(Map<String,List<String>> q,String k,int fallback,int max){String s=one(q,k);if(s==null)return fallback;if(!s.matches("[1-9][0-9]{0,3}"))throw new IllegalArgumentException();int n=Integer.parseInt(s);if(n>max)throw new IllegalArgumentException();return n;}
 public RealReadEndpoint.Response genres(Map<String,List<String>> q){return response(q,true);}
 public RealReadEndpoint.Response explore(Map<String,List<String>> q){return response(q,false);}
}
