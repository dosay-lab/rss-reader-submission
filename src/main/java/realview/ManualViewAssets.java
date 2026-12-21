package realview;
import java.nio.charset.StandardCharsets;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpServletRequest;

/** Reuse bundled real-view; only this separately authorized local context enables its own adapter. */
@RestController
public class ManualViewAssets {
 public record Descriptor(boolean demo,String banner,AutoCloseable lease){}
 private final Descriptor descriptor;private final RealViewAssets original=new RealViewAssets();
 public ManualViewAssets(Descriptor descriptor){this.descriptor=descriptor;}
 @GetMapping({"/","/index.html","/css/styles.css","/js/core.js","/js/read-contract.js","/js/http-api.js","/js/real-config.js","/js/app.js"})
 public ResponseEntity<byte[]> asset(HttpServletRequest request)throws Exception{
  String path=request.getRequestURI();if(path.equals("/js/real-config.js")){
   String config="window.RSS07.realConfig=Object.freeze({enabled:true,origin:'http://127.0.0.1:18085',manualDemo:"+descriptor.demo()+",allowOriginalLinks:"+(!descriptor.demo())+"});";
   return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/javascript;charset=UTF-8")).body(config.getBytes(StandardCharsets.UTF_8));
  }
  var response=original.asset(request);if(!response.getStatusCode().is2xxSuccessful()||response.getBody()==null)return response;
  String text=new String(response.getBody(),StandardCharsets.UTF_8);
  if(path.equals("/")||path.equals("/index.html")){
   String tag="<main class=\"shell\">";if(!text.contains(tag))throw new IllegalStateException("MANUAL_ASSET_SOURCE_CHANGED");
   text=text.replace(tag,tag+"<p id=\"manual-input-notice\" class=\"note\">"+html(descriptor.banner())+"</p>");
  }else if(path.equals("/js/core.js")){
   String prefix="rss-reader:real:subscription:";if(!text.contains(prefix))throw new IllegalStateException("MANUAL_ASSET_SOURCE_CHANGED");
   text=text.replace(prefix,descriptor.demo()?"rss-reader:manual-demo:subscription:":"rss-reader:manual:subscription:");
  }else if(path.equals("/js/app.js")){
   String old="const url=C.checkedOriginal(a);";if(!text.contains(old))throw new IllegalStateException("MANUAL_ASSET_SOURCE_CHANGED");
   text=text.replace(old,"const url=config.allowOriginalLinks===false?null:C.checkedOriginal(a);");
   text=text.replace("取得状態", "手動取込状態").replace("取得日時", "取込日時");
   if(descriptor.demo())text=text.replace("a.attributionText","(config.manualDemo?'出典：自作XML（実記事ではありません）':a.attributionText)");
  }
  return ResponseEntity.status(response.getStatusCode()).headers(response.getHeaders()).body(text.getBytes(StandardCharsets.UTF_8));
 }
 private static String html(String s){return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&#39;");}
}
