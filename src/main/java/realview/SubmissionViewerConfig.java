package realview;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import fixture.*;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@Configuration(proxyBeanMethods=false)
@EnableAutoConfiguration(excludeName="org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration")
@Import(SubmissionViewerConfig.Controller.class)
public class SubmissionViewerConfig {
 static final Set<String> PATHS=Set.of("/","/index.html","/css/submission.css","/js/submission.js","/api/v1/sources","/api/v1/articles","/api/v1/genres","/api/v1/explore");
 @Bean Filter submissionBoundary(){return (request,response,chain)->{
  var r=(HttpServletRequest)request;var s=(HttpServletResponse)response;
  s.setHeader("Cache-Control","no-store");s.setHeader("X-Content-Type-Options","nosniff");s.setHeader("Referrer-Policy","no-referrer");s.setHeader("X-Frame-Options","DENY");s.setHeader("Content-Security-Policy","default-src 'none'; script-src 'self'; style-src 'self'; connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'");
  String origin=r.getHeader("Origin"),path=r.getRequestURI();
  if(!"127.0.0.1".equals(r.getRemoteAddr())||!"127.0.0.1:18085".equals(r.getHeader("Host"))||origin!=null&&!origin.equals("http://127.0.0.1:18085")){IntegratedViewerConfig.reject(s,403,"REQUEST_NOT_ALLOWED");return;}
  if(!"GET".equals(r.getMethod())){s.setHeader("Allow","GET");IntegratedViewerConfig.reject(s,405,"METHOD_NOT_ALLOWED");return;}
  if(!PATHS.contains(path)&&!path.matches("/self-original/1000[0-9]{3}")){IntegratedViewerConfig.reject(s,404,"NOT_FOUND");return;}
  if(!path.startsWith("/api/")&&r.getQueryString()!=null){IntegratedViewerConfig.reject(s,400,"INVALID_REQUEST");return;}
  chain.doFilter(request,response);
 };}
 @RestController public static class Controller {
  private final SubmissionApi api;public Controller(SubmissionApi a){api=a;}
  @GetMapping("/api/v1/{endpoint}") public ResponseEntity<Map<String,Object>> get(@PathVariable("endpoint")String e,@RequestParam org.springframework.util.MultiValueMap<String,String> q){var r=api.get(e,q);return ResponseEntity.status(r.status()).contentType(MediaType.APPLICATION_JSON).body(r.body());}
  @GetMapping({"/","/index.html","/css/submission.css","/js/submission.js"}) public ResponseEntity<byte[]> asset(HttpServletRequest r)throws Exception{String p=r.getRequestURI();if(p.equals("/"))p="/index.html";try(InputStream in=Controller.class.getResourceAsStream("/submission-view"+p)){if(in==null)return ResponseEntity.notFound().build();byte[] b=in.readNBytes(262145);if(b.length>262144)return ResponseEntity.status(503).build();return ResponseEntity.ok().contentType(MediaType.parseMediaType(p.endsWith(".html")?"text/html;charset=UTF-8":p.endsWith(".css")?"text/css;charset=UTF-8":"text/javascript;charset=UTF-8")).body(b);}}
  @GetMapping("/self-original/{id}") public ResponseEntity<String> original(@PathVariable("id")long id){try{var a=api.original(id);String h="<!doctype html><html lang=ja><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'><link rel=stylesheet href=/css/submission.css><title>自作記事</title><main class=shell><p class=eyebrow>SELF AUTHORED / 自作RSS原文</p><h1>"+escape(a.get("title"))+"</h1><p>"+escape(a.get("source"))+"｜実在する情報源のニュースではありません。</p><article class=panel><p>"+escape(a.get("body"))+"</p></article><p><a href=/#articles>リーダーへ戻る</a>（ブラウザの戻るで探索位置へ復帰）</p></main></html>";return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).body(h);}catch(NoSuchElementException e){return ResponseEntity.notFound().build();}catch(Exception e){return ResponseEntity.status(503).body("記事を確認できません");}}
  private static String escape(String s){return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&#39;");}
 }
}
