package fixture;
import org.springframework.web.bind.annotation.*;
import java.util.*;
@RestController
public class ArticleController {
 final ArticleQueryService query;public ArticleController(ArticleQueryService q){query=q;}
 @GetMapping(value="/api/v1/articles",produces="application/json") public Map<String,Object> articles(@RequestParam org.springframework.util.MultiValueMap<String,String> raw){for(String key:List.of("catalogVersion","page","pageSize"))if(raw.containsKey(key)&&raw.get(key).size()!=1)throw new ArticleQueryService.ApiError(400,"DUPLICATE_PARAMETER");return query.articles(raw.get("sourceId"),raw.getFirst("catalogVersion"),raw.getFirst("page"),raw.getFirst("pageSize"));}
}
