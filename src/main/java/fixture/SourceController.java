package fixture;
import org.springframework.web.bind.annotation.*;
import java.util.*;
@RestController
public class SourceController {
 final ArticleQueryService query;public SourceController(ArticleQueryService q){query=q;}
 @GetMapping(value="/api/v1/sources",produces="application/json") public Map<String,Object> sources(){return query.sources();}
}
