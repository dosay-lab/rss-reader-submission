package realview;
import java.io.*;
import java.util.Set;
import fixture.*;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@Configuration(proxyBeanMethods=false)
@EnableAutoConfiguration(excludeName="org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration")
@Import({IntegratedViewerConfig.Api.class,IntegratedViewerConfig.Assets.class})
public class IntegratedViewerConfig {
 public record Descriptor(boolean demo,AutoCloseable lease){}
 static final Set<String> ASSETS=Set.of("/","/index.html","/css/styles.css","/js/core.js","/js/read-contract.js","/js/explore-core.js","/js/explore-ui.js","/js/app.js","/js/http-api.js","/js/real-config.js");
 static final Set<String> API=Set.of("/api/v1/sources","/api/v1/articles","/api/v1/genres","/api/v1/explore");
 @Bean(destroyMethod="close") AutoCloseable integratedLease(Descriptor d){return d.lease();}
 @Bean Filter integratedReadBoundary(Descriptor d){return (request,response,chain)->{
  var r=(HttpServletRequest)request;var s=(HttpServletResponse)response;
  s.setHeader("Cache-Control","no-store");s.setHeader("X-Content-Type-Options","nosniff");s.setHeader("Referrer-Policy","no-referrer");s.setHeader("X-Frame-Options","DENY");s.setHeader("X-RSS-Input-Kind",d.demo()?"SELF_AUTHORED":"MANUAL_BROWSER");
  String origin=r.getHeader("Origin");
  if(!"127.0.0.1".equals(r.getRemoteAddr())||!"127.0.0.1:18085".equals(r.getHeader("Host"))||origin!=null&&!origin.equals("http://127.0.0.1:18085")){reject(s,403,"REQUEST_NOT_ALLOWED");return;}
  if(!"GET".equals(r.getMethod())){s.setHeader("Allow","GET");reject(s,405,"METHOD_NOT_ALLOWED");return;}
  if(!ASSETS.contains(r.getRequestURI())&&!API.contains(r.getRequestURI())){reject(s,404,"NOT_FOUND");return;}
  chain.doFilter(request,response);
 };}
 static void reject(HttpServletResponse s,int code,String error)throws IOException{s.setStatus(code);s.setContentType("application/json");s.getWriter().write("{\"code\":\""+error+"\",\"message\":\"Request cannot be served\"}");}
 @RestController public static class Api {
  private final IntegratedReadApi api;public Api(IntegratedReadApi a){api=a;}
  @GetMapping("/api/v1/{endpoint}") public ResponseEntity<java.util.Map<String,Object>> get(@PathVariable("endpoint") String endpoint,@RequestParam org.springframework.util.MultiValueMap<String,String> query){
   RealReadEndpoint.Response r=switch(endpoint){case "sources"->api.sources(query);case "articles"->api.articles(query);case "genres"->api.genres(query);case "explore"->api.explore(query);default->new RealReadEndpoint.Response(404,java.util.Map.of("code","NOT_FOUND","message","Request cannot be served"));};
   return ResponseEntity.status(r.status()).contentType(MediaType.APPLICATION_JSON).body(r.body());
  }
 }
 @RestController public static class Assets {
  private final Descriptor descriptor;public Assets(Descriptor d){descriptor=d;}
  @GetMapping({"/","/index.html","/css/styles.css","/js/core.js","/js/read-contract.js","/js/explore-core.js","/js/explore-ui.js","/js/app.js","/js/http-api.js","/js/real-config.js"})
  public ResponseEntity<byte[]> get(HttpServletRequest request)throws Exception{
   String path=request.getRequestURI();if(path.equals("/"))path="/index.html";String type=path.endsWith(".html")?"text/html;charset=UTF-8":path.endsWith(".css")?"text/css;charset=UTF-8":"text/javascript;charset=UTF-8";
   byte[] bytes;
   if(path.equals("/js/real-config.js"))bytes=("window.RSS07.realConfig=Object.freeze({enabled:true,origin:'http://127.0.0.1:18085',demo:"+descriptor.demo()+",approvedOriginals:[]});").getBytes(java.nio.charset.StandardCharsets.UTF_8);
   else try(InputStream in=Assets.class.getResourceAsStream("/integrated-view"+path)){if(in==null)return ResponseEntity.notFound().build();bytes=in.readNBytes(262145);if(bytes.length>262144)return ResponseEntity.status(503).build();}
   if(descriptor.demo()&&path.equals("/js/core.js"))bytes=new String(bytes,java.nio.charset.StandardCharsets.UTF_8).replace("rss-reader:d059:subscription:","rss-reader:d059-demo:subscription:").getBytes(java.nio.charset.StandardCharsets.UTF_8);
   if(descriptor.demo()&&path.equals("/index.html"))bytes=new String(bytes,java.nio.charset.StandardCharsets.UTF_8).replace("手動保存XMLの承認済み最小項目を表示します。","自作XMLだけの差分確認です。提供元の実記事ではありません。原文リンクは無効です。").getBytes(java.nio.charset.StandardCharsets.UTF_8);
   return ResponseEntity.ok().contentType(MediaType.parseMediaType(type)).body(bytes);
  }
 }
}
