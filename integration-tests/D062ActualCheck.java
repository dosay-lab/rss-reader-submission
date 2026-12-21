package fixture;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
/** Read-only actual DB/API projection checks; private snapshot never enters shared artifacts. */
public final class D062ActualCheck {
 static void require(boolean b){if(!b)throw new AssertionError("D062 actual consistency mismatch; stop");}
 public static void main(String[] args)throws Exception{
  require(args.length==1&&Set.of("baseline","verify").contains(args[0]));
  var context=IntegratedAuthority.load(false,"SRC-03",IntegratedAuthority.Action.VIEW);
  try(var s=IntegratedStore.session(context,IntegratedAuthority.Action.VIEW)){
   var snapshot=s.confirm();var api=new IntegratedExploration(s);var catalog=api.sources(Map.of());require(catalog.status()==200);
   long two=snapshot.articles().stream().filter(a->a.source().equals("SRC-02")).count();long one=snapshot.articles().stream().filter(a->a.source().equals("SRC-01")).count(),three=snapshot.articles().stream().filter(a->a.source().equals("SRC-03")).count();
   require((one==4||one==0)&&three==1&&(two==0||two==4)&&snapshot.articles().size()==one+two+three&&snapshot.articles().stream().allMatch(RealStoreModel.Article::servingAllowed));
   var genres=api.genres(Map.of());require(genres.status()==200);String version=(String)genres.body().get("catalogVersion");
   var research=api.explore(Map.of("genreId",List.of("research-guide"),"catalogVersion",List.of(version)));require(research.status()==200);
   if(one==4){var health=api.explore(Map.of("genreId",List.of("health"),"catalogVersion",List.of(version)));require(health.status()==200);require(((List<?>)((Map<?,?>)health.body().get("current")).get("items")).size()==3&&((List<?>)((Map<?,?>)health.body().get("related")).get("items")).size()==(two==4?5:4));}
   if(two==4){var urban=api.explore(Map.of("genreId",List.of("urban"),"catalogVersion",List.of(version)));require(urban.status()==200&&((List<?>)((Map<?,?>)urban.body().get("current")).get("items")).size()==2&&((List<?>)((Map<?,?>)urban.body().get("related")).get("items")).size()==3);}
   require(api.articles(Map.of()).body().get("listState").equals("NO_SELECTION"));
   Path file=Path.of("private-review/db-baseline.txt");String text=snapshot.toString();
   if(args[0].equals("baseline"))Files.writeString(file,text,StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);else require(Files.readString(file,StandardCharsets.UTF_8).equals(text));
   System.out.println("D062_ACTUAL_DB_INTERNAL_API "+args[0]+" PASS SRC01="+one+" SRC02="+two+" SRC03="+three+"; browser/HTTP require separate observation");
  }
 }
}
