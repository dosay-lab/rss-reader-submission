package fixture;
import java.time.Instant;
import java.util.*;
public final class D068ExplorationLimitsTest {
 static void ok(boolean x,String s){if(!x)throw new AssertionError(s);System.out.println("PASS "+s);}
 static IntegratedExplorationModel.Entry e(long id,String source,String genre){return new IntegratedExplorationModel.Entry(id,Instant.parse("2026-12-20T00:00:00Z"),Map.of("articleId",Long.toString(id),"sourceId",source),Set.of(genre));}
 @SuppressWarnings("unchecked") static List<Map<String,Object>> items(Map<String,Object> m,String key){return (List<Map<String,Object>>)((Map<String,Object>)m.get(key)).get("items");}
 public static void main(String[] args){
  var model=new IntegratedExplorationModel(IntegratedExploration.genres(),IntegratedExploration.relations(),"D068");
  String v=(String)model.catalog().get("catalogVersion");
  var both=List.of(e(2000000001L,"SRC-01","digital-government"),e(2000000002L,"SRC-03","research-guide"));
  ok(items(model.explore("digital-government",v,1,1,12,both),"current").size()==1,"D068-01 source current");
  ok(items(model.explore("digital-government",v,1,1,12,both),"related").stream().anyMatch(x->"SRC-03".equals(x.get("sourceId"))),"D068-02 cross-source related");
  ok(items(model.explore("research-guide",v,1,1,12,both),"related").stream().anyMatch(x->"SRC-01".equals(x.get("sourceId"))),"D068-03 reverse related");
  List<IntegratedExplorationModel.Entry> all=new ArrayList<>();
  for(int i=0;i<900;i++)all.add(e(2000000000L+i,"SRC-01","digital-government"));
  for(int i=0;i<108;i++)all.add(e(1000001L+i,"SELF-01","architecture"));
  ok(model.explore("architecture",v,1,1,50,all).get("current")!=null,"D068-04 valid 1008 articles");
  boolean stop=false;try{all.add(e(2000000900L,"SRC-01","digital-government"));model.explore("architecture",v,1,1,50,all);}catch(IntegratedExplorationModel.Problem x){stop=x.status==503;}ok(stop,"D068-05 1009 rejected");
  boolean dup=false;try{model.explore("architecture",v,1,1,50,List.of(e(1000001L,"SELF-01","architecture"),e(1000001L,"SELF-02","transport")));}catch(IntegratedExplorationModel.Problem x){dup=x.status==503;}ok(dup,"D068-06 duplicate id rejected");
  System.out.println("D068_MODEL 6/6 PASS; official live HTTP not tested");
 }
}
