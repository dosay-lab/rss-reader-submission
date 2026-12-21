package realview;
import java.io.InputStream;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpServletRequest;

/** Only the separate bundled real-view assets, never fixture resources or local files. */
@RestController
public class RealViewAssets {
 @GetMapping({"/","/index.html","/css/styles.css","/js/core.js","/js/read-contract.js","/js/http-api.js","/js/real-config.js","/js/app.js"})
 public ResponseEntity<byte[]> asset(HttpServletRequest request)throws Exception{
  String path=request.getRequestURI();if(path.equals("/"))path="/index.html";
  if(!RealViewerConfig.PATHS.contains(path)||path.startsWith("/api/"))return ResponseEntity.notFound().build();
  try(InputStream in=RealViewAssets.class.getResourceAsStream("/real-view"+path)){
   if(in==null)return ResponseEntity.notFound().build();byte[] b=in.readNBytes(262145);if(b.length>262144)return ResponseEntity.status(503).build();
   String type=path.endsWith(".html")?"text/html;charset=UTF-8":path.endsWith(".css")?"text/css;charset=UTF-8":"text/javascript;charset=UTF-8";
   return ResponseEntity.ok().contentType(MediaType.parseMediaType(type)).body(b);
  }
 }
}
