package realview;
import fixture.RealReadEndpoint;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.util.MultiValueMap;

/** Reserved adapter for a future separate real-data viewer. Outside fixture.Application's scan.
 * Registered only by the gated separate real viewer context. No write routes. */
@RestController
public class RealReadController {
 private final RealReadEndpoint.Reader reader;
 public RealReadController(RealReadEndpoint.Reader reader){this.reader=reader;}
 @GetMapping(value="/api/v1/sources",produces="application/json")
 public ResponseEntity<?> sources(@RequestParam MultiValueMap<String,String> raw){return response(reader.sources(raw));}
 @GetMapping(value="/api/v1/articles",produces="application/json")
 public ResponseEntity<?> articles(@RequestParam MultiValueMap<String,String> raw){return response(reader.articles(raw));}
 private ResponseEntity<?> response(RealReadEndpoint.Response r){return ResponseEntity.status(r.status()).header("Cache-Control","no-store").header("X-Content-Type-Options","nosniff").body(r.body());}
}
