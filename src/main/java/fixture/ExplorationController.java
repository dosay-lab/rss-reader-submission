package fixture;

import java.util.*;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

@RestController
public class ExplorationController {
    private final ExplorationQueryService query;
    public ExplorationController(ExplorationQueryService query) { this.query=query; }
    @GetMapping(value="/api/v1/genres",produces="application/json")
    public Map<String,Object> genres(@RequestParam MultiValueMap<String,String> raw) {
        if (!raw.isEmpty()) throw new ArticleQueryService.ApiError(400,"INVALID_PARAMETER");
        return query.genres();
    }
    @GetMapping(value="/api/v1/explore",produces="application/json")
    public Map<String,Object> explore(@RequestParam MultiValueMap<String,String> raw) {
        Set<String> keys=Set.of("genreId","catalogVersion","currentPage","relatedPage","pageSize");
        for (String key:raw.keySet()) {
            if (!keys.contains(key)) throw new ArticleQueryService.ApiError(400,"INVALID_PARAMETER");
            if (raw.get(key).size()!=1) throw new ArticleQueryService.ApiError(400,"DUPLICATE_PARAMETER");
        }
        String id=raw.getFirst("genreId"), version=raw.getFirst("catalogVersion");
        if (id==null || !id.matches("[A-Za-z0-9_-]{1,64}")) throw new ArticleQueryService.ApiError(400,"INVALID_GENRE_ID");
        if (version!=null && (version.isBlank() || version.length()>128)) throw new ArticleQueryService.ApiError(400,"INVALID_CATALOG_VERSION");
        return query.explore(id,version,ArticleQueryService.number(raw.getFirst("currentPage"),1,3000),ArticleQueryService.number(raw.getFirst("relatedPage"),1,3000),ArticleQueryService.number(raw.getFirst("pageSize"),20,50));
    }
}
