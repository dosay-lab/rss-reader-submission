package fixture;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import tools.jackson.databind.json.JsonMapper;
import static fixture.RealStoreModel.require;

/** Fixed GET to this JVM's loopback listener only. No RSS/DNS/external article access. */
final class SubmissionHttpEvidence {
 record Probe(String name,String endpoint,Map<String,List<String>> query){}
 @SuppressWarnings("unchecked") static void capture(SubmissionApi api)throws Exception{
  var cat=api.get("sources",Map.of());var genres=api.get("genres",Map.of());require(cat.status()==200&&genres.status()==200,"SUBMISSION_HTTP_PREFLIGHT");String v=(String)cat.body().get("catalogVersion"),g=(String)genres.body().get("catalogVersion");
  List<String> ids=((List<Map<String,Object>>)cat.body().get("sources")).stream().map(s->(String)s.get("sourceId")).toList();
  List<Probe> probes=new ArrayList<>(List.of(new Probe("sources","sources",Map.of()),new Probe("genres","genres",Map.of()),new Probe("unsubscribed","articles",Map.of()),new Probe("all-page1","articles",Map.of("sourceId",ids,"catalogVersion",List.of(v))),new Probe("all-page2","articles",Map.of("sourceId",ids,"catalogVersion",List.of(v),"page",List.of("2"))),new Probe("bad-query","articles",Map.of("unexpected",List.of("x"))),new Probe("stale","articles",Map.of("catalogVersion",List.of("stale"))),new Probe("missing-genre","explore",Map.of("genreId",List.of("unknown")))));
  for(String id:List.of("architecture","urban","health","research-guide","garden"))probes.add(new Probe("explore-"+id,"explore",Map.of("genreId",List.of(id),"catalogVersion",List.of(g))));
  Path root=Path.of("private-review");Files.createDirectories(root);Path dir=root.resolve("submission-http-"+System.currentTimeMillis());Files.createDirectory(dir);var mapper=JsonMapper.builder().build();
  try(var client=HttpClient.newBuilder().proxy(ProxySelector.of(null)).followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(2)).build()){
   for(var p:probes){StringJoiner q=new StringJoiner("&");for(var e:p.query().entrySet())for(String val:e.getValue())q.add(e.getKey()+"="+URLEncoder.encode(val,StandardCharsets.UTF_8));String suffix=q.length()==0?"":"?"+q;
    var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:18085/api/v1/"+p.endpoint()+suffix)).GET().timeout(Duration.ofSeconds(4)).build();var response=client.send(request,HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));var expected=api.get(p.endpoint(),p.query());
    require(response.statusCode()==expected.status()&&response.headers().firstValue("content-type").orElse("").startsWith("application/json")&&response.body().length()<=1048576,"SUBMISSION_HTTP_RESPONSE_MISMATCH");
    require(mapper.readTree(response.body()).equals(mapper.valueToTree(expected.body())),"SUBMISSION_HTTP_API_MISMATCH");Files.writeString(dir.resolve(p.name()+".json"),response.body(),StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);
   }
   for(String path:List.of("/","/css/submission.css","/js/submission.js","/self-original/1000001")){var response=client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:18085"+path)).timeout(Duration.ofSeconds(4)).GET().build(),HttpResponse.BodyHandlers.discarding());require(response.statusCode()==200,"SUBMISSION_ASSET_UNAVAILABLE");}
  }
  System.out.println("SUBMISSION_LOOPBACK_HTTP 13 API projections + 4 assets matched; private evidence saved; browser NOT implied");
 }
}
