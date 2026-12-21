package realview;

import java.io.IOException;
import java.util.Set;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;

/** Separate candidate Boot context. Never scans fixture controllers/configuration. */
@Configuration(proxyBeanMethods=false)
@EnableAutoConfiguration(excludeName="org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration")
@Import({RealReadController.class,RealViewAssets.class})
public class RealViewerConfig {
 static final Set<String> PATHS=Set.of("/","/index.html","/css/styles.css","/js/core.js","/js/read-contract.js","/js/http-api.js","/js/real-config.js","/js/app.js","/api/v1/sources","/api/v1/articles");
 public static void requireSettings(Environment e){
  if(!"127.0.0.1".equals(e.getProperty("server.address"))||!"18085".equals(e.getProperty("server.port"))||!"false".equals(e.getProperty("spring.web.resources.add-mappings"))||!"false".equals(e.getProperty("spring.h2.console.enabled"))||!"never".equals(e.getProperty("spring.sql.init.mode"))||!"none".equals(e.getProperty("server.forward-headers-strategy"))||!"false".equals(e.getProperty("server.ssl.enabled"))||!e.getProperty("server.servlet.context-path","").isEmpty()||!"graceful".equals(e.getProperty("server.shutdown")))throw new IllegalStateException("REAL_VIEW_SETTINGS_UNVERIFIED");
 }
 @Bean Filter realReadBoundary(){return boundary();}
 public static Filter boundary(){return (request,response,chain)->{
  HttpServletRequest r=(HttpServletRequest)request;HttpServletResponse s=(HttpServletResponse)response;
  s.setHeader("Cache-Control","no-store");s.setHeader("X-Content-Type-Options","nosniff");s.setHeader("Referrer-Policy","no-referrer");s.setHeader("X-Frame-Options","DENY");
  if(!"127.0.0.1".equals(r.getRemoteAddr())||!"127.0.0.1:18085".equals(r.getHeader("Host"))){reject(s,403,"REQUEST_NOT_ALLOWED");return;}
  if(!"GET".equals(r.getMethod())){s.setHeader("Allow","GET");reject(s,405,"METHOD_NOT_ALLOWED");return;}
  String origin=r.getHeader("Origin");if(origin!=null&&!origin.equals("http://127.0.0.1:18085")){reject(s,403,"REQUEST_NOT_ALLOWED");return;}
  if(!PATHS.contains(r.getRequestURI())){reject(s,404,"NOT_FOUND");return;}
  chain.doFilter(request,response);
 };}
 private static void reject(HttpServletResponse s,int status,String code)throws IOException{s.setStatus(status);s.setContentType("application/json");s.getWriter().write("{\"code\":\""+code+"\",\"message\":\"Request cannot be served\"}");}
}
