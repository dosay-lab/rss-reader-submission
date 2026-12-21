package fixture;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
/** Fixed GETs to this process's loopback server only. Private evidence, never RSS acquisition. */
final class D061LoopbackEvidence {
 private D061LoopbackEvidence(){}
 static void capture(IntegratedReadApi api)throws Exception{
  var catalog=api.sources(Map.of());var genres=api.genres(Map.of());
  RealStoreModel.require(catalog.status()==200&&genres.status()==200,"D061_HTTP_CONTEXT_UNVERIFIED");
  String sources=(String)catalog.body().get("catalogVersion"),version=(String)genres.body().get("catalogVersion");
  RealStoreModel.require(sources.matches("[a-zA-Z0-9_-]{1,128}")&&version.matches("[a-zA-Z0-9_-]{1,128}"),"D061_HTTP_VERSION_UNVERIFIED");
  Map<String,String> paths=new LinkedHashMap<>();paths.put("sources","/api/v1/sources");paths.put("genres","/api/v1/genres");paths.put("unsubscribed","/api/v1/articles");paths.put("subscribed","/api/v1/articles?sourceId=SRC-01&sourceId=SRC-02&sourceId=SRC-03&catalogVersion="+sources);paths.put("health","/api/v1/explore?genreId=health&catalogVersion="+version);paths.put("research","/api/v1/explore?genreId=research-guide&catalogVersion="+version);
  paths.put("urban","/api/v1/explore?genreId=urban&catalogVersion="+version);
  Path dir=Path.of("private-review","http-"+System.currentTimeMillis()+"-"+ProcessHandle.current().pid());Files.createDirectory(dir);
  try(var client=HttpClient.newBuilder().proxy(ProxySelector.of(null)).followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(2)).build()){
   for(var entry:paths.entrySet()){
    var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:18085"+entry.getValue())).timeout(Duration.ofSeconds(4)).header("Accept","application/json").GET().build();
    var pending=client.sendAsync(request,HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));HttpResponse<String> response;
    try{response=pending.get(5,java.util.concurrent.TimeUnit.SECONDS);}catch(Exception e){pending.cancel(true);throw new IllegalStateException("D061_LOOPBACK_HTTP_STOP",e);}
    RealStoreModel.require(response.statusCode()==200&&response.headers().firstValue("content-type").orElse("").startsWith("application/json")&&response.body().length()<=262144,"D061_LOOPBACK_HTTP_UNVERIFIED");
    Files.writeString(dir.resolve(entry.getKey()+".json"),response.body(),StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);
   }
  }System.out.println("D062_LOOPBACK_GET_7 status=200 evidence=PRIVATE; semantic restart comparison by caller");
 }
}
