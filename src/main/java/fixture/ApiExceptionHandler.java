package fixture;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import org.springframework.dao.DataAccessException;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.util.Map;
@RestControllerAdvice
public class ApiExceptionHandler {
 @ExceptionHandler(ArticleQueryService.ApiError.class) ResponseEntity<?> api(ArticleQueryService.ApiError e){return ResponseEntity.status(e.status).body(Map.of("code",e.code,"message","Request cannot be served"));}
 @ExceptionHandler(DataAccessException.class) ResponseEntity<?> db(){return ResponseEntity.status(503).body(Map.of("code","SERVICE_UNAVAILABLE","message","Request cannot be served"));}
}
@Component
class ReadOnlyHttpFilter implements Filter {
 public void doFilter(ServletRequest req,ServletResponse res,FilterChain chain)throws IOException,ServletException{
  HttpServletRequest r=(HttpServletRequest)req;HttpServletResponse s=(HttpServletResponse)res;s.setHeader("Cache-Control","no-store");s.setHeader("X-Content-Type-Options","nosniff");
  if(!r.getMethod().equals("GET")){s.setStatus(405);s.setContentType("application/json");s.getWriter().write("{\"code\":\"METHOD_NOT_ALLOWED\",\"message\":\"Read only\"}");return;}
  chain.doFilter(req,res);
 }
}
